package com.cauldronbrew;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CauldronBrew.MOD_ID);

    /** A glass bottle and gunpowder. Fills with a splash potion from a cauldron. */
    public static final DeferredItem<Item> EMPTY_SPLASH_BOTTLE =
            ITEMS.registerSimpleItem("empty_splash_bottle", new Item.Properties());


    public static final DeferredItem<BrewingCauldronItem> BREWING_CAULDRON = ITEMS.register("brewing_cauldron",
            () -> new BrewingCauldronItem(ModBlocks.BREWING_CAULDRON.get(), new Item.Properties()));

    /** Found on witches and in village and outpost chests: shows how to craft the brewing cauldron. */
    public static final DeferredItem<BrewersGuideItem> BREWERS_GUIDE = ITEMS.register("brewers_guide",
            () -> new BrewersGuideItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));

    public static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(EMPTY_SPLASH_BOTTLE);
        } else if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(BREWING_CAULDRON);
            event.accept(BREWERS_GUIDE);
        }
    }
}
