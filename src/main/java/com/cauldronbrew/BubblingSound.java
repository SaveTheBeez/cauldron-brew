package com.cauldronbrew;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Client only: the bubbling of one lit brewing cauldron, looped for as long as it is lit and has liquid in it. The hotter it is
 * (blaze powder, or holding Space in the brewing view) the louder it gets and the faster it plays; a ruined brew sounds lower.
 */
public final class BubblingSound extends AbstractTickableSoundInstance {
    private final long key;
    private float targetVolume;
    private float targetPitch;

    public BubblingSound(BlockPos pos) {
        super(ModSounds.BUBBLING.get(), SoundSource.BLOCKS, RandomSource.create());
        this.key = pos.asLong();
        this.x = pos.getX() + 0.5;
        this.y = pos.getY() + 0.7;
        this.z = pos.getZ() + 0.5;
        this.looping = true;
        this.delay = 0;
        this.attenuation = SoundInstance.Attenuation.LINEAR;
        aim();
        this.volume = targetVolume;
        this.pitch = targetPitch;
    }

    /** How hot this cauldron is, 0 to 1: its blaze powder, or the thermometer if it is open in the brewing view and hotter. */
    static float heat(long key, int look) {
        float fromFuel = (look & 3) / 3.0F;
        Float viewed = ClientParticles.VIEW_HEAT.get(key);
        return Math.max(fromFuel, viewed == null ? 0.0F : viewed);
    }

    private void aim() {
        Integer look = ClientLit.LOOKS.get(key);
        int value = look == null ? 0 : look;
        float heat = heat(key, value);
        boolean murky = (value & 4) != 0;
        targetVolume = 0.3F + 0.6F * heat;
        // Playing it faster is what makes it sound like a harder boil.
        targetPitch = (murky ? 0.75F : 0.9F) + 0.35F * heat;
    }

    @Override
    public void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !ClientLit.LOOKS.containsKey(key) || !BrewingCauldronBlock.hasWater(level.getBlockState(BlockPos.of(key)))) {
            stop(); // The fire went out, the cauldron emptied or broke, or the world closed.
            return;
        }
        aim();
        // Ease toward the new loudness and speed rather than jumping.
        volume = Mth.lerp(0.1F, volume, targetVolume);
        pitch = Mth.lerp(0.1F, pitch, targetPitch);
    }

    public void end() {
        stop();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
