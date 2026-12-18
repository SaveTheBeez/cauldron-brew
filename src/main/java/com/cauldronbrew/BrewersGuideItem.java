package com.cauldronbrew;

import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The Brewer's Guide: dropped by witches and found in village and outpost chests. Opens a page showing how to make a brewing cauldron. */
public class BrewersGuideItem extends Item {
    /** Opens the page. Set by ClientSetup on the client; does nothing on a dedicated server. */
    public static Runnable openPage = () -> {
    };

    public BrewersGuideItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            openPage.run();
        }
        player.awardStat(Stats.ITEM_USED.get(this));
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
