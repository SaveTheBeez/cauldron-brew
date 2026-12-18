package com.cauldronbrew;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The moon's effect on brewing, at night in a world with a sky. A full moon makes potions finished under it last longer.
 * A new moon makes them a little shorter, and makes stirring, settling and the heat checks harder: they fall back faster and fill
 * a little slower.
 */
public final class Moon {
    /** How much longer a full-moon potion lasts. */
    public static final float FULL_MOON_DURATION = 1.5F;
    /** How much shorter a new-moon potion lasts. */
    public static final float NEW_MOON_DURATION = 0.8F;
    /** On a new moon: how fast the bars fill, and how fast they fall back. */
    public static final float NEW_MOON_GAIN = 0.85F;
    public static final float NEW_MOON_LOSS = 1.35F;

    private static final String POTION_KEY = "cauldronbrew_potion";

    private Moon() {
    }

    private static boolean night(Level level) {
        return level.dimensionType().natural() && level.isNight();
    }

    public static boolean isFull(Level level) {
        return night(level) && level.getMoonPhase() == 0;
    }

    public static boolean isNew(Level level) {
        return night(level) && level.getMoonPhase() == 4;
    }

    /** A bottle or arrow from this brew, made longer by a full moon or shorter by a new one. */
    public static ItemStack touch(ItemStack stack, Brew brew) {
        if (brew.fullMoon) {
            return bless(stack, FULL_MOON_DURATION, "lore.cauldronbrew.full_moon", ChatFormatting.AQUA);
        }
        if (brew.newMoon) {
            return bless(stack, NEW_MOON_DURATION, "lore.cauldronbrew.new_moon", ChatFormatting.DARK_GRAY);
        }
        return stack;
    }

    /** Every lasting effect's time multiplied by factor; instant ones (healing, harming) stay the same. Marked with a line of lore. */
    private static ItemStack bless(ItemStack stack, float factor, String lore, ChatFormatting color) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) {
            return stack;
        }
        List<MobEffectInstance> longer = new ArrayList<>();
        boolean changed = false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.getEffect().value().isInstantenous() || effect.isInfiniteDuration()) {
                longer.add(new MobEffectInstance(effect));
            } else {
                longer.add(new MobEffectInstance(effect.getEffect(), Math.max(1, Math.round(effect.getDuration() * factor)),
                        effect.getAmplifier(), effect.isAmbient(), effect.isVisible(), effect.showIcon()));
                changed = true;
            }
        }
        if (!changed) {
            return stack;
        }
        // The effects are set on the bottle itself, so it keeps its usual name (set as its name) and colour. The potion it was
        // made from is noted in its custom data, for other mods or data packs that want to know.
        Component name = stack.getHoverName().copy().withStyle(style -> style.withItalic(false));
        ItemStack blessed = stack.copy();
        contents.potion().flatMap(Holder::unwrapKey).ifPresent(key -> {
            CompoundTag tag = new CompoundTag();
            tag.putString(POTION_KEY, key.location().toString());
            blessed.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        });
        blessed.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(contents.getColor()), longer));
        blessed.set(DataComponents.CUSTOM_NAME, name);
        blessed.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable(lore)
                .withStyle(style -> style.withItalic(false).withColor(color)))));
        return blessed;
    }
}
