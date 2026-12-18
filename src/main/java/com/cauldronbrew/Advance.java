package com.cauldronbrew;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Gives the mod's advancements (data/cauldronbrew/advancement). */
public final class Advance {
    public static void grant(ServerPlayer player, String name) {
        if (player.server == null) {
            return;
        }
        AdvancementHolder holder = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, name));
        if (holder != null) {
            player.getAdvancements().award(holder, "done");
        }
    }

    private Advance() {
    }
}
