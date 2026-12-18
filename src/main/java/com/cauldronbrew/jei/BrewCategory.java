package com.cauldronbrew.jei;

import com.cauldronbrew.Brew;
import com.cauldronbrew.CauldronBrew;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class BrewCategory implements IRecipeCategory<BrewRecipe> {
    public static final RecipeType<BrewRecipe> TYPE = RecipeType.create(CauldronBrew.MOD_ID, "brewing", BrewRecipe.class);

    private final IDrawable icon;

    public BrewCategory(IGuiHelper helper) {
        this.icon = helper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(com.cauldronbrew.ModItems.BREWING_CAULDRON.get()));
    }

    @Override
    public RecipeType<BrewRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.cauldronbrew.category");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public int getWidth() {
        return 126;
    }

    @Override
    public int getHeight() {
        return 44;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, BrewRecipe recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 4, 4).addItemStacks(recipe.inputs());
        // The step takes one of the ingredient for each bottle.
        List<ItemStack> counted = recipe.ingredients().stream().map(stack -> stack.copyWithCount(Brew.neededFor(3))).toList();
        builder.addSlot(RecipeIngredientRole.INPUT, 40, 4).addItemStacks(counted);
        builder.addSlot(RecipeIngredientRole.CATALYST, 40, 24).addItemStack(new ItemStack(com.cauldronbrew.ModItems.BREWING_CAULDRON.get()));
        builder.addSlot(RecipeIngredientRole.OUTPUT, 104, 4).addItemStack(recipe.output());
    }

    @Override
    public void draw(BrewRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        var font = Minecraft.getInstance().font;
        graphics.drawString(font, "+", 26, 8, 0xFF555555, false);
        graphics.drawString(font, ">", 78, 8, 0xFF555555, false);
        graphics.drawString(font, Component.translatable("jei.cauldronbrew.how"), 4, 30, 0xFF555555, false);
    }
}
