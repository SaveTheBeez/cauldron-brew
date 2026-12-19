package com.cauldronbrew;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.Floater;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.book.Book;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.diegesis.api.state.StationState;
import com.pockyl.diegesis.api.state.TankContents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;
import org.joml.Vector3f;

import java.util.Optional;

/**
 * The spoon, the liquid's movement and the on-screen hints. Runs on the client.
 * The spoon follows the cursor over the liquid on a spring, leans like a real one, and leaves trails, rings and bubbles.
 */
public class BrewBehavior implements StationBehavior {
    private static final ResourceLocation BUBBLE = ResourceLocation.fromNamespaceAndPath("diegesis", "bubble");
    private static final ResourceLocation SPLASH = ResourceLocation.fromNamespaceAndPath("diegesis", "splash");
    private static final ResourceLocation DUST = ResourceLocation.fromNamespaceAndPath("diegesis", "dust");
    private static final ResourceLocation FLAME = ResourceLocation.fromNamespaceAndPath("diegesis", "flame");
    private static final ResourceLocation STEAM = ResourceLocation.fromNamespaceAndPath("diegesis", "steam");
    private static final ResourceLocation SPARK = ResourceLocation.fromNamespaceAndPath("diegesis", "spark");

    /** How fast holding Space heats, and how fast it cools when let go (fractions of the thermometer a second). */
    private static final float HEAT_RATE = 0.45F;
    private static final float COOL_RATE = 0.40F;
    /** Seconds the fire takes to answer: the needle keeps rising a moment after Space is let go. */
    private static final float HEAT_LAG = 0.25F;
    /** Seconds to hold the needle in the zone, for heat 1, 2 and 3. */
    private static final float[] HOLD_SECONDS = {2.5F, 3.0F, 4.0F};

    /** Where the spoon's node sits in the scene, and the spoon's reach: the whole opening (2..14) less its head. */
    private static final float REST_X = 10.5F;
    private static final float REST_Z = 8.0F;
    private static final float MIN = 3.3F;
    private static final float MAX = 12.7F;
    private static final float FLOOR = 4.0F;
    private static final float DEPTH = 11.0F;
    private static final float CAPACITY = 1000.0F;

    private static final float SPOON_CLICK = 0.3F;
    private static final float HAND_MEMORY = 1.2F;
    private static final float OMEGA_HAND = 20.0F;
    private static final float OMEGA_HOME = 3.0F;
    private static final float RIPPLE_INTERVAL = 0.09F;
    /** +1 if a rising heading (x towards east, z towards south, seen from the camera) is clockwise. Flip to -1 if "clockwise" turns out backwards. */
    private static final float CLOCKWISE_SIGN = 1.0F;
    /** Slowest turning, in radians a second, that counts as stirring either way (about one circle in four seconds). */
    private static final float OMEGA_MIN = 1.5F;
    /** Seconds over which the turning speed is averaged, so a wobble in the hand is not read as the wrong way. */
    private static final float OMEGA_SMOOTH = 0.2F;

    private float time;
    private float strokeStart;
    private boolean stroking;
    private boolean heldByClick;
    private float handLeft;

    private float tipX = REST_X;
    private float tipZ = REST_Z;
    private float velX;
    private float velZ;
    private float level;

    private float swirl;
    private float swirlSign = 1.0F;
    private float rippleClock;
    private float bubbleClock;
    private float splashClock;

    private double heading = Double.NaN;
    private double omega;
    private float stirred;
    private int percent;
    /** Whole seconds of stirring left, counted down in the hint. */
    private int secondsLeft = -1;
    private String floatKey = "";
    private int floatCount = -1;
    private java.util.List<Floater> floaters = java.util.List.of();
    private float doneBubbles;
    private int sentPercent;

    private float settled;
    private int settlePercent;
    private int settleSecondsLeft;
    private int sentSettle;
    private boolean settling;

    private final Thermometer thermometer = new Thermometer();
    private float temperature = 0.1F;
    private float heatSpeed;
    private float held;
    /** Whether the needle has been in the zone yet this check: warming up from cold doesn't count against you. */
    private boolean reachedZone;
    private boolean heatSent;
    private boolean heatShown;
    private boolean wasCheck;
    private int checkTier;
    private int lastFuel = -1;
    private boolean lastLingering;
    private float boilClock;
    private float flameClock;
    private float lingerClock;
    private int cracks = -1;

