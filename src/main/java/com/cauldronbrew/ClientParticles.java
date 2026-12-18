package com.cauldronbrew;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Map;

/**
 * Client only: the flames under lit cauldrons, the steam over them and the bubbles and swirls of their brews. Drawn here from what the
 * server sends (ClientLit) rather than sent as particles, so a room full of cauldrons costs no network traffic.
 */
public final class ClientParticles {
    /** Cauldrons further away than this aren't drawn (the same distance the server used to send particles to). */
    private static final double RANGE_SQR = 32.0 * 32.0;
    /** The bubbling loops are started within this distance. */
    private static final double HEARING_SQR = 16.0 * 16.0;
    /** The loops playing now, by cauldron. */
    private static final Map<Long, BubblingSound> PLAYING = new java.util.HashMap<>();
    /** The thermometer's heat of the cauldron open in the brewing view (set by BrewBehavior), so its bubbling speeds up too. */
    public static final Map<Long, Float> VIEW_HEAT = new java.util.HashMap<>();
    private static int clock;

    private ClientParticles() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Player player = minecraft.player;
        if (level == null || player == null) {
            PLAYING.clear(); // Left the world: the sound manager stops everything itself.
            VIEW_HEAT.clear();
            return;
        }
        if (minecraft.isPaused() || ++clock % 4 != 0) {
            return;
        }
        bubbling(level, player);
        RandomSource random = level.random;
        for (Map.Entry<Long, Integer> entry : ClientLit.LOOKS.entrySet()) {
            BlockPos pos = BlockPos.of(entry.getKey());
            if (pos.distToCenterSqr(player.position()) > RANGE_SQR || !level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!BrewingCauldronBlock.is(state)) {
                continue;
            }
            draw(level, random, pos, state, entry.getValue());
        }
    }

    private static void draw(ClientLevel level, RandomSource random, BlockPos pos, BlockState state, int look) {
        int fuel = look & 3;
        boolean murky = (look & 4) != 0;
        boolean ready = (look & 8) != 0;
        boolean lingering = (look & 16) != 0;
        double x = pos.getX();
        double y = pos.getY();
        double z = pos.getZ();
        int water = state.getValue(BrewingCauldronBlock.LEVEL);
        double surface = y + 0.375 + water * 0.1875;

        // White smoke rising from the opening, dark if the brew is ruined.
        burst(level, random, murky ? ParticleTypes.LARGE_SMOKE : ParticleTypes.WHITE_SMOKE, x + 0.5, y + 1.05, z + 0.5,
                2, 0.18, 0.05, 0.18, 0.01);
        if (water > 0) {
            if (fuel > 0 && random.nextInt(4) < fuel) {
                // The hotter the fire, the harder it boils.
                burst(level, random, ParticleTypes.BUBBLE_POP, x + 0.5, surface + 0.05, z + 0.5, fuel * 2, 0.25, 0.03, 0.25, 0.02);
            }
            Integer color = ClientLit.COLORS.get(pos.asLong());
            if (color != null && !murky) {
                // The swirls a potion effect gives off, in the potion's colour.
                burst(level, random, ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF000000 | color),
                        x + 0.5, surface + 0.05, z + 0.5, 2, 0.2, 0.02, 0.2, 0.0);
                if (ready) {
                    // A finished potion bubbles away to show it is ready.
                    burst(level, random, ParticleTypes.BUBBLE_POP, x + 0.5, surface + 0.05, z + 0.5, 6, 0.25, 0.03, 0.25, 0.02);
                }
            }
            if (lingering) {
                // A finished lingering brew gives off a little dragon's breath.
                burst(level, random, ParticleTypes.DRAGON_BREATH, x + 0.5, surface + 0.15, z + 0.5, 2, 0.2, 0.05, 0.2, 0.01);
            }
        }

        crackle(level, random, pos, fuel);

        // Small flames in the gap between the feet, on all four sides.
        double along = 0.35 + random.nextDouble() * 0.3;
        flame(level, random, x + along, y + 0.02, z + 0.08);
        flame(level, random, x + along, y + 0.02, z + 0.92);
        flame(level, random, x + 0.08, y + 0.02, z + along);
        flame(level, random, x + 0.92, y + 0.02, z + along);
        // Blaze powder makes the fire bigger: tall flames from 2, sparks from 3.
        if (fuel >= 2) {
            burst(level, random, ParticleTypes.FLAME, x + 0.5, y + 0.05, z + 0.5, fuel - 1, 0.3, 0.0, 0.3, 0.005);
        }
        if (fuel >= 3 && random.nextInt(3) == 0) {
            burst(level, random, ParticleTypes.LAVA, x + 0.5, y + 0.1, z + 0.5, 1, 0.25, 0.0, 0.25, 0.0);
        }
    }

    /**
     * The fire under it: a campfire's crackle, louder with each blaze powder but always at the same pace. A cauldron on a real
     * campfire already has the campfire's own crackle, so it only gets the extra for its blaze powder. Called every 4 ticks.
     */
    private static void crackle(ClientLevel level, RandomSource random, BlockPos pos, int fuel) {
        boolean onCampfire = Heat.campfireLit(level, pos);
        float volume = (onCampfire ? 0.0F : 0.45F) + 0.35F * fuel / 3.0F;
        if (volume > 0.01F && random.nextFloat() < 0.3F) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS,
                    volume, 0.9F + random.nextFloat() * 0.2F, false);
        }
    }

    /** Starts the bubbling loop for each lit cauldron with liquid in hearing range; each loop stops itself when it should. */
    private static void bubbling(ClientLevel level, Player player) {
        // Forget loops that have finished (they stop themselves) or that the game had no room to play; they start again below.
        PLAYING.values().removeIf(sound -> sound.isStopped() || !Minecraft.getInstance().getSoundManager().isActive(sound));
        for (long key : ClientLit.LOOKS.keySet()) {
            BlockPos pos = BlockPos.of(key);
            if (PLAYING.containsKey(key) || pos.distToCenterSqr(player.position()) > HEARING_SQR
                    || !BrewingCauldronBlock.hasWater(level.getBlockState(pos))) {
                continue;
            }
            BubblingSound sound = new BubblingSound(pos);
            PLAYING.put(key, sound);
            Minecraft.getInstance().getSoundManager().play(sound);
        }
        // Too far away now: stop it, so walking off doesn't leave loops running.
        PLAYING.entrySet().removeIf(entry -> {
            if (BlockPos.of(entry.getKey()).distToCenterSqr(player.position()) > HEARING_SQR * 1.2) {
                entry.getValue().end();
                return true;
            }
            return false;
        });
    }

    private static void flame(ClientLevel level, RandomSource random, double x, double y, double z) {
        burst(level, random, ParticleTypes.SMALL_FLAME, x, y, z, 1, 0.02, 0.0, 0.02, 0.0);
    }

    /** Spreads and moves particles the way the server's sendParticles does, so they look as they did before. */
    private static void burst(ClientLevel level, RandomSource random, ParticleOptions type, double x, double y, double z,
                              int count, double dx, double dy, double dz, double speed) {
        for (int i = 0; i < count; i++) {
            level.addParticle(type,
                    x + random.nextGaussian() * dx, y + random.nextGaussian() * dy, z + random.nextGaussian() * dz,
                    random.nextGaussian() * speed, random.nextGaussian() * speed, random.nextGaussian() * speed);
        }
    }
}
