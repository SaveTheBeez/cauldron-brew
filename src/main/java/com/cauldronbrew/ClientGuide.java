package com.cauldronbrew;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** Client only: the Brewer's Guide page, drawn on the vanilla book, with the brewing cauldron's crafting recipe. */
public final class ClientGuide extends Screen {
    private static final ResourceLocation BOOK = ResourceLocation.withDefaultNamespace("textures/gui/book.png");
    private static final int PAGE_LEFT = 38;
    private static final int PAGE_WIDTH = 108;
    /** The paper of the book's page, from the top of the screen. */
    private static final int PAGE_TOP = 16;
    private static final int PAGE_HEIGHT = 150;
    private static final int SLOT = 18;

    private ItemStack[] grid;
    private ItemStack result;

    private ClientGuide() {
        super(Component.translatable("item.cauldronbrew.brewers_guide"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new ClientGuide());
    }

    @Override
    protected void init() {
        ItemStack gold = new ItemStack(Items.GOLD_INGOT);
        ItemStack amethyst = new ItemStack(Items.AMETHYST_BLOCK);
        ItemStack iron = new ItemStack(Items.IRON_BLOCK);
        // G _ G / A _ A / I I I, the same as data/cauldronbrew/recipe/brewing_cauldron.json.
        grid = new ItemStack[] {gold, ItemStack.EMPTY, gold, amethyst, ItemStack.EMPTY, amethyst, iron, iron, iron};
        result = new ItemStack(ModItems.BREWING_CAULDRON.get());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(width / 2 - 100, 196, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 192) / 2;
        Component title = Component.translatable("book.cauldronbrew.guide.title");
        List<FormattedCharSequence> text = font.split(Component.translatable("book.cauldronbrew.guide.text"), PAGE_WIDTH);
        List<FormattedCharSequence> moon = font.split(Component.translatable("book.cauldronbrew.guide.moon")
                .withStyle(style -> style.withItalic(true)), PAGE_WIDTH);

        // Lay the page out from the top: title, text, recipe, the moon note. If it is taller than the paper, it is drawn
        // smaller so it always fits (a bigger GUI scale or a language with longer words can need that).
        int textTop = 13;
        int gridTop = textTop + text.size() * 9 + 4;
        int moonTop = gridTop + 3 * SLOT + 5;
        int height = moonTop + moon.size() * 9;
        float scale = Math.min(1.0F, (float) PAGE_HEIGHT / height);
        int originX = left + PAGE_LEFT;
        int originY = PAGE_TOP;
        // The mouse in the page's own coordinates, for the tooltips.
        int mx = Math.round((mouseX - originX) / scale);
        int my = Math.round((mouseY - originY) / scale);

        graphics.pose().pushPose();
        graphics.pose().translate(originX, originY, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);

        graphics.drawString(font, title, (PAGE_WIDTH - font.width(title)) / 2, 0, 0xFF5B2D6E, false);
        int y = textTop;
        for (FormattedCharSequence line : text) {
            graphics.drawString(font, line, 0, y, 0xFF000000, false);
            y += 9;
        }

        // The recipe: a 3 by 3 grid, an arrow, and the cauldron.
        int gridX = 6;
        ItemStack hovered = ItemStack.EMPTY;
        for (int i = 0; i < 9; i++) {
            int sx = gridX + i % 3 * SLOT;
            int sy = gridTop + i / 3 * SLOT;
            slot(graphics, sx, sy);
            if (!grid[i].isEmpty()) {
                graphics.renderItem(grid[i], sx + 1, sy + 1);
                if (inside(mx, my, sx, sy)) {
                    hovered = grid[i];
                }
            }
        }
        int arrowX = gridX + 3 * SLOT + 6;
        int arrowY = gridTop + SLOT + 8;
        graphics.fill(arrowX, arrowY, arrowX + 10, arrowY + 3, 0xFF6B5A44);
        for (int i = 0; i < 5; i++) {
            graphics.fill(arrowX + 10 + i, arrowY - 3 + i, arrowX + 11 + i, arrowY + 6 - i, 0xFF6B5A44);
        }
        int resultX = arrowX + 20;
        int resultY = gridTop + SLOT - 4;
        graphics.fill(resultX - 2, resultY - 2, resultX + 24, resultY + 24, 0xFF6B5A44);
        graphics.fill(resultX, resultY, resultX + 22, resultY + 22, 0xFF8B8B8B);
        graphics.fill(resultX + 1, resultY + 1, resultX + 22, resultY + 22, 0xFFC6C6C6);
        graphics.renderItem(result, resultX + 3, resultY + 3);
        if (mx >= resultX && mx < resultX + 22 && my >= resultY && my < resultY + 22) {
            hovered = result;
        }

        // Below the recipe, a rumour about the moon.
        y = moonTop;
        for (FormattedCharSequence line : moon) {
            graphics.drawString(font, line, 0, y, 0xFF5B2D6E, false);
            y += 9;
        }
        graphics.pose().popPose();

        if (!hovered.isEmpty()) {
            graphics.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        graphics.blit(BOOK, (width - 192) / 2, 2, 0, 0, 192, 192);
    }

    private static void slot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + SLOT, y + SLOT, 0xFF8B8B8B);
        graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0xFF373737);
        graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xFF8B8B8B);
    }

    private static boolean inside(int mouseX, int mouseY, int x, int y) {
        return mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
