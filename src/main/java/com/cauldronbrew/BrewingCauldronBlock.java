package com.cauldronbrew;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The cauldron potions are brewed in. It holds water like a vanilla cauldron (LEVEL 0 to 3) and wears out like an anvil:
 * USES counts the finished brews, CRACKS (0 to 2) is how worn it looks, and it breaks after the last brew is bottled.
 * Iron blocks repair it while it is empty and unlit; three make it as good as new.
 */
public class BrewingCauldronBlock extends Block {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 3);
    public static final IntegerProperty USES = IntegerProperty.create("uses", 0, 20);
    public static final IntegerProperty CRACKS = IntegerProperty.create("cracks", 0, 2);

    private static final VoxelShape INSIDE = box(2.0, 4.0, 2.0, 14.0, 16.0, 14.0);
    private static final VoxelShape SHAPE = Shapes.join(Shapes.block(),
            Shapes.or(box(0.0, 0.0, 4.0, 16.0, 3.0, 12.0), box(4.0, 0.0, 0.0, 12.0, 3.0, 16.0),
                    box(2.0, 0.0, 2.0, 14.0, 3.0, 14.0), INSIDE),
            BooleanOp.ONLY_FIRST);

    public BrewingCauldronBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LEVEL, 0).setValue(USES, 0).setValue(CRACKS, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL, USES, CRACKS);
    }

    public static boolean is(BlockState state) {
        return state.is(ModBlocks.BREWING_CAULDRON.get());
    }

    /** A brewing cauldron with water in it. */
    public static boolean hasWater(BlockState state) {
        return is(state) && state.getValue(LEVEL) > 0;
    }

    /** How many brews it lasts, from the config. */
    public static int lifetime() {
        return Config.SPEC.isLoaded() ? Math.min(20, Config.BREWS_PER_CAULDRON.get()) : 20;
    }

    /** The look for this many uses: whole, cracked from a third of its life, badly cracked from two thirds. */
    public static int cracksFor(int uses) {
        return Math.min(2, uses * 3 / Math.max(1, lifetime()));
    }

    public static BlockState withUses(BlockState state, int uses) {
        int clamped = Math.max(0, Math.min(20, uses));
        return state.setValue(USES, clamped).setValue(CRACKS, cracksFor(clamped));
    }

    /** Placed on a campfire (by anyone or anything): watch it, so the campfire lights it. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level instanceof ServerLevel server && !oldState.is(state.getBlock())) {
            CauldronHeat.watchIfOnCampfire(server, pos);
        }
    }

    /** A campfire placed, lit or put out under it: watch it either way (the fire tick works out whether it burns). */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, neighborPos, movedByPiston);
        if (level instanceof ServerLevel server && neighborPos.equals(pos.below())) {
            CauldronHeat.watchIfOnCampfire(server, pos);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getInteractionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return INSIDE;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return state.getValue(LEVEL);
    }

    /** The placed block takes the wear saved on the item (vanilla copies the block_state component onto the state). */
    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        BlockItemStateProperties saved = context.getItemInHand().get(DataComponents.BLOCK_STATE);
        if (saved != null) {
            Integer uses = saved.get(USES);
            if (uses != null) {
                state = withUses(state, uses);
            }
        }
        return state;
    }

    /** Water in and out with buckets and bottles, and repairs with iron blocks. Brews are handled in Bottling first. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        int water = state.getValue(LEVEL);
        if (stack.is(Items.WATER_BUCKET)) {
            if (water == 3) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.BUCKET)));
                setWater(level, pos, state, 3, SoundEvents.BUCKET_EMPTY);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(Items.POTION) && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER)) {
            if (water == 3) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE)));
                setWater(level, pos, state, water + 1, SoundEvents.BOTTLE_EMPTY);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(Items.BUCKET) && water == 3) {
            if (!level.isClientSide) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.WATER_BUCKET)));
                setWater(level, pos, state, 0, SoundEvents.BUCKET_FILL);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(Items.GLASS_BOTTLE) && water > 0) {
            if (!level.isClientSide) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player,
                        PotionContents.createItemStack(Items.POTION, Potions.WATER)));
                setWater(level, pos, state, water - 1, SoundEvents.BOTTLE_FILL);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(Items.IRON_BLOCK) && water == 0 && state.getValue(USES) > 0 && Config.DURABILITY.get()) {
            if (Heat.isLit(level, pos)) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.cauldronbrew.repair_unlit"), true);
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide) {
                // Three blocks make it whole.
                int mend = (lifetime() + 2) / 3;
                level.setBlockAndUpdate(pos, withUses(state, state.getValue(USES) - mend));
                stack.consume(1, player);
                level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8F, 1.2F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // Anything else in hand on a cauldron ready to brew (blocks aside, which get placed): the brewing view needs an empty hand.
        if (water > 0 && hand == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive()
                && !(stack.getItem() instanceof net.minecraft.world.item.BlockItem) && Heat.isLit(level, pos)) {
            if (!level.isClientSide) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.cauldronbrew.empty_hand"), true);
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private static void setWater(Level level, BlockPos pos, BlockState state, int water, SoundEvent sound) {
        level.setBlockAndUpdate(pos, state.setValue(LEVEL, water));
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(null, water > state.getValue(LEVEL) ? GameEvent.FLUID_PLACE : GameEvent.FLUID_PICKUP, pos);
    }

    /** One bottle taken from a brew. Returns false if that was the last use and the cauldron broke. */
    public static boolean lowerLevel(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!is(state)) {
            return true;
        }
        int water = Math.max(0, state.getValue(LEVEL) - 1);
        level.setBlockAndUpdate(pos, state.setValue(LEVEL, water));
        if (water == 0) {
            return breakIfWorn(level, pos);
        }
        return true;
    }

    /** A brew was bottled for the first time: the cauldron wears by one. */
    public static void wear(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!is(state) || !Config.DURABILITY.get()) {
            return;
        }
        int before = state.getValue(CRACKS);
        BlockState worn = withUses(state, state.getValue(USES) + 1);
        level.setBlockAndUpdate(pos, worn);
        if (worn.getValue(CRACKS) > before || worn.getValue(USES) >= lifetime()) {
            // A crack opens: the same sound an anvil makes as it gets damaged.
            level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.5F, 0.8F);
        }
    }

    /** Breaks the cauldron, like an anvil, once it is empty and has no brews left in it. */
    public static boolean breakIfWorn(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!is(state) || !Config.DURABILITY.get() || state.getValue(USES) < lifetime() || state.getValue(LEVEL) > 0) {
            return true;
        }
        level.removeBlock(pos, false);
        level.levelEvent(LevelEvent.SOUND_ANVIL_BROKEN, pos, 0);
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        return false;
    }
}
