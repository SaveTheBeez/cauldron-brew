package com.cauldronbrew;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

/**
 * What one cauldron is brewing.
 * A batch starts with blaze powder for heat and a heat check (hold Space to keep the thermometer in the marked zone).
 * A step is: add 3 of an ingredient (ADDING), stir the way the step says (STIR), sometimes let it settle without stirring (SETTLE),
 * then it is READY. Now and then another heat check comes between steps.
 * Stirring the wrong way for long enough, stirring while it settles, a wrong ingredient or mixed up ingredients ruin the brew
 * (in easy mode nothing does); there is no time limit.
 */
public class Brew {
    public enum Phase { READY, ADDING, STIR, SETTLE }

    /** What a step ended in, for CauldronHeat.react. */
    public enum Event { FAILED, FINISHED }

    public static final ResourceLocation WATER = ResourceLocation.withDefaultNamespace("water");
    public static final ResourceLocation MURK = ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, "murk");

    /** How many of one ingredient a step takes with this much water in the cauldron: one for each bottle it fills (at most the config's). */
    public static int neededFor(int water) {
        int most = Config.SPEC.isLoaded() ? Config.INGREDIENTS_NEEDED.get() : 3;
        return Math.max(1, Math.min(water, most));
    }

    /** How many of one ingredient this step takes, fixed when it starts. */
    public int needed() {
        return neededFor(size);
    }

    private static final int WATER_COLOR = 0x3F76E4;
    private static final int MURK_COLOR = 0x4A3F2A;

    public ItemStack potion = PotionContents.createItemStack(Items.POTION, Potions.WATER);
    /** What the brew becomes when the step is done. */
    public ItemStack next = ItemStack.EMPTY;
    /** The ingredient being added and how many of it are in so far. */
    public ItemStack pending = ItemStack.EMPTY;
    public int pendingCount;
    /** Bottles of water in the cauldron when the step started. */
    public int size = 3;
    public Phase phase = Phase.READY;
    public boolean murky;
    /** The recipe picked in the book (a potion id), or "" for brewing freely; and whether it has been reached. */
    public String target = "";
    public boolean targetDone;

    /** This step's instructions: 1 clockwise or -1 counter-clockwise, how many seconds to stir, how long to settle (0 for no settling). */
    public int direction = 1;
    public int stirSeconds = 6;
    public int settleSeconds;
    public float stirProgress;
    public float settleProgress;

    /** Blaze powder put in this batch (0 to 3): how hot the fire can get. */
    public int fuel;
    /** A heat check must be passed before the next ingredient goes in; and how many have been passed this batch. */
    public boolean heatPending;
    public int heatChecks;
    /** Whether this batch has already worn the cauldron (counted once, when the first bottle is filled). */
    public boolean worn;
    /** Whether the last step was finished under a full moon: its bottles last longer. */
    public boolean fullMoon;
    /** Or under a new moon: its bottles are a little shorter. */
    public boolean newMoon;
    /** Arrows dipped since the level last went down (every Bottling.ARROWS_PER_LEVEL take one level). */
    public int arrowsDipped;

    /** How far the liquid has come from its old colour to its new one, 0 to 1, in steps of 0.05. */
    public float progress = 1.0F;
    public int fromColor = WATER_COLOR;
    public int toColor = WATER_COLOR;

    public boolean inStep() {
        return !murky && phase != Phase.READY;
    }

    public boolean isPlainWater() {
        return !murky && phase == Phase.READY && liquidOf(potion).equals(WATER);
    }

    /** The blaze powder this batch needs before it can be heated: the picked recipe's heat, or at least 1. */
    public int fuelNeeded() {
        ResourceLocation goal = target.isEmpty() ? null : ResourceLocation.tryParse(target);
        return Math.max(1, goal == null ? 1 : HeatTiers.tier(goal));
    }

    public void startStep(RandomSource random, ItemStack ingredient, ItemStack result, CauldronRecipes.Entry custom, int water) {
        phase = Phase.ADDING;
        size = Math.max(1, water);
        pending = ingredient.copyWithCount(1);
        pendingCount = 1;
        next = result;
        direction = random.nextBoolean() ? 1 : -1;
        int minStir = Config.MIN_STIR_SECONDS.get();
        stirSeconds = minStir + random.nextInt(Math.max(minStir, Config.MAX_STIR_SECONDS.get()) - minStir + 1);
        settleSeconds = 0;
        if (random.nextInt(100) < Config.SETTLE_CHANCE.get()) {
            int minSettle = Config.MIN_SETTLE.get();
            settleSeconds = minSettle + random.nextInt(Math.max(minSettle, Config.MAX_SETTLE.get()) - minSettle + 1);
        }
        if (custom != null) { // A data pack recipe can set any of these itself.
            if (custom.stirSeconds() > 0) {
                stirSeconds = custom.stirSeconds();
            }
            if (custom.direction() != 0) {
                direction = custom.direction();
            }
            if (custom.waitSeconds() >= 0) {
                settleSeconds = custom.waitSeconds();
            }
        }
        stirProgress = 0.0F;
        settleProgress = 0.0F;
        fromColor = colorOf(potion);
        toColor = colorOf(result);
        updateProgress();
    }

    public void fail() {
        murky = true;
        phase = Phase.READY;
        pending = ItemStack.EMPTY;
        pendingCount = 0;
        next = ItemStack.EMPTY;
        heatPending = false;
    }

    /** The step is done: the brew becomes the new potion. */
    public void finish() {
        potion = next;
        next = ItemStack.EMPTY;
        phase = Phase.READY;
        pending = ItemStack.EMPTY;
        pendingCount = 0;
        progress = 1.0F;
        if (!target.isEmpty() && potionId(potion).toString().equals(target)) {
            targetDone = true; // The recipe is complete.
        }
    }

    /** Stirring is done: settle next, or finish now if this step doesn't settle. */
    public boolean stirred() {
        stirProgress = 1.0F;
        if (settleSeconds > 0) {
            phase = Phase.SETTLE;
            settleProgress = 0.0F;
            updateProgress();
            return false;
        }
        finish();
        return true;
    }

    /** The id of the potion in a bottle; plain water for none. */
    public static ResourceLocation potionId(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion()
                .flatMap(holder -> holder.unwrapKey()).map(key -> key.location()).orElse(WATER);
    }

    /** Moves the colour along to match the progress of the step; true if it changed. */
    public boolean updateProgress() {
        float stirEnd = settleSeconds > 0 ? 0.7F : 1.0F;
        float p = switch (phase) {
            case ADDING -> 0.3F * pendingCount / needed();
            case STIR -> 0.3F + (stirEnd - 0.3F) * Math.max(0.0F, stirProgress);
            case SETTLE -> 0.7F + 0.3F * Math.max(0.0F, settleProgress);
            default -> 1.0F;
        };
        p = Math.round(Mth.clamp(p, 0.0F, 1.0F) * 20.0F) / 20.0F;
        boolean changed = p != progress;
        progress = p;
        return changed;
    }

    /** RGB of the liquid for the cauldron block, or -1 for plain water (vanilla colour). */
    public int color() {
        if (murky) {
            return MURK_COLOR;
        }
        if (phase != Phase.READY) {
            return blend(fromColor, toColor, progress);
        }
        return liquidOf(potion).equals(WATER) ? -1 : colorOf(potion);
    }

    /** The id the liquid is drawn with. */
    public ResourceLocation liquid() {
        return murky ? MURK : liquidOf(potion);
    }

    public static ResourceLocation liquidOf(ItemStack stack) {
        PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        return contents.potion()
                .flatMap(holder -> holder.unwrapKey())
                .map(key -> key.location())
                .filter(id -> !id.equals(WATER))
                .map(Brew::liquidFor)
                .orElse(WATER);
    }

    public static int colorOf(ItemStack stack) {
        if (liquidOf(stack).equals(WATER)) {
            return WATER_COLOR;
        }
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getColor() & 0xFFFFFF;
    }

    private static int blend(int from, int to, float t) {
        int r = Math.round(Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF));
        int g = Math.round(Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF));
        int b = Math.round(Mth.lerp(t, from & 0xFF, to & 0xFF));
        return r << 16 | g << 8 | b;
    }

    public static ResourceLocation liquidFor(ResourceLocation potionId) {
        return ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID,
                "potion/" + potionId.getNamespace() + "/" + potionId.getPath());
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("Potion", potion.save(registries));
        tag.put("Next", next.saveOptional(registries));
        tag.put("Pending", pending.saveOptional(registries));
        tag.putInt("PendingCount", pendingCount);
        tag.putInt("Size", size);
        tag.putInt("Phase", phase.ordinal());
        tag.putBoolean("Murky", murky);
        tag.putString("Target", target);
        tag.putBoolean("TargetDone", targetDone);
        tag.putInt("Direction", direction);
        tag.putInt("StirSeconds", stirSeconds);
        tag.putInt("SettleSeconds", settleSeconds);
        tag.putFloat("StirProgress", stirProgress);
        tag.putFloat("SettleProgress", settleProgress);
        tag.putInt("Fuel", fuel);
        tag.putBoolean("HeatPending", heatPending);
        tag.putInt("HeatChecks", heatChecks);
        tag.putBoolean("Worn", worn);
        tag.putBoolean("FullMoon", fullMoon);
        tag.putBoolean("NewMoon", newMoon);
        tag.putInt("ArrowsDipped", arrowsDipped);
        tag.putFloat("Progress", progress);
        tag.putInt("FromColor", fromColor);
        tag.putInt("ToColor", toColor);
        return tag;
    }

    public static Brew load(CompoundTag tag, HolderLookup.Provider registries) {
        Brew brew = new Brew();
        ItemStack saved = ItemStack.parseOptional(registries, tag.getCompound("Potion"));
        if (!saved.isEmpty()) {
            brew.potion = saved;
        }
        brew.next = ItemStack.parseOptional(registries, tag.getCompound("Next"));
        brew.pending = ItemStack.parseOptional(registries, tag.getCompound("Pending"));
        brew.pendingCount = brew.pending.isEmpty() ? 0 : tag.getInt("PendingCount");
        brew.size = tag.contains("Size") ? Math.max(1, tag.getInt("Size")) : 3;
        Phase[] phases = Phase.values();
        brew.phase = phases[Mth.clamp(tag.getInt("Phase"), 0, phases.length - 1)];
        brew.murky = tag.getBoolean("Murky");
        brew.target = tag.getString("Target");
        brew.targetDone = tag.getBoolean("TargetDone");
        brew.direction = tag.contains("Direction") ? tag.getInt("Direction") : 1;
        brew.stirSeconds = tag.contains("StirSeconds") ? tag.getInt("StirSeconds") : 6;
        brew.settleSeconds = tag.getInt("SettleSeconds");
        brew.stirProgress = tag.getFloat("StirProgress");
        brew.settleProgress = tag.getFloat("SettleProgress");
        brew.fuel = tag.getInt("Fuel");
        brew.heatPending = tag.getBoolean("HeatPending");
        brew.heatChecks = tag.getInt("HeatChecks");
        brew.worn = tag.getBoolean("Worn");
        brew.fullMoon = tag.getBoolean("FullMoon");
        brew.newMoon = tag.getBoolean("NewMoon");
        brew.arrowsDipped = tag.getInt("ArrowsDipped");
        brew.progress = tag.contains("Progress") ? tag.getFloat("Progress") : 1.0F;
        brew.fromColor = tag.contains("FromColor") ? tag.getInt("FromColor") : WATER_COLOR;
        brew.toColor = tag.contains("ToColor") ? tag.getInt("ToColor") : WATER_COLOR;
        if (brew.phase != Phase.READY && brew.next.isEmpty()) {
            brew.fail(); // A step saved without its result: start clean.
        }
        if (brew.phase == Phase.SETTLE && brew.settleSeconds <= 0) {
            brew.settleSeconds = 3; // A wait saved by an older version: settle briefly instead.
        }
        return brew;
    }
}
