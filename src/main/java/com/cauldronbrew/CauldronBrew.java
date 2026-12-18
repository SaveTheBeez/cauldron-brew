package com.cauldronbrew;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(CauldronBrew.MOD_ID)
public class CauldronBrew {
    public static final String MOD_ID = "cauldronbrew";

    public CauldronBrew(IEventBus modBus, ModContainer container, Dist dist) {
        // A server config: each world (and each server) has its own, and players joining get the server's, so the book and the
        // tooltips match the rules the server plays by. The file is saves/<world>/serverconfig/cauldronbrew-server.toml.
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        BrewStation.init();
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModPotions.EFFECTS.register(modBus);
        ModPotions.POTIONS.register(modBus);
        GuideLoot.SERIALIZERS.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        modBus.addListener(ModItems::addToTabs);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToClient(
                LitPayload.TYPE, LitPayload.CODEC, (payload, context) -> ClientHooks.receive(payload)));
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> {
            event.addListener(CauldronRecipes.INSTANCE);
            event.addListener(HeatTiers.INSTANCE);
        });
        NeoForge.EVENT_BUS.addListener(CauldronHeat::onRightClick);
        NeoForge.EVENT_BUS.addListener(Bottling::onRightClick);
        NeoForge.EVENT_BUS.addListener(CauldronHeat::onPlace);
        NeoForge.EVENT_BUS.addListener(CauldronHeat::onLevelTick);
        NeoForge.EVENT_BUS.addListener(CauldronHeat::onServerStopped);
        if (dist.isClient()) {
            NeoForge.EVENT_BUS.addListener(ClientParticles::onClientTick);
            modBus.addListener(ClientSetup::registerColors);
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(ClientSetup::init));
        }
    }
}
