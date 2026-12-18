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
        // While a recipe is followed, its page becomes the page for the step the brew is on. When the step changes, that page is
        // swapped for the next one and the book turns to it (followsCurrent), so the pages turn as the brew goes.
        StepPage.Key step = StepPage.key(view);
        if (step == null) {
            return pages;
        }
        StepPage.remember(view);
        List<BookPage> shown = new ArrayList<>(pages.size());
        for (BookPage page : pages) {
            if (page.key().toString().equals(step.target())) {
                shown.add(new BookPage(step, page.result(), page.ingredients(), List.of(), null, page.kind(), null));
            } else {
                shown.add(page);
            }
        }
        return shown;
    }

    @Override
    public boolean followsCurrent() {
        return true;
    }

    @Override
    public BookPageDrawer drawer(BookPage page) {
        return page.key() instanceof StepPage.Key ? StepPage.DRAWER : BookSource.super.drawer(page);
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
        return list;
    }

    @Override
    public void picked(StationView view, BookPage page, boolean shift) {
        CompoundTag tag = new CompoundTag();
        // A step page stands for its recipe: clicking it stops following the recipe, as clicking the recipe again does.
        tag.putString("Target", page.key() instanceof StepPage.Key step ? step.target() : page.key().toString());
        view.sendAction("pickRecipe", tag);
    }

    @Override
    public Object current(StationView view) {
        StepPage.Key step = StepPage.key(view);
        if (step != null) {
            return step;
        }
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

    /** Two pages open at once: for a step, the potion and its ingredients on the left and the instructions on the right. */
    @Override
    public boolean spreads() {
        return true;
    }

    @Override
    public BookPageDrawer leftDrawer(BookPage page) {
        // The step page's left side is drawn the way its recipe page always was.
        return page.key() instanceof StepPage.Key ? BookSource.super.drawer(page) : BookSource.super.leftDrawer(page);
    }
}
