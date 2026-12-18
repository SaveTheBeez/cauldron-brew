package com.cauldronbrew;

import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.state.SlotRules;
import com.pockyl.diegesis.api.state.StationSchema;
import com.pockyl.diegesis.api.state.TankSpec;
import com.pockyl.diegesis.api.station.StationType;
import net.minecraft.resources.ResourceLocation;

/** The hands-on view of a brewing cauldron with water in it, over a fire. Open it with an empty hand. */
public final class BrewStation {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, "brewing");

    public static void init() {
        Diegesis.register(Diegesis.station(ID)
                .block(ModBlocks.BREWING_CAULDRON)
                .when(BrewingCauldronBlock::hasWater)
                .schema(StationSchema.builder()
                        .slots("ingredient", 1, SlotRules.DEFAULT.maxStack(1))
                        .tank("brew", TankSpec.of(1000))
                        .build())
                .logic(BrewLogic::new)
                // Without a fire this is false, so no inventory pops up.
                .openWhen((player, pos, state) -> player.getMainHandItem().isEmpty()
                        && !player.isSecondaryUseActive()
                        && Heat.isLit(player.level(), pos))
                // Turned to face whoever opens it, so the camera is always on the open side they're standing on.
                .orientation(StationType.Orientation.PLAYER)
                .hidesBlock()
                .build());
    }
}
