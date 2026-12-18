package com.cauldronbrew;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.InstantenousMobEffect;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.alchemy.Potion;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;

/** The foul brew: what a ruined brew becomes when it is bottled anyway. */
public final class ModPotions {
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, CauldronBrew.MOD_ID);
    public static final DeferredRegister<Potion> POTIONS = DeferredRegister.create(Registries.POTION, CauldronBrew.MOD_ID);

    /** Drinking it hurts for half a heart to two and a half hearts. */
    public static final DeferredHolder<MobEffect, MobEffect> FOUL = EFFECTS.register("foul", Foul::new);

    public static final DeferredHolder<Potion, Potion> FOUL_BREW = POTIONS.register("foul_brew",
            () -> new Potion(new MobEffectInstance(FOUL)));

    private ModPotions() {
    }

    public static final class Foul extends InstantenousMobEffect {
        public Foul() {
            super(MobEffectCategory.HARMFUL, 0x4A3F2A);
        }

        @Override
        public void applyInstantenousEffect(@Nullable Entity source, @Nullable Entity indirectSource, LivingEntity entity,
                                            int amplifier, double health) {
            // Only when drunk: a splash or lingering foul brew (thrown, or a cloud) does nothing.
            if (source != entity || entity.level().isClientSide) {
                return;
            }
            int damage = entity.getRandom().nextIntBetweenInclusive(1, 5);
            entity.hurt(entity.damageSources().magic(), damage);
        }
    }
}
