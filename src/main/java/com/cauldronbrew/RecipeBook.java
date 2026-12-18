package com.cauldronbrew;

import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.book.BookPage;
import com.pockyl.diegesis.api.client.book.BookPageDrawer;
import com.pockyl.diegesis.api.client.book.BookSource;
import com.pockyl.diegesis.api.client.book.BookTab;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.List;

/**
 * The book of potions beside the cauldron. Each page is a potion with the ingredients, in order, that make it from water. Clicking a page
 * picks that recipe: the cauldron then tells which ingredient comes next, ruins the brew if a wrong one goes in, and celebrates when the
 * potion is finished.
 */
public final class RecipeBook implements BookSource {
    private List<BookPage> pages;

    @Override
    public List<BookPage> pages(StationView view) {
        if (pages == null) {
            pages = build(view);
        }
        StepPage.remember(view);
        return pages; // Never swapped or reordered, so every potion stays in its place in the list.
    }

    /**
     * The book's own list of potions on the left. The right page is always drawn by the mod: the recipe picked out, with its
     * ingredients and, while it is followed, the instructions for each step.
     */
    @Override
    public BookPageDrawer drawer(BookPage page) {
        return StepPage.PAGE;
    }

    /** The pages stay in the order they're built in (sorted by name below). */
    @Override
    public boolean sorted() {
        return false;
    }

    private static List<BookPage> build(StationView view) {
        PotionGraph graph = PotionGraph.get(view.level().potionBrewing());
        List<BookPage> list = new ArrayList<>();
        for (ResourceLocation id : graph.reachable()) {
            Holder<Potion> potion = BuiltInRegistries.POTION.getHolder(id).orElse(null);
            if (potion == null) {
                continue;
            }
            List<Ingredient> steps = new ArrayList<>();
            int heat = HeatTiers.tier(id);
            boolean easy = Config.SPEC.isLoaded() && Config.EASY.get();
            if (!easy) {
                // The fire comes first: as many blaze powder as the potion's heat.
                steps.add(Ingredient.of(new ItemStack(Items.BLAZE_POWDER, heat)));
            }
            for (Item item : graph.route(id)) {
                steps.add(Ingredient.of(item));
            }
            String kind = id.getPath().startsWith("long_") ? "long" : id.getPath().startsWith("strong_") ? "strong" : "basic";
            list.add(new BookPage(id, PotionContents.createItemStack(Items.POTION, potion), steps, List.of(),
                    null, kind, null)); // No note: the hints at the top of the screen say what to do.
        }
        list.sort(java.util.Comparator.<BookPage, String>comparing(page -> page.result().getHoverName().getString())
                .thenComparing(page -> page.kind().equals("basic") ? 0 : page.kind().equals("long") ? 1 : 2));
        return list;
    }

    /**
     * Clicking a potion follows its recipe, switching from any other one (mid-brew the cauldron asks to be emptied and refilled
     * first). Clicking the one already followed does nothing, and shift-clicking it stops following it.
     */
    @Override
    public void picked(StationView view, BookPage page, boolean shift) {
        String target = view.state().data().getString("Target");
        String key = page.key().toString();
        if (key.equals(target) != shift) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putString("Target", key);
        view.sendAction("pickRecipe", tag);
    }

    @Override
    public Object current(StationView view) {
        String target = view.state().data().getString("Target");
        return target.isEmpty() ? null : ResourceLocation.tryParse(target);
    }

    @Override
    public List<BookTab> tabs(StationView view) {
        return List.of(
                BookTab.all(new ItemStack(Items.POTION), Component.translatable("book.cauldronbrew.tab_all")),
                new BookTab("long", new ItemStack(Items.REDSTONE), Component.translatable("book.cauldronbrew.tab_long")),
                new BookTab("strong", new ItemStack(Items.GLOWSTONE_DUST), Component.translatable("book.cauldronbrew.tab_strong")));
    }

    @Override
    public String memory() {
        return "cauldronbrew:potions";
    }

    /** A tick in the corner of every recipe whose ingredients are all in your inventory. */
    @Override
    public boolean marksReady() {
        return true;
    }
}