    private final Quaternionf lean = new Quaternionf();
    private final Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
    private final Vector3f leaned = new Vector3f();
    private final Vector3f angles = new Vector3f();

    @Override
    public void onSceneReady(StationView view) {
        // The row above the hotbar shows only what can go in a brew.
        view.setInventoryFilter(stack -> isBrewingThing(view, stack));
        view.node("brew").ifPresent(brew -> {
            brew.setWakeLook(2.5F, 0.6F);
            brew.setCurrent(0.05F);
        });
        tipX = REST_X;
        tipZ = REST_Z;
        velX = 0.0F;
        velZ = 0.0F;
        percent = 0;
        floatKey = "";
        floatCount = -1;
        lastFuel = view.state().data().getInt("Fuel");
        lastLingering = view.state().data().getBoolean("Lingering");
        temperature = rest(lastFuel);
        heatSpeed = 0.0F;
        held = 0.0F;
        heatSent = false;
        heatShown = false;
        thermometer.alpha = 0.0F;
        cracks = -1;
        showCracks(view);
        hint(view);
    }

    @Override
    public void onClose(StationView view) {
        ClientParticles.VIEW_HEAT.remove(view.pos().asLong());
        if (heatShown) {
            view.showOverlay(null);
            heatShown = false;
        }
    }

    /** Space heats the fire: it is taken here so the player doesn't jump, unless a search box in the book is being typed in. */
    @Override
    public boolean onKey(StationView view, int key, int scanCode, int modifiers) {
        return key == GLFW.GLFW_KEY_SPACE && !Book.typing();
    }

    @Override
    public void tick(StationView view) {
        showCracks(view);
    }

    /** The cauldron in the scene shows the same cracks as the block. */
    private void showCracks(StationView view) {
        BlockState block = view.level().getBlockState(view.pos());
        int now = block.hasProperty(BrewingCauldronBlock.CRACKS) ? block.getValue(BrewingCauldronBlock.CRACKS) : 0;
        if (now == cracks) {
            return;
        }
        cracks = now;
        view.node("body").ifPresent(node -> node.setVisible(now == 0));
        view.node("body_cracked1").ifPresent(node -> node.setVisible(now == 1));
        view.node("body_cracked2").ifPresent(node -> node.setVisible(now == 2));
    }

    /** Under a new moon the bars fill a little slower and fall back faster. */
    private static float moon(CompoundTag data, boolean gaining) {
        if (!data.getBoolean("NewMoon")) {
            return 1.0F;
        }
        return gaining ? Moon.NEW_MOON_GAIN : Moon.NEW_MOON_LOSS;
    }

    /** Potion ingredients (vanilla and other mods'), blaze powder, dragon's breath and the data pack recipes' ingredients. */
    private static boolean isBrewingThing(StationView view, ItemStack stack) {
        return stack.is(Items.BLAZE_POWDER) || stack.is(Items.DRAGON_BREATH) || view.level().potionBrewing().isIngredient(stack)
                || CauldronRecipes.isIngredient(stack);
    }

    /** Where the heat settles with nobody holding Space: a little warmer for each blaze powder. */
    private static float rest(int fuel) {
        return 0.0F; // The thermometer starts empty and falls back to empty.
    }

    @Override
    public void onStateChanged(StationView view, StationState.Changes changes) {
        if (changes.data()) {
            hint(view);
        }
    }

