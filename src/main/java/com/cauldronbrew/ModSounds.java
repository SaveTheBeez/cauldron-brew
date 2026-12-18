package com.cauldronbrew;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The mod's own sounds (assets/cauldronbrew/sounds.json). */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, CauldronBrew.MOD_ID);

    /** A brew bubbling: SaveTheBeez's recording, made into a seamless loop. Played by BubblingSound. */
    public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLING = SOUNDS.register("block.brewing_cauldron.bubbling",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID,
                    "block.brewing_cauldron.bubbling")));

    private ModSounds() {
    }
}
