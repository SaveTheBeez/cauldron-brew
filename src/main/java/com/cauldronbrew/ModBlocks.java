package com.cauldronbrew;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CauldronBrew.MOD_ID);

    /** Crafted from iron blocks, amethyst blocks and gold ingots. The only cauldron potions can be brewed in. */
    public static final DeferredBlock<BrewingCauldronBlock> BREWING_CAULDRON = BLOCKS.register("brewing_cauldron",
            () -> new BrewingCauldronBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CAULDRON)));

    private ModBlocks() {
    }
}