    private void hint(StationView view) {
        CompoundTag data = view.state().data();
        int pending = data.getInt("Pending");
        int needed = Math.max(1, data.getInt("Needed"));
        Component direction = Component.translatable(data.getInt("Dir") >= 0
                ? "hint.cauldronbrew.clockwise" : "hint.cauldronbrew.counter_clockwise");
        Component how = Component.translatable("hint.cauldronbrew.how", direction, data.getInt("StirSecs"));
        Component after = Component.translatable("hint.cauldronbrew.after", how);
        String step = data.getString("Step");
        Component guide = null; // What the recipe picked in the book says to do now.
        boolean fresh = data.getString("Target").isEmpty() && data.getInt("Fuel") == 0
                && (step.equals("fuel") || step.equals("start"));
        if (fresh) {
            guide = Component.translatable("hint.cauldronbrew.choose"); // Just opened, nothing started: pick from the book.
        } else if (step.equals("fuel")) {
            int more = Math.max(1, data.getInt("FuelNeed") - data.getInt("Fuel"));
            guide = Component.translatable(data.getString("Target").isEmpty() && data.getInt("Fuel") == 0
                    ? "hint.cauldronbrew.fuel_free" : "hint.cauldronbrew.fuel", more);
        } else if (step.equals("start") || step.equals("ready")) {
            if (data.getBoolean("Lingering")) {
                guide = Component.translatable("hint.cauldronbrew.lingering_made");
            } else if (data.getBoolean("TargetDone")) {
                guide = Component.translatable("hint.cauldronbrew.complete");
            } else if (!data.getString("Next").isEmpty()) {
                ResourceLocation item = ResourceLocation.tryParse(data.getString("Next"));
                Component name = item == null ? Component.empty() : BuiltInRegistries.ITEM.getOptional(item)
                        .map(found -> found.getDescription()).orElse(Component.empty());
                guide = Component.translatable("hint.cauldronbrew.next", needed, name);
            }
        }
        Component text = guide != null ? guide : switch (step) {
            case "cold" -> Component.translatable("hint.cauldronbrew.cold");
            case "start" -> Component.translatable("hint.cauldronbrew.start", needed);
            case "adding" -> Component.translatable("hint.cauldronbrew.adding", needed - pending, after);
            case "stir" -> Component.translatable(percent < 0 ? "hint.cauldronbrew.stir_back" : "hint.cauldronbrew.stir", how,
                    Math.max(0, secondsLeft), percent);
            case "settle" -> Component.translatable("hint.cauldronbrew.settle", Math.max(0, settleSecondsLeft), settlePercent);
            case "heat" -> Component.translatable(data.getInt("HeatTier") >= 3 ? "hint.cauldronbrew.heat_3"
                    : data.getInt("HeatTier") == 2 ? "hint.cauldronbrew.heat_2" : "hint.cauldronbrew.heat_1");
            case "ready" -> data.getBoolean("Lingering") ? Component.translatable("hint.cauldronbrew.lingering_made")
                    : Component.translatable("hint.cauldronbrew.ready", needed);
            case "murky" -> Component.translatable("hint.cauldronbrew.murky");
            default -> Component.empty();
        };
        // The book's page has the steps, so the only words above the cauldron are the call to stop stirring and let it settle.
        // ...plus a warning when the spoon goes the wrong way, and the ruined brew.
        Component caption = step.equals("settle") || step.equals("murky") ? text
                : step.equals("stir") && percent < 0 ? Component.translatable("hint.cauldronbrew.wrong_direction")
                : Component.empty();
        view.showCaption(caption, 0);
        stirLeft = Math.max(0, secondsLeft);
        settleLeft = Math.max(0, settleSecondsLeft);
        stirringBack = percent < 0;
    }

