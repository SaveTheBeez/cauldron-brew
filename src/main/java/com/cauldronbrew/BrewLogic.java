package com.cauldronbrew;

import com.pockyl.diegesis.api.state.SlotRef;
import com.pockyl.diegesis.api.state.TankContents;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationLogic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.state.BlockState;

/** The brewing rules. Runs on the server; the client reports stirring, settling and the heat checks as actions. */
public class BrewLogic implements StationLogic {
    // The ids of Diegesis's own particles, written out so no client class is loaded on a server.
    private static final ResourceLocation SPLASH = ResourceLocation.fromNamespaceAndPath("diegesis", "splash");
    private static final ResourceLocation BUBBLE = ResourceLocation.fromNamespaceAndPath("diegesis", "bubble");
    private static final SlotRef INGREDIENT = new SlotRef("ingredient", 0);
    private int soaking;

    public BrewLogic(StationContext station) {
    }

    @Override
    public void onOpen(StationContext station, Player player) {
        if (station.level() instanceof ServerLevel level && Heat.isCampfire(level, station.pos().below())) {
            LitCauldrons data = LitCauldrons.get(level);
            if (data.watching.add(station.pos().asLong())) {
                data.setDirty();
            }
        }
        show(station);
    }

    @Override
    public void tick(StationContext station) {
        if (!(station.level() instanceof ServerLevel level)) {
            return;
        }
        ItemStack thrown = station.state().getItem(INGREDIENT);
        boolean lit = Heat.isLit(level, station.pos());
        if (thrown.isEmpty() || !lit) {
            soaking = 0;
        } else if (++soaking >= 10) { // Let it float for half a second first.
            soaking = 0;
            station.state().setItem(INGREDIENT, ItemStack.EMPTY);
            add(station, level, thrown);
        }
        show(station);
    }

    private static boolean easy() {
        return Config.EASY.get();
    }

    /** Uses the vanilla potion recipes, including ones other mods register. */
    private void add(StationContext station, ServerLevel level, ItemStack ingredient) {
        LitCauldrons data = LitCauldrons.get(level);
        Brew brew = data.brews.computeIfAbsent(station.pos().asLong(), key -> new Brew());
        PotionBrewing recipes = level.potionBrewing();
        data.setDirty();
        if (brew.murky) {
            splash(station);
            return; // It sinks into the murk.
        }

        // Blaze powder on plain water is fuel, not an ingredient (on a potion it is still the ingredient for strength).
        if (ingredient.is(Items.BLAZE_POWDER) && brew.isPlainWater()) {
            if (easy() || brew.fuel >= 3) {
                refuse(station, level, ingredient, easy() ? "message.cauldronbrew.no_fuel_needed" : "message.cauldronbrew.hot_enough");
                return;
            }
            brew.fuel++;
            brew.heatPending = true; // More heat: hold it at the new heat.
            station.effect(SPLASH, "item");
            play(station, SoundEvents.BLAZE_SHOOT, 0.35F, 1.4F);
            blazeBurst(station, level);
            return;
        }

        switch (brew.phase) {
            case STIR, SETTLE -> {
                // Added too soon: the step was not finished.
                if (easy()) {
                    refuse(station, level, ingredient, "message.cauldronbrew.finish_step");
                } else {
                    ruin(station, level, brew);
                }
                return;
            }
            case READY -> {
                // Dragon's breath is the finishing touch: one makes the whole brew lingering, with no step to follow.
                if (ingredient.is(Items.DRAGON_BREATH) && !brew.isPlainWater()) {
                    if (brew.potion.is(Items.LINGERING_POTION)) {
                        refuse(station, level, ingredient, "message.cauldronbrew.already_lingering");
                        return;
                    }
                    brew.potion = brew.potion.transmuteCopy(Items.LINGERING_POTION, 1);
                    data.setDirty();
                    giveBack(station, level, new ItemStack(Items.GLASS_BOTTLE));
                    station.effect(BUBBLE, "item");
                    BlockPos at = station.pos();
                    dragonBreath(level, at);
                    play(station, SoundEvents.DRAGON_FIREBALL_EXPLODE, 0.5F, 1.5F);
                    play(station, SoundEvents.ILLUSIONER_CAST_SPELL, 0.8F, 1.2F);
                    play(station, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.8F);
                    return;
                }
                if (!easy() && brew.isPlainWater() && brew.fuel < brew.fuelNeeded()) {
                    refuse(station, level, ingredient, "message.cauldronbrew.needs_fuel");
                    return;
                }
                if (!easy() && brew.heatPending) {
                    refuse(station, level, ingredient, "message.cauldronbrew.heat_first");
                    return;
                }
                // Data pack recipes first, then the potion recipes of vanilla and other mods.
                CauldronRecipes.Entry custom = CauldronRecipes.find(brew.potion, ingredient);
                ItemStack result = CauldronRecipes.step(recipes, brew.potion, ingredient);
                if (result != null && !brew.target.isEmpty()) {
                    if (brew.targetDone) {
                        brew.target = ""; // The recipe was finished; carrying on is free brewing again.
                        brew.targetDone = false;
                    } else if (!onTheWay(recipes, brew, result)) {
                        result = null; // Not a step of the recipe picked in the book.
                    }
                }
                if (result != null && isDud(result)) {
                    result = null; // Vanilla's two dud potions count as the wrong ingredient.
                }
                if (result == null) {
                    if (easy()) {
                        refuse(station, level, ingredient, "message.cauldronbrew.wrong_ingredient");
                    } else {
                        ruin(station, level, brew); // An ingredient that does nothing here.
                    }
                    return;
                }
                if (!easy() && HeatTiers.tier(Brew.potionId(result)) > brew.fuel) {
                    // Hotter than this fire can go: it needed more blaze powder at the start.
                    refuse(station, level, ingredient, Component.translatable("message.cauldronbrew.too_cold",
                            HeatTiers.tier(Brew.potionId(result))));
                    return;
                }
                brew.startStep(level.random, ingredient, result, custom, station.blockState().getValue(BrewingCauldronBlock.LEVEL));
            }
            case ADDING -> {
                if (!ItemStack.isSameItem(brew.pending, ingredient)) {
                    if (easy()) {
                        refuse(station, level, ingredient, "message.cauldronbrew.same_ingredient");
                        return;
                    }
                    ruin(station, level, brew); // Mixed up the ingredients.
                    return;
                }
                if (++brew.pendingCount >= brew.needed()) {
                    brew.phase = Brew.Phase.STIR; // The ingredient stays in view until the step is done.
                    brew.pendingCount = brew.needed();
                }
                brew.updateProgress();
            }
        }
        splash(station);
    }

