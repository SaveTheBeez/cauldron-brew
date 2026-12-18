package com.cauldronbrew;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Whether a cauldron is being heated, by hand-lit fire or by a campfire under it. */
public final class Heat {
    public static boolean isCampfire(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(BlockTags.CAMPFIRES);
    }

    /** A burning campfire directly under the cauldron. */
    public static boolean campfireLit(Level level, BlockPos cauldron) {
        BlockState below = level.getBlockState(cauldron.below());
        return below.is(BlockTags.CAMPFIRES) && below.hasProperty(CampfireBlock.LIT) && below.getValue(CampfireBlock.LIT);
    }

    /** Works on both sides: the server knows the fires, the client gets them from LitPayload. */
    public static boolean isLit(Level level, BlockPos cauldron) {
        if (campfireLit(level, cauldron)) {
            return true;
        }
        return level instanceof ServerLevel server
                ? LitCauldrons.get(server).positions.contains(cauldron.asLong())
                : ClientLit.POSITIONS.contains(cauldron.asLong());
    }
}
