package com.cauldronbrew;

import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.book.BookPage;
import com.pockyl.diegesis.api.client.book.BookPageDrawer;
import com.pockyl.diegesis.api.client.book.PageCanvas;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.List;

/**
 * Client only: the pages the mod draws itself in the two-page book.
 * RECIPE is the right page while browsing: the potion picked out in the grid, its heat and ingredients.
 * While a recipe is followed, each step has a page of its own (its Key), so the book turns as the brew moves on:
 * LEFT shows the potion and its ingredients (done, now, still to come) with an arrow back to the grid, RIGHT the instructions.
 */
public final class StepPage {
    /** One page per step of a recipe; a heat check between steps gets a page of its own. */
    public record Key(String target, int index, boolean check) {
    }

    public static final BookPageDrawer LEFT = StepPage::drawLeft;
    public static final BookPageDrawer RIGHT = StepPage::drawRight;
    public static final BookPageDrawer RECIPE = StepPage::drawRecipe;

    private static final int DONE = 0xFF3E8E3E;
    private static final int NOW = 0xFFB45CFF;

    /** The latest station data and recipe, kept by RecipeBook for drawing (a drawer isn't given the view). */
    private static CompoundTag data = new CompoundTag();
    private static List<Item> route = List.of();
    private static String routeFor = "";
    /** A page to go back to from a step: the arrow turns to it, which shows the grid of potions again. */
    static Object backKey;

    private StepPage() {
    }

    /** The page for where the brew is now, or null when no recipe is being followed. */
    public static Key key(StationView view) {
        CompoundTag shown = view.state().data();
        String target = shown.getString("Target");
        int index = shown.getInt("StepIndex");
        if (target.isEmpty() || !shown.contains("StepIndex") || index < 0) {
            return null;
        }
        boolean check = shown.getString("Step").equals("heat") && index > 0 && index < shown.getInt("StepCount");
        return new Key(target, index, check);
    }

    static void remember(StationView view) {
        data = view.state().data().copy();
        String target = data.getString("Target");
        if (!target.equals(routeFor)) {
            ResourceLocation goal = ResourceLocation.tryParse(target);
            route = goal == null ? List.of() : PotionGraph.get(view.level().potionBrewing()).route(goal);
            routeFor = target;
        }
    }

    // ---- Browsing: the right page for the potion picked out in the grid. ----

    private static void drawRecipe(PageCanvas canvas, BookPage page) {
        float left = canvas.left();
        float width = canvas.width();
        float y = 2.0F;
        y = next(y, canvas.centred(page.result().getHoverName(), y, 1.0F), 11.0F);
        float size = 32.0F;
        y += 3.0F;
        canvas.item(page.result(), left + (width - size) / 2.0F, y, size);
        canvas.tooltip(left + (width - size) / 2.0F, y, size, size, page.result());
        y += size + 6.0F;
        y = ingredientList(canvas, page.ingredients(), y, -1, 4.0F + 9.0F * 0.65F * 2.0F);
        y += 6.0F;
        canvas.wrapped(Component.translatable("book.cauldronbrew.recipe.follow"), left + 2.0F, y, width - 4.0F, 0.65F, 2);
    }

    // ---- Following: the step's two pages. ----

    private static void drawLeft(PageCanvas canvas, BookPage page) {
        if (!(page.key() instanceof Key key)) {
            return;
        }
        float left = canvas.left();
        float width = canvas.width();

        // The arrow back to the grid of potions, in the top corner.
        Component back = Component.translatable("book.cauldronbrew.step.back");
        float backWidth = canvas.measure(back, 0.65F);
        canvas.text(back, left + 1.0F, 1.0F, 0.65F);
        if (backKey != null) {
            canvas.link(left, 0.0F, backWidth + 4.0F, 8.0F, backKey);
        }

        float y = 10.0F;
        y = next(y, canvas.centred(page.result().getHoverName(), y, 0.9F), 10.0F);
        float size = 28.0F;
        y += 2.0F;
        canvas.item(page.result(), left + (width - size) / 2.0F, y, size);
        y += size + 5.0F;
        ingredientList(canvas, page.ingredients(), y, key.check() ? -1 : key.index(), 0.0F);
    }