    /** A cloud of dragon's breath out of the cauldron: a burst over the brew, a ring spiralling up and out, and a drifting haze. */
    private static void dragonBreath(ServerLevel level, BlockPos at) {
        double x = at.getX() + 0.5;
        double y = at.getY() + 0.95;
        double z = at.getZ() + 0.5;
        var breath = net.minecraft.core.particles.ParticleTypes.DRAGON_BREATH;
        level.sendParticles(breath, x, y, z, 80, 0.3, 0.15, 0.3, 0.03);
        for (int i = 0; i < 32; i++) {
            // With a count of 0, the three spreads are the particle's own speed: here outward round a circle, and up.
            double angle = Math.PI * 2.0 * i / 32;
            level.sendParticles(breath, x + Math.cos(angle) * 0.35, y, z + Math.sin(angle) * 0.35, 0,
                    Math.cos(angle) * 0.6, 0.35 + level.random.nextDouble() * 0.25, Math.sin(angle) * 0.6, 0.12);
        }
        level.sendParticles(breath, x, y + 0.8, z, 40, 0.5, 0.4, 0.5, 0.01);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, x, y + 0.3, z, 40, 0.3, 0.3, 0.3, 0.4);
    }

    private static boolean isDud(ItemStack potion) {
        PotionContents result = potion.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        return result.is(Potions.MUNDANE) || result.is(Potions.THICK);
    }

    private static void splash(StationContext station) {
        station.effect(SPLASH, "item");
        play(station, SoundEvents.GENERIC_SPLASH, 0.6F, 1.0F);
    }

    private static void ruin(StationContext station, ServerLevel level, Brew brew) {
        brew.fail();
        LitCauldrons.get(level).setDirty();
        splash(station);
        CauldronHeat.react(level, station.pos(), Brew.Event.FAILED);
    }

    private static void refuse(StationContext station, ServerLevel level, ItemStack item, String message) {
        refuse(station, level, item, Component.translatable(message));
    }

    /** Hands the item back to whoever is brewing (or drops it on top) and says why. */
    private static void refuse(StationContext station, ServerLevel level, ItemStack item, Component message) {
        giveBack(station, level, item);
        station.users().stream().findFirst().ifPresent(player -> player.displayClientMessage(message, true));
        play(station, SoundEvents.FIRE_EXTINGUISH, 0.3F, 1.6F);
    }

    /** Puts an item in the brewer's inventory, or on top of the cauldron if nobody is there. */
    private static void giveBack(StationContext station, ServerLevel level, ItemStack item) {
        Player to = station.users().stream().findFirst().orElse(null);
        if (to != null) {
            to.getInventory().placeItemBackInInventory(item);
        } else {
            BlockPos at = station.pos();
            level.addFreshEntity(new ItemEntity(level, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, item));
        }
    }

    /** Whether the potion made is one step closer to the recipe picked in the book than the one in the cauldron. */
    private static boolean onTheWay(PotionBrewing recipes, Brew brew, ItemStack result) {
        ResourceLocation goal = ResourceLocation.tryParse(brew.target);
        if (goal == null) {
            return true;
        }
        PotionGraph graph = PotionGraph.get(recipes);
        Integer here = graph.distance(Brew.potionId(brew.potion), goal);
        Integer there = graph.distance(Brew.potionId(result), goal);
        return here != null && there != null && there == here - 1;
    }

    /** The player clicked a recipe in the book: from now the cauldron follows it, or stops following it on a second click. */
    /** Blaze powder going in: a burst of fire that spreads out from the cauldron, and flares up from the fire under it. */
    private static void blazeBurst(StationContext station, ServerLevel level) {
        double x = station.pos().getX() + 0.5;
        double y = station.pos().getY();
        double z = station.pos().getZ() + 0.5;
        var flame = net.minecraft.core.particles.ParticleTypes.FLAME;
        // A ring thrown outwards from the rim (count 0: the offsets are the direction and the last number the speed).
        for (int i = 0; i < 24; i++) {
            double angle = Math.PI * 2.0 * i / 24 + level.random.nextDouble() * 0.2;
            level.sendParticles(flame, x + Math.cos(angle) * 0.4, y + 0.95, z + Math.sin(angle) * 0.4, 0,
                    Math.cos(angle), 0.25 + level.random.nextDouble() * 0.3, Math.sin(angle), 0.12 + level.random.nextDouble() * 0.06);
        }
        // Flames rising out of the brew, and the fire underneath flaring out.
        level.sendParticles(flame, x, y + 0.9, z, 25, 0.25, 0.1, 0.25, 0.06);
        level.sendParticles(flame, x, y + 0.1, z, 30, 0.45, 0.05, 0.45, 0.04);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, x, y + 0.9, z, 4, 0.2, 0.05, 0.2, 0.0);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, x, y + 1.0, z, 12, 0.3, 0.1, 0.3, 0.02);
    }

    private void pickRecipe(StationContext station, ServerLevel level, Player player, CompoundTag tag) {
        LitCauldrons data = LitCauldrons.get(level);
        Brew brew = data.brews.computeIfAbsent(station.pos().asLong(), key -> new Brew());
        String wanted = tag.getString("Target");
        if (brew.murky) {
            if (!wanted.isEmpty() && !wanted.equals(brew.target)) {
                player.displayClientMessage(Component.translatable("message.cauldronbrew.switch_empty"), true);
            }
            return;
        }
        // Halfway through one recipe, another can't be started: the cauldron must be emptied and filled with water again.
        if (!wanted.isEmpty() && !wanted.equals(brew.target) && !brew.target.isEmpty() && !brew.isPlainWater()) {
            player.displayClientMessage(Component.translatable("message.cauldronbrew.switch_empty"), true);
            return;
        }
        if (wanted.isEmpty() || wanted.equals(brew.target)) {
            brew.target = "";
            brew.targetDone = false;
        } else {
            ResourceLocation goal = ResourceLocation.tryParse(wanted);
            PotionGraph graph = PotionGraph.get(level.potionBrewing());
            Integer way = goal == null ? null : graph.distance(Brew.potionId(brew.potion), goal);
            if (way == null) {
                player.displayClientMessage(Component.translatable("message.cauldronbrew.cant_reach"), true);
                return;
            }
            if (!easy() && !brew.isPlainWater() && HeatTiers.tier(goal) > brew.fuel) {
                player.displayClientMessage(Component.translatable("message.cauldronbrew.too_cold", HeatTiers.tier(goal)), true);
                return;
            }
            brew.target = wanted;
            brew.targetDone = way == 0;
        }
        data.setDirty();
        play(station, SoundEvents.BOOK_PAGE_TURN, 0.6F, 1.0F);
        show(station);
    }

    @Override
    public void onCustomAction(StationContext station, Player player, String action, CompoundTag tag) {
        if (!(station.level() instanceof ServerLevel level)) {
            return;
        }
        if (action.equals("pickRecipe")) {
            pickRecipe(station, level, player, tag);
            return;
        }
        LitCauldrons data = LitCauldrons.get(level);
        Brew brew = data.brews.get(station.pos().asLong());
        if (brew == null || brew.murky) {
            return;
        }
        switch (action) {
            case "heated" -> {
                if (brew.heatPending && brew.phase == Brew.Phase.READY) {
                    brew.heatPending = false;
                    brew.heatChecks++;
                    data.setDirty();
                    play(station, SoundEvents.FIRECHARGE_USE, 0.5F, 1.3F);
                }
            }
            case "heatFail" -> {
                // Held at the wrong heat until the dark bar filled.
                if (!easy() && brew.heatPending && brew.phase == Brew.Phase.READY) {
                    brew.fail();
                    data.setDirty();
                    CauldronHeat.react(level, station.pos(), Brew.Event.FAILED);
                }
            }
            case "stirProgress" -> {
                if (brew.phase == Brew.Phase.STIR) {
                    brew.stirProgress = Mth.clamp(tag.getFloat("P"), -1.0F, 1.0F);
                    brew.updateProgress();
                    data.setDirty();
                }
            }
            case "settleProgress" -> {
                if (brew.phase == Brew.Phase.SETTLE) {
                    brew.settleProgress = Mth.clamp(tag.getFloat("P"), -1.0F, 1.0F);
                    brew.updateProgress();
                    data.setDirty();
                }
            }
            case "stirFail", "settleFail" -> {
                // Stirred the wrong way, or kept stirring while it settled, all the way down to -100%.
                if (!easy() && (brew.phase == Brew.Phase.STIR || brew.phase == Brew.Phase.SETTLE)) {
                    brew.fail();
                    data.setDirty();
                    CauldronHeat.react(level, station.pos(), Brew.Event.FAILED);
                }
            }
            case "stir" -> {
                if (brew.phase == Brew.Phase.STIR) {
                    boolean done = brew.stirred();
                    data.setDirty();
                    station.effect(BUBBLE, "item");
                    play(station, SoundEvents.BREWING_STAND_BREW, 0.6F, 1.0F);
                    if (done) {
                        finished(station, level, brew);
                    }
                }
            }
            case "settled" -> {
                if (brew.phase == Brew.Phase.SETTLE) {
                    brew.finish();
                    data.setDirty();
                    finished(station, level, brew);
                }
            }
            default -> {
            }
        }
        show(station);
    }

    /** A step is done: celebrate, and now and then ask for another heat check before the next one. */
    private static void finished(StationContext station, ServerLevel level, Brew brew) {
        CauldronHeat.react(level, station.pos(), Brew.Event.FINISHED);
        brew.fullMoon = Moon.isFull(level);
        brew.newMoon = Moon.isNew(level);
        if (brew.targetDone) {
            // The picked recipe is complete.
            level.playSound(null, station.pos(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.8F, 1.0F);
        } else if (!easy() && brew.heatChecks < Config.MAX_HEAT_CHECKS.get()
                && level.random.nextInt(100) < Config.HEAT_CHECK_CHANCE.get()) {
            brew.heatPending = true;
        }
    }

    private static void play(StationContext station, SoundEvent sound, float volume, float pitch) {
        station.level().playSound(null, station.pos(), sound, SoundSource.BLOCKS, volume, pitch);
    }

    /** Sends the liquid and what to do next to the players watching. */
    private static void show(StationContext station) {
        if (!(station.level() instanceof ServerLevel level)) {
            return;
        }
        BlockState block = station.blockState();
        if (!BrewingCauldronBlock.is(block)) {
            return;
        }
        LitCauldrons data = LitCauldrons.get(level);
        Brew brew = data.brews.getOrDefault(station.pos().asLong(), new Brew());
        int amount = block.getValue(BrewingCauldronBlock.LEVEL) * 333;

        // While a step runs, the liquid is a mixture that moves from the old potion to the new one.
        TankContents tank;
        if (brew.inStep()) {
            int fresh = Math.round(amount * brew.progress);
            tank = TankContents.of(Brew.liquidOf(brew.potion), amount - fresh)
                    .plus(TankContents.of(Brew.liquidOf(brew.next), fresh));
        } else {
            tank = TankContents.of(brew.liquid(), amount);
        }
        if (!tank.equals(station.state().getTank("brew"))) {
            station.state().setTank("brew", tank); // This runs every tick: only send what changed.
        }

        boolean easy = easy();
        String step;
        if (!Heat.isLit(level, station.pos())) {
            step = "cold";
        } else if (brew.murky) {
            step = "murky";
        } else if (brew.phase == Brew.Phase.STIR) {
            step = "stir";
        } else if (brew.phase == Brew.Phase.SETTLE) {
            step = "settle";
        } else if (brew.phase == Brew.Phase.ADDING) {
            step = "adding";
        } else if (!easy && brew.isPlainWater() && brew.fuel < brew.fuelNeeded()) {
            step = "fuel";
        } else if (!easy && brew.heatPending) {
            step = "heat";
        } else if (brew.isPlainWater()) {
            step = "start";
        } else {
            step = "ready";
        }
        CompoundTag shown = new CompoundTag();
        shown.putString("Step", step);
        shown.putInt("Pending", brew.pendingCount);
        // One of each ingredient per bottle of water: a cauldron two thirds full takes two and fills two bottles.
        shown.putInt("Needed", brew.inStep() ? brew.needed() : Brew.neededFor(block.getValue(BrewingCauldronBlock.LEVEL)));
        shown.putString("Target", brew.target);
        shown.putBoolean("TargetDone", brew.targetDone);
        String next = "";
        ResourceLocation goal = brew.target.isEmpty() ? null : ResourceLocation.tryParse(brew.target);
        if (goal != null && !brew.targetDone && !brew.murky && brew.phase == Brew.Phase.READY) {
            net.minecraft.world.item.Item item = PotionGraph.get(level.potionBrewing()).next(Brew.potionId(brew.potion), goal);
            if (item != null) {
                next = BuiltInRegistries.ITEM.getKey(item).toString();
            }
        }
        shown.putString("Next", next);
        // Which step of the picked recipe this is, for its page in the book: the heating is step 0 (unless in easy mode), then one
        // per ingredient; the step count means finished, and -1 that no recipe is being followed.
        int stepIndex = -1;
        int stepCount = 0;
        if (goal != null && !brew.murky) {
            PotionGraph graph = PotionGraph.get(level.potionBrewing());
            int heating = easy ? 0 : 1;
            int ingredients = graph.route(goal).size();
            Integer left = graph.distance(Brew.potionId(brew.potion), goal);
            stepCount = heating + ingredients;
            if (brew.targetDone || left != null && left == 0) {
                stepIndex = stepCount;
            } else if (left != null) {
                boolean heatingNow = !easy && brew.isPlainWater() && (brew.fuel < brew.fuelNeeded() || brew.heatChecks == 0);
                stepIndex = heatingNow ? 0 : heating + Math.max(0, ingredients - left);
            }
        }
        shown.putInt("StepIndex", stepIndex);
        shown.putInt("StepCount", stepCount);
        shown.putBoolean("Easy", easy);
        shown.putString("Ingredient", brew.pending.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(brew.pending.getItem()).toString());
        shown.putInt("Dir", brew.direction);
        shown.putInt("StirSecs", brew.stirSeconds);
        shown.putInt("SettleSecs", brew.settleSeconds);
        shown.putFloat("Settled", brew.settleProgress);
        shown.putInt("Fuel", brew.fuel);
        shown.putBoolean("Heated", easy || brew.heatChecks > 0);
        shown.putBoolean("Lingering", !brew.murky && brew.potion.is(Items.LINGERING_POTION));
        shown.putBoolean("NewMoon", Moon.isNew(level));
        shown.putInt("FuelNeed", brew.fuelNeeded());
        // The heat to hold: what the fire was fed for.
        shown.putInt("HeatTier", Math.max(1, brew.fuel));
        if (!shown.equals(station.state().data())) {
            station.state().setData(shown);
        }
    }
}
