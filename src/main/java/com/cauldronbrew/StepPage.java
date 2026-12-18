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

import java.util.List;

/**
 * Client only: the right page of the book, beside Diegesis's own list of potions. It shows the potion picked out in the list: its
 * name and every ingredient in order and, while its recipe is followed, which are done, which is now, and the instructions for the
 * step, which change as the brew goes on. The instructions get all the room left on the page, so they aren't cut short.
 */
public final class StepPage {
    /** Where the brew is on the followed recipe: step index (blaze powder is step 0 unless in easy mode), or a heat check. */
    record Step(int index, boolean check) {
    }

    public static final BookPageDrawer PAGE = StepPage::draw;

    private static final int NOW = 0xFFB45CFF;
    private static final int NOW_FILL = 0x30B45CFF;
    private static final int DONE = 0xFF3E8E3E;
    private static final int LINE = 0x40000000;

    /** The latest station data and recipe, kept by RecipeBook for drawing (a drawer isn't given the view). */
    private static CompoundTag data = new CompoundTag();
    private static List<Item> route = List.of();
    private static String routeFor = "";

    private StepPage() {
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

    private static String target() {
        return data.getString("Target");
    }

    /** The step the brew is on, if this page is the followed recipe; otherwise null. */
    private static Step stepFor(BookPage page) {
        if (target().isEmpty() || !page.key().toString().equals(target()) || !data.contains("StepIndex")) {
            return null;
        }
        int index = data.getInt("StepIndex");
        if (index < 0) {
            return null;
        }
        boolean check = data.getString("Step").equals("heat") && index > 0 && index < data.getInt("StepCount");
        return new Step(index, check);
    }

    private static void draw(PageCanvas canvas, BookPage page) {
        float left = canvas.left();
        float width = canvas.width();
        Step step = stepFor(page);

        // The potion: icon and name.
        float y = 1.0F;
        float icon = 14.0F;
        canvas.item(page.result(), left + 1.0F, y, icon);
        canvas.tooltip(left + 1.0F, y, icon, icon, page.result());
        Component name = listName(page);
        float scale = 0.8F;
        float room = width - icon - 4.0F - 12.0F; // Clear of the bookmark ribbon in the top corner.
        float measured = canvas.measure(name, scale);
        if (measured > room) {
            scale *= room / measured;
        }
        canvas.text(name, left + icon + 3.0F, y + (icon - 9.0F * scale) / 2.0F, scale);
        y += icon + 3.0F;

        // Every ingredient in order, small. While followed: done ones green and ticked, the one now outlined in purple.
        List<Ingredient> ingredients = page.ingredients();
        float row = 8.0F;
        float rowScale = ingredients.size() > 8 ? 8.0F / ingredients.size() : 1.0F;
        int now = step == null || step.check() ? -1 : step.index();
        int doneBelow = step == null ? 0 : step.index();
        for (int i = 0; i < ingredients.size(); i++) {
            ItemStack[] items = ingredients.get(i).getItems();
            ItemStack stack = items.length > 0 ? items[0] : ItemStack.EMPTY;
            float at = y + i * row * rowScale;
            float size = 7.0F * rowScale;
            if (i == now) {
                canvas.rect(left + 1.0F, at - 0.5F, width - 2.0F, size + 1.0F, NOW_FILL, 0);
                canvas.outline(left + 1.0F, at - 0.5F, width - 2.0F, size + 1.0F, NOW, 0);
            }
            canvas.item(stack, left + 3.0F, at, size);
            canvas.tooltip(left + 3.0F, at, size, size, stack);
            Component line = stack.getCount() > 1
                    ? Component.translatable("book.cauldronbrew.recipe.count", stack.getHoverName(), stack.getCount())
                    : stack.getHoverName();
            if (i < doneBelow) {
                line = Component.translatable("book.cauldronbrew.recipe.done", line).withColor(DONE);
            }
            float textScale = 0.5F * rowScale;
            canvas.text(line, left + 3.0F + size + 2.0F, at + (size - 9.0F * textScale) / 2.0F, textScale);
        }
        y += ingredients.size() * row * rowScale + 2.0F;

        canvas.rect(left + 2.0F, y, width - 4.0F, 0.5F, LINE, 0);
        y += 3.0F;

        // The instructions.
        float bottom = canvas.height() - 1.0F;
        boolean followed = page.key().toString().equals(target());
        String phase = data.getString("Step");
        if (followed && phase.equals("murky")) {
            wrap(canvas, Component.translatable("book.cauldronbrew.list.ruined").getString(), "✖ ", left + 2.0F, y, width - 4.0F,
                    0.55F, 0xFFAA3030, bottom);
            return;
        }
        if (step == null) {
            Component hint = Component.translatable(target().isEmpty() ? "book.cauldronbrew.step.not_followed"
                    : followed ? "book.cauldronbrew.step.starting" : "book.cauldronbrew.step.other_followed");
            wrap(canvas, hint.getString(), "", left + 2.0F, y, width - 4.0F, 0.55F, 0xFF404040, bottom);
            return;
        }
        int count = Math.max(1, data.getInt("StepCount"));
        boolean done = step.index() >= count;
        Component heading = done ? Component.translatable("book.cauldronbrew.step.done")
                : step.check() ? Component.translatable("book.cauldronbrew.step.check")
                : Component.translatable("book.cauldronbrew.step.of", step.index() + 1, count);
        canvas.centred(heading, y, 0.7F);
        y += 9.0F * 0.7F + 2.0F;

        // The step as a short checklist: done in green, now in purple, still to come in grey.
        for (Line line : lines(step, done)) {
            if (y > bottom - 5.0F) {
                break;
            }
            String mark = line.state() == DONE_LINE ? "✔ " : line.state() == NOW_LINE ? "▶ " : "• ";
            int color = line.state() == DONE_LINE ? DONE : line.state() == NOW_LINE ? NOW : 0xFF707070;
            y = wrap(canvas, line.text().getString(), mark, left + 2.0F, y, width - 4.0F, 0.55F, color, bottom) + 1.5F;
        }
    }

    /**
     * Draws text broken into lines that fit the width, one under another, with the mark before the first line and the rest
     * indented to match. Stops at the bottom of the page. Returns the y below the last line.
     */
    private static float wrap(PageCanvas canvas, String text, String mark, float x, float y, float width, float scale, int color,
            float bottom) {
        float lineHeight = 9.0F * scale + 1.0F;
        float indent = mark.isEmpty() ? 0.0F : canvas.measure(Component.literal(mark), scale);
        if (!mark.isEmpty()) {
            canvas.text(Component.literal(mark).withColor(color), x, y, scale);
        }
        float room = width - indent;
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String tried = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && canvas.measure(Component.literal(tried), scale) > room) {
                if (y + lineHeight > bottom) {
                    return y;
                }
                canvas.text(Component.literal(line.toString()).withColor(color), x + indent, y, scale);
                y += lineHeight;
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(tried);
            }
        }
        if (!line.isEmpty() && y + lineHeight <= bottom + 1.0F) {
            canvas.text(Component.literal(line.toString()).withColor(color), x + indent, y, scale);
            y += lineHeight;
        }
        return y;
    }

    private static final int DONE_LINE = 0;
    private static final int NOW_LINE = 1;
    private static final int LATER_LINE = 2;

    private record Line(Component text, int state) {
    }

    /** What the step asks for, in order, with where the brew is. Clicking and dropping are left out: they go without saying. */
    private static List<Line> lines(Step step, boolean done) {
        String phase = data.getString("Step");
        List<Line> lines = new java.util.ArrayList<>();
        if (phase.equals("cold")) {
            lines.add(new Line(Component.translatable("book.cauldronbrew.list.light"), NOW_LINE));
        }
        if (phase.equals("murky")) {
            lines.add(new Line(Component.translatable("book.cauldronbrew.list.ruined"), NOW_LINE));
            return lines;
        }
        if (done) {
            lines.add(new Line(Component.translatable("book.cauldronbrew.list.bottle"), NOW_LINE));
            return lines;
        }
        int heating = data.getBoolean("Easy") ? 0 : 1;
        if (step.check()) {
            int tier = Math.max(1, data.getInt("HeatTier"));
            lines.add(new Line(Component.translatable("book.cauldronbrew.list.heat"), NOW_LINE));
            lines.add(new Line(Component.translatable("book.cauldronbrew.list.zone_" + Math.min(3, tier)), NOW_LINE));
            return lines;
        }
        if (step.index() < heating) {
            int need = Math.max(1, data.getInt("FuelNeed"));
            int have = Math.min(need, data.getInt("Fuel"));
            lines.add(new Line(Component.translatable("book.cauldronbrew.list.add_count",
                    new ItemStack(Items.BLAZE_POWDER).getHoverName(), need, have), have >= need ? DONE_LINE : NOW_LINE));
            return lines;
        }
        Item item = stepItem(step.index() - heating);
        int needed = Math.max(1, data.getInt("Needed"));
        boolean adding = !phase.equals("stir") && !phase.equals("settle");
        int added = phase.equals("adding") ? Math.max(0, needed - data.getInt("Pending")) : adding ? 0 : needed;
        Component name = item == null ? Component.empty() : new ItemStack(item).getHoverName();
        lines.add(new Line(Component.translatable("book.cauldronbrew.list.add_count", name, needed, added), adding ? NOW_LINE : DONE_LINE));
        // The stir direction and times, and whether there is a settle at all, are rolled when the first of the step's ingredient
        // goes in. Until then the data still holds the last step's, so only "Stir" is shown, with no details and no settle line.
        boolean rolled = phase.equals("adding") || phase.equals("stir") || phase.equals("settle");
        Component stir;
        if (!rolled) {
            stir = Component.translatable("book.cauldronbrew.list.stir_unknown");
        } else {
            Component way = Component.translatable(data.getInt("Dir") >= 0 ? "hint.cauldronbrew.clockwise" : "hint.cauldronbrew.counter_clockwise");
            stir = phase.equals("stir")
                    ? Component.translatable(BrewBehavior.stirringBack ? "book.cauldronbrew.list.stir_back" : "book.cauldronbrew.list.stir_now",
                            way, BrewBehavior.stirLeft)
                    : Component.translatable("book.cauldronbrew.list.stir", way, Math.max(1, data.getInt("StirSecs")));
        }
        lines.add(new Line(stir, phase.equals("stir") ? NOW_LINE : phase.equals("settle") ? DONE_LINE : LATER_LINE));
        int settleSecs = data.getInt("SettleSecs");
        if (rolled && settleSecs > 0) {
            lines.add(new Line(phase.equals("settle")
                    ? Component.translatable("book.cauldronbrew.list.settle_now", BrewBehavior.settleLeft)
                    : Component.translatable("book.cauldronbrew.list.settle", settleSecs), phase.equals("settle") ? NOW_LINE : LATER_LINE));
        }
        return lines;
    }

    /** The potion's name with which kind it is, since long and strong potions share their name with the plain one. */
    static Component listName(BookPage page) {
        Component name = page.result().getHoverName();
        return switch (page.kind()) {
            case "long" -> Component.translatable("book.cauldronbrew.list.long", name);
            case "strong" -> Component.translatable("book.cauldronbrew.list.strong", name);
            default -> name;
        };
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
