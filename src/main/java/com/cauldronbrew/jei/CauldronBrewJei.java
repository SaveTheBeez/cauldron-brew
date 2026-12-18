package com.cauldronbrew.jei;

import com.cauldronbrew.CauldronBrew;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Shows the potion recipes in JEI as cauldron steps. They are taken from JEI's own brewing list, so recipes added by other mods appear
 * too. Recipes from data packs are not shown. Only loaded when JEI is installed.
 */
@JeiPlugin
public class CauldronBrewJei implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, "jei");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new BrewCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(VanillaTypes.ITEM_STACK, new ItemStack(com.cauldronbrew.ModItems.BREWING_CAULDRON.get()), BrewCategory.TYPE);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        var manager = runtime.getRecipeManager();
        List<BrewRecipe> recipes = manager.createRecipeLookup(RecipeTypes.BREWING).includeHidden().get()
                .map((IJeiBrewingRecipe brewing) -> new BrewRecipe(brewing.getPotionInputs(), brewing.getIngredients(), brewing.getPotionOutput()))
                .toList();
        manager.addRecipes(BrewCategory.TYPE, recipes);
    }
}