    /**
     * The texture an item is drawn with, as the game's own model for it says, so items from any mod float in the brew with
     * the right picture whatever their texture files are called. Null if it has none (nothing floats rather than the
     * missing-texture checkerboard).
     */
    private static ResourceLocation spriteOf(ResourceLocation id) {
        net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
        if (item == net.minecraft.world.item.Items.AIR) {
            return null;
        }
        try {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = minecraft.getItemRenderer()
                    .getModel(new net.minecraft.world.item.ItemStack(item), minecraft.level, null, 0).getParticleIcon();
            ResourceLocation name = sprite.contents().name();
            boolean missing = name.equals(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation());
            boolean onBlocks = sprite.atlasLocation().equals(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);
            return missing || !onBlocks ? null : name;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** For the book's list of steps (StepPage): the countdowns as they are now, and whether the spoon is going the wrong way. */
    static int stirLeft;
    static int settleLeft;
    static boolean stirringBack;

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (!(event instanceof SceneEvent.Stroke stroke) || !stroke.node().startsWith("grip")) {
            return;
        }
        switch (stroke.phase()) {
            case START -> {
                stroking = true;
                if (!heldByClick) {
                    strokeStart = time;
                }
            }
            case END -> {
                stroking = false;
                if (heldByClick) {
                    // The next click puts the spoon down.
                    heldByClick = false;
                } else if (time - strokeStart < SPOON_CLICK) {
                    // A click takes the spoon in hand: it stirs as the mouse moves, with no button to hold.
                    heldByClick = true;
                    view.holdStroke();
                }
            }
            default -> {
            }
        }
    }

    @Override
    public void frame(StationView view, float deltaSeconds) {
        float dt = Math.min(deltaSeconds, 0.05F);
        if (dt <= 0.0F) {
            return;
        }
        time += dt;


        TankContents tank = view.state().getTank("brew");
        level = Mth.lerp(Math.min(1.0F, dt * 3.0F), level, tank.amount() / CAPACITY);
        float surface = FLOOR + DEPTH * level;
        celebrate(view, dt, surface, tank);
        ingredients(view);
        heat(view, dt, surface, tank);

        // Where the hand wants the spoon's end: under the cursor on the liquid, anywhere inside the walls.
        boolean hand = stroking && view.isFocused();
        float wantX = tipX;
        float wantZ = tipZ;
        if (hand) {
            handLeft = HAND_MEMORY;
            Optional<Vector3f> cursor = view.cursorOn(surface);
            if (cursor.isPresent()) {
                wantX = Mth.clamp(cursor.get().x, MIN, MAX);
                wantZ = Mth.clamp(cursor.get().z, MIN, MAX);
            }
        } else if (handLeft > 0.0F) {
            handLeft -= dt; // Let go: it stands where the hand left it for a moment.
        } else {
            wantX = REST_X;
            wantZ = REST_Z;
        }

        // A critically damped spring: smooth, no overshoot, and it takes up the hand's speed.
        float omega = hand ? OMEGA_HAND : OMEGA_HOME;
        int steps = Math.max(1, (int) Math.ceil(dt / 0.012F));
        float h = dt / steps;
        float startX = tipX;
        float startZ = tipZ;
        for (int i = 0; i < steps; i++) {
            velX += (omega * omega * (wantX - tipX) - 2.0F * omega * velX) * h;
            velZ += (omega * omega * (wantZ - tipZ) - 2.0F * omega * velZ) * h;
            tipX += velX * h;
            tipZ += velZ * h;
        }
        float speed = (float) Math.hypot(velX, velZ);
        boolean inLiquid = hand || speed > 2.0F;

        if (inLiquid && tank.amount() > 0) {
            stirLiquid(view, dt, speed, surface, tank, startX, startZ);
        }
        swirl *= (float) Math.pow(0.5F, dt / 0.9F);
        float current = (0.05F + swirl * 1.5F) * swirlSign;
        view.node("brew").ifPresent(brew -> brew.setCurrent(current));

        stirProgress(view, dt, speed);
        settleProgress(view, dt, speed);
        poseSpoon(view);
    }

    /** What a moving spoon does to the liquid: a trail, rings, bubbles, a current, and progress towards a finished stir. */
    private void stirLiquid(StationView view, float dt, float speed, float surface, TankContents tank, float fromX, float fromZ) {
        // The way round: the sign of the turn about the middle.
        float across = (tipX - 8.0F) * velZ - (tipZ - 8.0F) * velX;
        if (speed > 2.0F && Math.abs(across) > 1.0F) {
            swirlSign = Mth.lerp(Math.min(1.0F, dt * 2.0F), swirlSign, Math.signum(across));
        }
        float wanted = Math.min(1.0F, speed / 14.0F);
        if (wanted > swirl) {
            swirl = Mth.lerp(Math.min(1.0F, dt * 3.0F), swirl, wanted);
        }

        view.node("brew").ifPresent(brew -> {
            if (speed > 0.5F) {
                brew.leaveWake(tipX, tipZ, 2.6F, Math.min(1.0F, 0.3F + speed / 30.0F));
            }
        });

        rippleClock -= dt;
        if (speed > 1.0F && rippleClock <= 0.0F) {
            rippleClock = RIPPLE_INTERVAL;
            float strength = 0.08F + 0.22F * Math.min(1.0F, speed / 24.0F);
            view.node("brew").ifPresent(brew -> brew.ripple(tipX, tipZ, strength));
        }

        int color = lighter(DiegesisClient.liquidColor(tank));
        bubbleClock -= dt;
        if (speed > 5.0F && bubbleClock <= 0.0F) {
            bubbleClock = 0.14F - 0.08F * Math.min(1.0F, speed / 24.0F);
            view.spawnParticles(BUBBLE, new Vector3f(tipX, surface - 0.5F, tipZ), new Vector3f(0.0F, 5.0F, 0.0F), 0.8F, 1, color);
        }
        splashClock -= dt;
        if (speed > 20.0F && splashClock <= 0.0F) {
            splashClock = 0.3F;
            view.spawnParticles(SPLASH, new Vector3f(tipX, surface, tipZ), new Vector3f(velX * 0.1F, 7.0F, velZ * 0.1F), 0.5F, 2, color);
        }
    }

    private void resetStir() {
        stirred = 0;
        omega = 0;
        heading = Double.NaN;
        percent = 0;
        sentPercent = 0;
        secondsLeft = -1;
    }

    /**
     * Stirring the way the step asks for for a number of seconds fills the bar from 0% to 100%; stirring the other way empties it
     * towards -100%, which ruins the brew. The way round is the turning of the spoon's direction of travel, averaged over a moment.
     */
    private void stirProgress(StationView view, float dt, float speed) {
        CompoundTag data = view.state().data();
        if (!data.getString("Step").equals("stir")) {
            resetStir();
            return;
        }
        boolean easy = data.getBoolean("Easy");
        if (stroking && speed > 4.0F) {
            double now = Math.atan2(velZ, velX);
            if (!Double.isNaN(heading)) {
                double turn = Math.IEEEremainder(now - heading, Math.PI * 2) / dt;
                omega += (turn - omega) * (1.0 - Math.exp(-dt / OMEGA_SMOOTH));
            }
            heading = now;
        } else {
            heading = Double.NaN;
            omega *= Math.exp(-dt / OMEGA_SMOOTH); // Not stirring: neither way.
        }
        double along = omega * CLOCKWISE_SIGN * (data.getInt("Dir") >= 0 ? 1 : -1);
        int rate = along > OMEGA_MIN ? 1 : along < -OMEGA_MIN ? -1 : 0;
        float needed = Math.max(1, data.getInt("StirSecs"));
        stirred = Mth.clamp(stirred + rate * moon(data, rate > 0) * dt / needed, -1.0F, 1.0F);

        int p = Mth.clamp((int) (stirred * 100), -100, 99);
        int left = Mth.ceil(needed * (1.0F - stirred));
        boolean redraw = left != secondsLeft || (p < 0) != (percent < 0);
        percent = p;
        secondsLeft = left;
        if (redraw) {
            hint(view); // 9, 8, 7... as the stirring goes on.
        }
        if (p / 10 * 10 != sentPercent && p > -100 && p < 99) {
            sentPercent = p / 10 * 10;
            CompoundTag progress = new CompoundTag();
            progress.putFloat("P", stirred);
            view.sendAction("stirProgress", progress);
        }
        if (!easy && stirred <= -1.0F) {
            resetStir();
            view.sendAction("stirFail", new CompoundTag());
        } else if (stirred >= 1.0F) {
            resetStir();
            view.sendAction("stir", new CompoundTag());
        }
    }

    /**
     * After some steps the brew has to settle: keep the spoon still and the bar fills to 100% over the step's settling time; stirring
     * empties it, and at -100% the brew is ruined (in easy mode it only has to be won back).
     */
    private void settleProgress(StationView view, float dt, float speed) {
        CompoundTag data = view.state().data();
        if (!data.getString("Step").equals("settle")) {
            settling = false;
            return;
        }
        if (!settling) {
            settling = true;
            settled = data.getFloat("Settled");
            settlePercent = (int) (settled * 100);
            settleSecondsLeft = Mth.ceil(Math.max(1, data.getInt("SettleSecs")) * (1.0F - settled));
            sentSettle = settlePercent / 10 * 10;
        }
        boolean easy = data.getBoolean("Easy");
        float seconds = Math.max(1, data.getInt("SettleSecs"));
        boolean stirring = stroking && speed > 4.0F;
        settled = Mth.clamp(settled + (stirring ? -1.0F : 1.0F) * moon(data, !stirring) * dt / seconds, -1.0F, 1.0F);

        int p = Mth.clamp((int) (settled * 100), -100, 99);
        int left = Mth.ceil(seconds * (1.0F - settled));
        boolean redraw = p / 10 != settlePercent / 10 || left != settleSecondsLeft;
        settlePercent = p;
        settleSecondsLeft = left;
        if (redraw) {
            hint(view);
        }
        if (p / 10 * 10 != sentSettle && p > -100 && p < 99) {
            sentSettle = p / 10 * 10;
            CompoundTag progress = new CompoundTag();
            progress.putFloat("P", settled);
            view.sendAction("settleProgress", progress);
        }
        if (stirring) {
            // Stirring stirs up the settling dregs.
            view.node("brew").ifPresent(brew -> brew.setMottle(0.4F));
        }
        if (!easy && settled <= -1.0F) {
            settling = false;
            view.sendAction("settleFail", new CompoundTag());
        } else if (settled >= 1.0F) {
            settling = false;
            view.node("brew").ifPresent(brew -> brew.setMottle(0.0F));
            view.sendAction("settled", new CompoundTag());
        }
    }

    /**
     * The fire. Holding Space feeds it and the heat rises (a little after the key, as a real fire would); let go and it cools.
     * The blaze powder in the brew sets how hot it can get. In a heat check the thermometer shows the zone to hold the needle in.
     */
    private void heat(StationView view, float dt, float surface, TankContents tank) {
        CompoundTag data = view.state().data();
        String step = data.getString("Step");
        int fuel = data.getInt("Fuel");
        boolean check = step.equals("heat");
        boolean lit = !step.equals("cold");

        // Dragon's breath going in: a swirl of purple over the brew.
        boolean lingering = data.getBoolean("Lingering");
        if (lingering && !lastLingering) {
            view.spawnParticles(DUST, new Vector3f(8.0F, surface + 1.0F, 8.0F), new Vector3f(0.0F, 2.5F, 0.0F), 4.0F, 90, 0xFFB45CFF);
            view.spawnParticles(DUST, new Vector3f(8.0F, surface + 2.5F, 8.0F), new Vector3f(0.0F, 1.5F, 0.0F), 6.0F, 60, 0xFFE0A8FF);
            view.spawnParticles(DUST, new Vector3f(8.0F, surface + 4.0F, 8.0F), new Vector3f(0.0F, 3.5F, 0.0F), 7.0F, 40, 0xFF7A2FD0);
            view.spawnParticles(SPARK, new Vector3f(8.0F, surface + 1.5F, 8.0F), new Vector3f(0.0F, 4.0F, 0.0F), 4.5F, 30, 0xFFD9A3FF);
            view.spawnParticles(STEAM, new Vector3f(8.0F, surface + 0.5F, 8.0F), new Vector3f(0.0F, 2.0F, 0.0F), 4.0F, 20, 0xFFC98BFF);
            view.spawnInLiquid(BUBBLE, "brew", 24, 0xFFB45CFF, new Vector3f(0.0F, 6.0F, 0.0F));
        }
        lastLingering = lingering;

        // Powder going in: a puff of orange dust and the flames jump.
        if (lastFuel >= 0 && fuel > lastFuel) {
            view.spawnParticles(DUST, new Vector3f(8.0F, surface + 1.5F, 8.0F), new Vector3f(0.0F, 3.0F, 0.0F), 3.0F, 24, 0xFFFFA42B);
            view.spawnParticles(FLAME, new Vector3f(8.0F, surface + 0.5F, 8.0F), new Vector3f(0.0F, 4.0F, 0.0F), 2.5F, 10, 0xFFFFB040);
        }
        lastFuel = fuel;

        boolean pressing = check && view.isFocused() && !Book.typing() && InputConstants.isKeyDown(
                Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_KEY_SPACE);
        float rest = lit ? rest(fuel) : 0.0F;
        float wanted = pressing ? HEAT_RATE : (temperature > rest ? -COOL_RATE : 0.0F);
        heatSpeed += (wanted - heatSpeed) * (1.0F - (float) Math.exp(-dt / HEAT_LAG));
        temperature += heatSpeed * dt;
        if (temperature > 1.0F) {
            temperature = 1.0F; // Held too long it goes all the way to the top.
            heatSpeed = Math.min(heatSpeed, 0.0F);
        }
        if (!pressing && temperature < rest) {
            temperature = Math.min(rest, temperature + COOL_RATE * dt); // A lit fire keeps it warm.
        }
        temperature = Mth.clamp(temperature, 0.0F, 1.0F);

        // The check: hold the needle in the zone until the bar fills. Once it has reached the zone, the wrong heat runs the bar
        // backwards; past empty it turns dark, and if the dark bar fills the brew is ruined (in easy mode it only has to be won back).
        int tier = Mth.clamp(data.getInt("HeatTier"), 1, 3);
        if (check && (!wasCheck || tier != checkTier)) {
            heatSent = false; // A new check (or more powder since the last one).
            held = 0.0F;
            reachedZone = false;
        }
        wasCheck = check;
        checkTier = tier;
        if (check && !heatSent) {
            float[] zone = Thermometer.band(tier);
            boolean inZone = temperature >= zone[0] && temperature <= zone[1];
            reachedZone |= inZone;
            if (inZone || reachedZone) {
                held = Mth.clamp(held + (inZone ? dt : -dt) * moon(data, inZone) / HOLD_SECONDS[tier - 1], -1.0F, 1.0F);
            }
            if (held >= 1.0F) {
                heatSent = true;
                view.sendAction("heated", new CompoundTag());
            } else if (held <= -1.0F && !data.getBoolean("Easy")) {
                heatSent = true; // Ruined: the server makes it murky.
                view.sendAction("heatFail", new CompoundTag());
            }
        }

        // Show the thermometer during a check, and fade it out after.
        boolean wantShown = check;
        float target = check && !heatSent ? 1.0F : 0.0F;
        thermometer.alpha = Mth.approach(thermometer.alpha, target, dt * (check ? 4.0F : 1.5F));
        thermometer.temperature = temperature;
        thermometer.tier = tier;
        thermometer.hold = heatSent && held >= 1.0F ? 1.0F : held;
        thermometer.done = heatSent && held >= 1.0F;
        thermometer.holdingKey = pressing;
        thermometer.time += dt;
        if ((wantShown || thermometer.alpha > 0.01F) && !heatShown) {
            view.showOverlay(thermometer);
            heatShown = true;
        } else if (!wantShown && thermometer.alpha <= 0.01F && heatShown) {
            view.showOverlay(null);
            heatShown = false;
        }

        // Once it has been heated it bubbles all the time, harder for a hotter brew (more blaze powder); holding Space during a
        // check makes it boil harder still. Before the first heating only the thermometer's heat counts.
        float fromHeat = Mth.clamp((temperature - 0.15F) / 0.8F, 0.0F, 1.0F);
        boolean heated = data.getBoolean("Heated") && lit && !step.equals("murky");
        float simmer = !heated ? 0.0F : data.getBoolean("Easy") ? 0.35F : 0.15F + 0.15F * Mth.clamp(fuel, 1, 3);
        float boil = Mth.clamp(heated ? simmer + 0.6F * fromHeat : fromHeat, 0.0F, 1.0F);
        // The bubbling loop (BubblingSound) speeds up and gets louder with the thermometer too.
        ClientParticles.VIEW_HEAT.put(view.pos().asLong(), temperature);
        view.node("brew").ifPresent(brew -> brew.setEdgeBoil(boil));
        if (tank.amount() > 0 && boil > 0.05F) {
            boilClock -= dt;
            if (boilClock <= 0.0F) {
                boilClock = 0.35F - 0.3F * boil;
                int color = lighter(DiegesisClient.liquidColor(tank));
                view.spawnInLiquid(BUBBLE, "brew", 1 + Math.round(boil * 3), color, new Vector3f(0.0F, 4.0F + 6.0F * boil, 0.0F));
                if (boil > 0.6F) {
                    view.spawnParticles(STEAM, new Vector3f(8.0F, surface + 0.5F, 8.0F), new Vector3f(0.0F, 3.0F, 0.0F), 4.0F, 1, 0xFFFFFFFF);
                }
            }
        }
        // A finished lingering brew gives off wisps of dragon's breath.
        if (data.getBoolean("Lingering") && step.equals("ready") && tank.amount() > 0) {
            lingerClock -= dt;
            if (lingerClock <= 0.0F) {
                lingerClock = 0.25F;
                view.spawnParticles(DUST, new Vector3f(8.0F, surface + 0.6F, 8.0F), new Vector3f(0.0F, 1.2F, 0.0F), 3.5F, 3, 0xFFB45CFF);
                view.spawnParticles(DUST, new Vector3f(8.0F, surface + 1.2F, 8.0F), new Vector3f(0.0F, 0.8F, 0.0F), 4.0F, 1, 0xFFE0A8FF);
            }
        }
        if (lit) {
            flameClock -= dt;
            if (flameClock <= 0.0F) {
                flameClock = 0.45F - 0.35F * boil;
                int flames = 1 + fuel + Math.round(boil * 2);
                view.spawnParticles(FLAME, new Vector3f(8.0F, 0.6F, 8.0F), new Vector3f(0.0F, 1.5F + 2.0F * boil, 0.0F), 5.5F, flames, 0xFFFFB040);
            }
        }
    }

    /** The ingredients float in the liquid while it works, and dissolve one by one while it settles. */
    private void ingredients(StationView view) {
        CompoundTag data = view.state().data();
        String step = data.getString("Step");
        String id = data.getString("Ingredient");
        int count = switch (step) {
            case "adding" -> data.getInt("Pending");
            case "stir" -> Math.max(1, data.getInt("Needed"));
            case "settle" -> (int) Math.ceil(Math.max(1, data.getInt("Needed")) * (1.0F - Math.max(0.0F, settled)));
            default -> 0;
        };
        if (id.isEmpty()) {
            count = 0;
        }
        if (!id.equals(floatKey)) {
            floatKey = id;
            floatCount = -1;
            ResourceLocation item = id.isEmpty() ? null : ResourceLocation.tryParse(id);
            ResourceLocation sprite = item == null ? null : spriteOf(item);
            floaters = sprite == null ? java.util.List.of() : java.util.List.of(new Floater(sprite, 0xFFFFFF, 3.6F));
        }
        if (count != floatCount) {
            floatCount = count;
            java.util.List<Floater> shown = floaters;
            int shownCount = count;
            view.node("brew").ifPresent(brew -> brew.setFloating(shown, shownCount));
        }
        // They go round the spoon.
        view.node("brew").ifPresent(brew -> brew.setFloatingObstacles(tipX, tipZ, 1.0F));
    }

    /** Lots of bubbles rising through a finished potion, . */
    private void celebrate(StationView view, float dt, float surface, TankContents tank) {
        String step = view.state().data().getString("Step");
        if (step.equals("ready") && tank.amount() > 0) {
            doneBubbles -= dt;
            if (doneBubbles <= 0.0F) {
                doneBubbles = 0.07F;
                int color = lighter(DiegesisClient.liquidColor(tank));
                view.spawnInLiquid(BUBBLE, "brew", 3, color, new Vector3f(0.0F, 6.0F, 0.0F));
            }
        }
    }

    /** Stands the spoon on its end where the spring has it, the handle leaning towards the middle and the way it is dragged. */
    private void poseSpoon(StationView view) {
        view.node("spoon").ifPresent(spoon -> {
            float height = 15.0F;
            float offX = (8.0F - tipX) * 0.45F + velX * 0.012F;
            float offZ = (8.0F - tipZ) * 0.45F + velZ * 0.012F;
            leaned.set(offX / height, 1.0F, offZ / height).normalize();
            lean.rotationTo(up, leaned);
            lean.getEulerAnglesYXZ(angles).mul(Mth.RAD_TO_DEG);
            spoon.moveTo(tipX - REST_X, 0.0F, tipZ - REST_Z, 0.0F);
            spoon.rotateTo(angles.x, angles.y, angles.z, 0.0F);
        });
    }

    /** The liquid's colour, opaque and a little paler, for bubbles. */
    private static int lighter(int argb) {
        int r = (argb >> 16 & 0xFF) + (255 - (argb >> 16 & 0xFF)) / 2;
        int g = (argb >> 8 & 0xFF) + (255 - (argb >> 8 & 0xFF)) / 2;
        int b = (argb & 0xFF) + (255 - (argb & 0xFF)) / 2;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
