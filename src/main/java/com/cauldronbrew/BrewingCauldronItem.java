package com.cauldronbrew;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** The brewing cauldron as an item: shows how many brews it has left. */
public class BrewingCauldronItem extends BlockItem {
    public BrewingCauldronItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        if (!Config.SPEC.isLoaded() || !Config.DURABILITY.get()) {
            return;
        }
        BlockItemStateProperties saved = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY);
        Integer uses = saved.get(BrewingCauldronBlock.USES);
        int left = Math.max(0, BrewingCauldronBlock.lifetime() - (uses == null ? 0 : uses));
        tooltip.add(Component.translatable("tooltip.cauldronbrew.brews_left", left, BrewingCauldronBlock.lifetime())
                .withStyle(ChatFormatting.GRAY));
    }
}
