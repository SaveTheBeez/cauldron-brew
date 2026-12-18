package com.cauldronbrew.jei;

import net.minecraft.world.item.ItemStack;

import java.util.List;

/** One cauldron step as JEI shows it: potion in, three of an ingredient, potion out. */
public record BrewRecipe(List<ItemStack> inputs, List<ItemStack> ingredients, ItemStack output) {
}