    private static void drawRight(PageCanvas canvas, BookPage page) {
        if (!(page.key() instanceof Key key)) {
            return;
        }
        float left = canvas.left();
        float width = canvas.width();
        int heating = data.getBoolean("Easy") ? 0 : 1;
        int count = Math.max(1, data.getInt("StepCount"));
        boolean done = key.index() >= count;

        float y = 2.0F;
        Component heading = done ? Component.translatable("book.cauldronbrew.step.done")
                : key.check() ? Component.translatable("book.cauldronbrew.step.check")
                : Component.translatable("book.cauldronbrew.step.of", key.index() + 1, count);
        y = next(y, canvas.centred(heading, y, 1.0F), 11.0F);

        // The thing to put in now, with what it is under it.
        ItemStack big;
        Component what;
        int needed = Math.max(1, data.getInt("Needed"));
        if (done) {
            big = page.result();
            what = Component.translatable("book.cauldronbrew.step.bottle");
        } else if (key.check() || key.index() < heating) {
            int powder = Math.max(1, data.getInt("FuelNeed"));
            big = new ItemStack(Items.BLAZE_POWDER, key.check() ? 1 : powder);
            what = key.check() ? Component.translatable("book.cauldronbrew.step.hold_space")
                    : Component.translatable("book.cauldronbrew.step.add", powder, big.getHoverName());
        } else {
            Item item = stepItem(key.index() - heating);
            big = item == null ? ItemStack.EMPTY : new ItemStack(item, needed);
            what = item == null ? Component.empty() : Component.translatable("book.cauldronbrew.step.add", needed, big.getHoverName());
        }
        float size = 24.0F;
        y += 3.0F;
        if (!big.isEmpty()) {
            canvas.item(big, left + (width - size) / 2.0F, y, size);
        }
        y += size + 3.0F;
        y = next(y, canvas.wrapped(what, left + 2.0F, y, width - 4.0F, 0.75F, 2), 9.0F);

        // The live instructions, the same as at the top of the screen and counting down as you stir. The whole rest of the page
        // is theirs, so they fit without being cut short.
        if (!done && BrewBehavior.liveHint != null) {
            y += 4.0F;
            float scale = 0.7F;
            int lines = Math.max(1, (int) Math.floor((canvas.height() - 4.0F - y) / (9.0F * scale)));
            canvas.wrapped(BrewBehavior.liveHint, left + 2.0F, y, width - 4.0F, scale, lines);
        }
    }

    /**
     * The recipe's ingredients one under another, each with its name. With a step given: done ones in green and ticked, the one
     * now outlined in purple, the rest greyed out. Leaves reserve free at the bottom. Returns the y below the list.
     */
    private static float ingredientList(PageCanvas canvas, List<Ingredient> ingredients, float y, int step, float reserve) {
        float left = canvas.left();
        float width = canvas.width();
        float icon = 12.0F;
        float row = 14.0F;
        float room = canvas.height() - y - 4.0F - reserve;
        // Shrink the rows if a long recipe wouldn't fit.
        float scale = !ingredients.isEmpty() && ingredients.size() * row > room ? Math.max(0.4F, room / (ingredients.size() * row)) : 1.0F;
        List<ItemStack> stacks = new ArrayList<>();
        for (Ingredient ingredient : ingredients) {
            ItemStack[] items = ingredient.getItems();
            stacks.add(items.length > 0 ? items[0] : ItemStack.EMPTY);
        }
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            float x = left + 4.0F;
            float at = y + i * row * scale;
            if (step >= 0 && i == step) {
                canvas.rect(left + 1.0F, at - 1.0F, width - 2.0F, icon * scale + 2.0F, 0x30B45CFF, 0);
                canvas.outline(left + 1.0F, at - 1.0F, width - 2.0F, icon * scale + 2.0F, NOW, 0);
            }
            if (step >= 0 && i > step) {
                canvas.silhouette(stack, x, at, icon * scale, 0x60000000);
            } else {
                canvas.item(stack, x, at, icon * scale);
            }
            canvas.tooltip(x, at, icon * scale, icon * scale, stack);
            Component name = stack.getCount() > 1
                    ? Component.translatable("book.cauldronbrew.recipe.count", stack.getHoverName(), stack.getCount())
                    : stack.getHoverName();
            if (step >= 0 && i < step) {
                name = Component.translatable("book.cauldronbrew.recipe.done", name).withColor(DONE);
            }
            canvas.text(name, x + icon * scale + 3.0F, at + (icon * scale - 9.0F * 0.65F * scale) / 2.0F, 0.65F * scale);
        }
        return y + stacks.size() * row * scale;
    }

    /** The ingredient of the recipe's nth ingredient step. */
    private static Item stepItem(int n) {
        return n >= 0 && n < route.size() ? route.get(n) : null;
    }

    /** The y below something just drawn: what the canvas returned if it is below y, otherwise y plus a line. */
    private static float next(float y, float returned, float line) {
        return returned > y ? returned : y + line;
    }
}
