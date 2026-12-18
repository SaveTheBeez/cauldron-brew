package com.cauldronbrew;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

public final class CauldronHeat {
    private static boolean canHeat(BlockState state) {
        return BrewingCauldronBlock.is(state);
    }

    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (player.isSpectator() || !player.mayBuild() || !canHeat(level.getBlockState(pos))) {
            return;
        }
        if (level instanceof ServerLevel watched && Heat.isCampfire(level, pos.below())) {
            LitCauldrons known = LitCauldrons.get(watched);
            if (known.watching.add(pos.asLong())) {
                known.setDirty();
            }
        }

        boolean flint = stack.is(Items.FLINT_AND_STEEL);
        boolean lighter = flint || stack.is(Items.FIRE_CHARGE);
        boolean shovel = stack.is(ItemTags.SHOVELS);
        // An empty hand on a cauldron that can't be brewed in yet: say what is missing.
        if (stack.isEmpty() && event.getHand() == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive()) {
            String missing = !BrewingCauldronBlock.hasWater(level.getBlockState(pos)) ? "message.cauldronbrew.try_filling"
                    : !Heat.isLit(level, pos) ? "message.cauldronbrew.try_lighting" : null;
            if (missing != null) {
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable(missing), true); // Once, from the server.
                }
                return;
            }
        }
        if (!lighter && !shovel) {
            return;
        }

        if (!(level instanceof ServerLevel server)) {
            // Stops vanilla from placing a fire block next to the cauldron.
            if (lighter) {
                finish(event);
            }
            return;
        }

        LitCauldrons data = LitCauldrons.get(server);
        long key = pos.asLong();

        if (lighter && Heat.campfireLit(level, pos)) {
            finish(event); // Already burning from the campfire: don't waste the flint.
            return;
        }

        if (lighter) {
            if (data.positions.add(key)) {
                data.setDirty();
                if (player instanceof net.minecraft.server.level.ServerPlayer lighter1) {
                    Advance.grant(lighter1, "root");
                }
                if (flint) {
                    stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(event.getHand()));
                    play(server, pos, SoundEvents.FLINTANDSTEEL_USE);
                } else {
                    stack.consume(1, player);
                    play(server, pos, SoundEvents.FIRECHARGE_USE);
                }
            }
        } else if (data.positions.remove(key)) {
            data.setDirty();
            if (!Heat.campfireLit(level, pos)) {
                clearLight(server, pos);
            }
            stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(event.getHand()));
            play(server, pos, SoundEvents.FIRE_EXTINGUISH);
        } else {
            return; // Not lit: leave the shovel click alone.
        }

        player.swing(event.getHand(), true);
        finish(event);
    }

    private static void finish(PlayerInteractEvent.RightClickBlock event) {
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
    }

    private static void play(ServerLevel level, BlockPos pos, SoundEvent sound) {
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    /** A brewing cauldron with a campfire under it is watched from then on: lit whenever the campfire is. */
    public static void watchIfOnCampfire(ServerLevel level, BlockPos cauldron) {
        if (Heat.isCampfire(level, cauldron.below())) {
            LitCauldrons data = LitCauldrons.get(level);
            if (data.watching.add(cauldron.asLong())) {
                data.setDirty();
            }
        }
    }

    /** A cauldron placed on a campfire, or a campfire placed under a cauldron, is watched from then on. */
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState placed = event.getPlacedBlock();
        BlockPos cauldron = null;
        if (placed.is(BlockTags.CAMPFIRES) && canHeat(level.getBlockState(pos.above()))) {
            cauldron = pos.above();
        } else if (BrewingCauldronBlock.is(placed) && Heat.isCampfire(level, pos.below())) {
            cauldron = pos;
        }
        if (cauldron != null) {
            LitCauldrons data = LitCauldrons.get(level);
            if (data.watching.add(cauldron.asLong())) {
                data.setDirty();
            }
        }
    }

    /** Smoke and a hiss when a brew fails; bubbles and a chime when it finishes. */
    public static void react(ServerLevel level, BlockPos at, Brew.Event result) {
        if (result == Brew.Event.FAILED) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 20, 0.25, 0.1, 0.25, 0.02);
            play(level, at, SoundEvents.FIRE_EXTINGUISH);
        } else if (result == Brew.Event.FINISHED) {
            level.sendParticles(ParticleTypes.BUBBLE_POP, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 40, 0.3, 0.1, 0.3, 0.05);
            play(level, at, SoundEvents.AMETHYST_BLOCK_CHIME);
        }
    }

    /** How bright the fire burns: the config's light, a little brighter for each blaze powder in the brew. */
    private static int lightFor(Brew brew) {
        int base = Config.LIGHT_LEVEL.get();
        if (base <= 0) {
            return 0;
        }
        int fuel = brew == null || brew.murky ? 0 : brew.fuel;
        return Math.min(15, base + fuel);
    }

    private static final Map<ResourceKey<Level>, LitPayload> LAST_SENT = new HashMap<>();
    
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 4 != 0) {
            return;
        }
        LitCauldrons data = LitCauldrons.get(level);
        // Forget brews whose cauldron was emptied or broken.
        if (data.brews.keySet().removeIf(key -> {
            BlockPos pos = BlockPos.of(key);
            return level.isLoaded(pos) && !BrewingCauldronBlock.hasWater(level.getBlockState(pos));
        })) {
            data.setDirty();
        }

        LongOpenHashSet all = new LongOpenHashSet(data.positions);
        all.addAll(data.watching);
        TreeMap<Long, Integer> litLooks = new TreeMap<>(); // Sorted, so the same fires always make the same message.
        for (LongIterator it = all.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            BlockPos pos = BlockPos.of(key);
            if (!level.isLoaded(pos)) {
                continue;
            }
            if (!canHeat(level.getBlockState(pos))) {
                // Broken, or filled with something else.
                boolean changed = data.positions.remove(key);
                changed |= data.watching.remove(key);
                if (changed) {
                    data.setDirty();
                }
                clearLight(level, pos);
                continue;
            }
            if (data.watching.contains(key) && !Heat.isCampfire(level, pos.below())) {
                data.watching.remove(key);
                data.setDirty();
            }
            if (!data.positions.contains(key) && !Heat.campfireLit(level, pos)) {
                clearLight(level, pos);
                continue;
            }
            Brew brew = data.brews.get(key);
            litLooks.put(key, look(brew));
            int light = lightFor(brew);
            BlockPos above = pos.above();
            BlockState aboveState = level.getBlockState(above);
            if (light > 0 && (aboveState.isAir() && !aboveState.is(Blocks.LIGHT)
                    || aboveState.is(Blocks.LIGHT) && aboveState.getValue(LightBlock.LEVEL) != light)) {
                level.setBlock(above, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light), 3);
            }
            // The flames, smoke and bubbles are drawn by each player's game from the look sent below (ClientParticles),
            // so no particle packets go out every few ticks for every lit cauldron.
        }

        // Tell the players what is lit, how each looks and what colour each brew is: when it changes, and every two seconds
        // while anything is lit (for players who just arrived).
        TreeMap<Long, Integer> shown = new TreeMap<>();
        data.brews.forEach((key, brew) -> {
            if (brew.color() >= 0) {
                shown.put(key, brew.color());
            }
        });
        LitPayload payload = new LitPayload(new ArrayList<>(litLooks.keySet()), new ArrayList<>(litLooks.values()),
                new ArrayList<>(shown.keySet()), new ArrayList<>(shown.values()));
        boolean refresh = !litLooks.isEmpty() && level.getGameTime() % 40 == 0;
        if (!payload.equals(LAST_SENT.get(level.dimension())) || refresh) {
            LAST_SENT.put(level.dimension(), payload);
            PacketDistributor.sendToPlayersInDimension(level, payload);
        }
    }

    /** Removes the light we put above the cauldron, and nothing else. */
    private static void clearLight(ServerLevel level, BlockPos cauldron) {
        BlockPos above = cauldron.above();
        if (level.getBlockState(above).is(Blocks.LIGHT)) {
            level.removeBlock(above, false);
        }
    }

    /**
     * What players need to draw and hear a lit cauldron: the blaze powder in it (bits 0-1), ruined (bit 2), finished and waiting
     * (bit 3), a finished lingering brew (bit 4).
     */
    private static int look(Brew brew) {
        if (brew == null) {
            return 0;
        }
        int fuel = brew.murky ? 0 : Math.min(3, brew.fuel);
        boolean ready = !brew.murky && brew.phase == Brew.Phase.READY && !brew.isPlainWater();
        boolean lingering = ready && brew.potion.is(net.minecraft.world.item.Items.LINGERING_POTION);
        return fuel | (brew.murky ? 4 : 0) | (ready ? 8 : 0) | (lingering ? 16 : 0);
    }

    /** Forgets what was last sent when a world closes, so the next world starts fresh. */
    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        LAST_SENT.clear();
    }
}
