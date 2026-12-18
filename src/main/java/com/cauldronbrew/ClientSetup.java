package com.cauldronbrew;

import com.pockyl.diegesis.api.client.DiegesisClient;
import net.minecraft.resources.ResourceLocation;
import com.pockyl.diegesis.api.client.book.BookStyle;
import com.pockyl.diegesis.api.client.LiquidLook;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

public final class ClientSetup {
    /** Tints the liquid in a placed cauldron with the potion's colour. */
    public static void registerColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> {
            if (level == null || pos == null) {
                return -1;
            }
            Integer color = ClientLit.COLORS.get(pos.asLong());
            return color != null ? color : BiomeColors.getAverageWaterColor(level, pos);
        }, ModBlocks.BREWING_CAULDRON.get());
    }

    public static void init() {
        BrewersGuideItem.openPage = ClientGuide::open;
        DiegesisClient.registerBehavior(BrewStation.ID, view -> new BrewBehavior());
        // A purple cover with gold corners (textures/entity/book_cover.png), on Diegesis's own paper.
        DiegesisClient.addBook(BrewStation.ID, view -> new RecipeBook(), BookStyle.DEFAULT.withTextures(
                ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, "textures/entity/book_cover.png"),
                BookStyle.DEFAULT.paper()));
        DiegesisClient.registerLiquid(Brew.MURK, LiquidLook.of(0xF04A3F2A).thick(0.6F));
        BuiltInRegistries.POTION.holders().forEach(potion -> {
            int color = new PotionContents(potion).getColor();
            DiegesisClient.registerLiquid(Brew.liquidFor(potion.key().location()),
                    LiquidLook.of(0xD0000000 | (color & 0xFFFFFF)));
        });
    }
}
