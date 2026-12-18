package com.cauldronbrew;

import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.book.BookPageDrawer;
import com.pockyl.diegesis.api.client.book.PageCanvas;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Client only: the book's right-hand page for the step a followed recipe is on (the left one shows the recipe as usual). Each step has its own page (its key), so as the brew moves on,
 * the page is replaced and the book turns to the next one. It shows the potion, "Step 2 of 4", the thing to add, the same
 * instructions as the top of the screen, and the whole recipe along the bottom with the steps done, the step now and the ones to come.
 */
public final class StepPage {
    /** One page per step of a recipe; a heat check between steps gets a page of its own. */
    public record Key(String target, int index, boolean check) {
    }

    public static final BookPageDrawer DRAWER = StepPage::draw;

    /** The latest station data and recipe, kept by RecipeBook for drawing (a drawer isn't given the view). */
    private static CompoundTag data = new CompoundTag();
    private static List<Item> route = List.of();
    private static String routeFor = "";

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

    private static void draw(PageCanvas canvas, com.pockyl.diegesis.api.client.book.BookPage page) {
        if (!(page.key() instanceof Key key)) {
            return;
        }
        float left = canvas.left();
        float width = canvas.width();
        boolean easy = data.getBoolean("Easy");
        int heating = easy ? 0 : 1;
        int count = Math.max(1, data.getInt("StepCount"));
        boolean done = key.index() >= count;

        float y = 2.0F;
        y = next(y, canvas.centred(page.result().getHoverName(), y, 1.0F), 11.0F);
        Component heading = done ? Component.translatable("book.cauldronbrew.step.done")
                : key.check() ? Component.translatable("book.cauldronbrew.step.check")
                : Component.translatable("book.cauldronbrew.step.of", key.index() + 1, count);
        y = next(y, canvas.centred(heading, y, 0.75F), 9.0F);

        // The thing to put in now, big, with what it is under it.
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
        y = next(y, canvas.centred(what, y, 0.75F), 9.0F);

        // The live instructions: the same as at the top of the screen, counting down as you stir. As many lines as fit above the
        // row of steps at the bottom, so they never run into it.
        float icon = 12.0F;
        float rowTop = canvas.height() - icon - 6.0F;
        if (!done && BrewBehavior.liveHint != null) {
            y += 3.0F;
            float lineHeight = 9.0F * 0.65F;
            int lines = (int) Math.floor((rowTop - 3.0F - y) / lineHeight);
            if (lines > 0) {
                y = next(y, canvas.wrapped(BrewBehavior.liveHint, left + 2.0F, y, width - 4.0F, 0.65F, lines), 8.0F);
            }
        }

        // The whole recipe along the bottom: done steps, the step now (outlined) and the steps still to come (as silhouettes).
        List<ItemStack> steps = new ArrayList<>();
        if (heating > 0) {
            steps.add(new ItemStack(Items.BLAZE_POWDER));
        }
        for (Item item : route) {
            steps.add(new ItemStack(item));
        }
        float gap = 3.0F;
        float rowWidth = steps.size() * icon + (steps.size() - 1) * gap;
        float scale = rowWidth > width - 4.0F ? (width - 4.0F) / rowWidth : 1.0F;
        float rowX = left + (width - rowWidth * scale) / 2.0F;
        float rowY = Math.max(y + 4.0F, rowTop + (icon - icon * scale));
        for (int i = 0; i < steps.size(); i++) {
            float x = rowX + i * (icon + gap) * scale;
            if (i < key.index() || done) {
                canvas.item(steps.get(i), x, rowY, icon * scale);
            } else if (i == key.index()) {
                canvas.outline(x - 1.0F, rowY - 1.0F, icon * scale + 2.0F, icon * scale + 2.0F, 0xFFB45CFF, 0);
                canvas.item(steps.get(i), x, rowY, icon * scale);
            } else {
                canvas.silhouette(steps.get(i), x, rowY, icon * scale, 0x60000000);
            }
        }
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
