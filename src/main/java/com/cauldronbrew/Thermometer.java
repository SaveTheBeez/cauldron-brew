package com.cauldronbrew;

import com.pockyl.diegesis.api.client.ScreenOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Client only: the thermometer on the right of the screen during a heat check, drawn from the mod's art: the mercury rises out of the
 * bulb with the heat. The zone to hold is marked on the scale. It sits beside the scene, so clicks around it still reach the cauldron.
 */
public final class Thermometer implements ScreenOverlay {
    /** The heat zones for heat 1 (warm), 2 (hot) and 3 (very hot), as fractions of the tube. */
    public static final float[][] BANDS = {{0.4075F, 0.4925F}, {0.6225F, 0.7075F}, {0.8425F, 0.9275F}};
    private static final int[] BAND_COLORS = {0xFFFFD23F, 0xFFFF8C1A, 0xFFE8281E};

    /** The art (textures/gui/thermometer*.png), 24 by 66 pixels, drawn at twice size. */
    private static final ResourceLocation BASE = ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, "textures/gui/thermometer.png");
    private static final ResourceLocation FILL = ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, "textures/gui/thermometer_fill.png");
    private static final int TEX_W = 24;
    private static final int TEX_H = 66;
    private static final int SCALE = 2;
    /** The tube in the art: its top row, how many rows it has, and the bulb's rows below it. */
    private static final int TUBE_TOP = 13;
    private static final int TUBE_ROWS = 36;
    private static final int BULB_TOP = 49;
    private static final int BULB_ROWS = 8;
    /** The scale's columns either side of the tube, where the zone to hold is marked. */
    private static final int SCALE_LEFT = 3;
    private static final int SCALE_RIGHT = 21;
    private static final int TUBE_LEFT = 9;
    private static final int TUBE_RIGHT = 13;

    private static final int PANEL_W = TEX_W * SCALE;
    private static final int PANEL_H = TEX_H * SCALE + 22;

    /** What BrewBehavior tells it each frame. */
    public float temperature;
    public int tier = 1;
    public float hold;
    public float alpha;
    public boolean done;
    public boolean holdingKey;
    /** Seconds, for the pulse. */
    public float time;

    private int left;
    private int top;

    public static float[] band(int tier) {
        return BANDS[Mth.clamp(tier, 1, 3) - 1];
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (alpha <= 0.01F) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        left = graphics.guiWidth() - PANEL_W - 14;
        top = (graphics.guiHeight() - PANEL_H) / 2;
        int artTop = top + 12;

        RenderSystem.enableBlend();
        graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
        graphics.blit(BASE, left, artTop, PANEL_W, TEX_H * SCALE, 0, 0, TEX_W, TEX_H, TEX_W, TEX_H);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);

        // The zone to hold: a tint across the scale, with bars either side. It pulses until the needle is in it.
        float[] zone = band(tier);
        int zoneTop = rowY(zone[1], artTop);
        int zoneBottom = rowY(zone[0], artTop);
        int zoneColor = BAND_COLORS[Mth.clamp(tier, 1, 3) - 1];
        boolean inZone = temperature >= zone[0] && temperature <= zone[1];
        float pulse = inZone || done ? 1.0F : 0.55F + 0.45F * Mth.sin(time * 6.0F);
        graphics.fill(left + SCALE_LEFT * SCALE, zoneTop, left + SCALE_RIGHT * SCALE, zoneBottom,
                fadeBy(zoneColor & 0x00FFFFFF | 0x60000000, pulse));
        graphics.fill(left + (SCALE_LEFT - 2) * SCALE, zoneTop, left + SCALE_LEFT * SCALE, zoneBottom, fadeBy(zoneColor, pulse));
        graphics.fill(left + SCALE_RIGHT * SCALE, zoneTop, left + (SCALE_RIGHT + 2) * SCALE, zoneBottom, fadeBy(zoneColor, pulse));

        // The mercury fills from the bottom of the bulb up the tube. It is cut off at the exact height, to the screen's own pixel,
        // so it rises and falls smoothly rather than a whole art pixel at a time.
        float bottom = artTop + (BULB_TOP + BULB_ROWS) * SCALE;
        float surface = rowYExact(temperature, artTop);
        if (bottom - surface > 0.01F) {
            Window window = Minecraft.getInstance().getWindow();
            double gui = window.getGuiScale();
            int clipX = (int) Math.floor(left * gui);
            int clipTop = (int) Math.round(surface * gui);
            int clipBottom = (int) Math.round(bottom * gui);
            graphics.flush();
            // Scissor boxes are in window pixels, counted from the bottom of the window.
            RenderSystem.enableScissor(clipX, window.getHeight() - clipBottom, (int) Math.ceil(PANEL_W * gui), clipBottom - clipTop);
            RenderSystem.enableBlend();
            graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
            graphics.blit(FILL, left, artTop, PANEL_W, TEX_H * SCALE, 0, 0, TEX_W, TEX_H, TEX_W, TEX_H);
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            graphics.flush();
            RenderSystem.disableScissor();
        }

        // The bar under it: fills in the zone's colour while the heat is right and runs back when it's wrong. Past empty it fills
        // dark instead, and a full dark bar ruins the brew.
        int barY = artTop + TEX_H * SCALE + 3;
        int barW = PANEL_W - 8;
        boolean spoiling = hold < 0.0F && !done;
        graphics.fill(left + 3, barY - 1, left + PANEL_W - 3, barY + 5, fade(spoiling ? 0xFF8A8A8A : 0xFF3A2A1A));
        graphics.fill(left + 4, barY, left + PANEL_W - 4, barY + 4, fade(spoiling ? 0xFFB8B8B8 : 0xFFE8DCC0));
        int filled = Math.round(barW * Mth.clamp(Math.abs(hold), 0.0F, 1.0F));
        graphics.fill(left + 4, barY, left + 4 + filled, barY + 4,
                fade(done ? 0xFF55FF55 : spoiling ? 0xFF1A1A1A : zoneColor));

        // What to do, above it.
        Component title;
        int titleColor = 0xFFFFFFFF;
        if (done) {
            title = Component.translatable("thermometer.cauldronbrew.done");
            titleColor = 0xFF7CFF7C;
        } else if (spoiling || hold < 0.0F) {
            title = Component.translatable(temperature > zone[1] ? "thermometer.cauldronbrew.too_hot" : "thermometer.cauldronbrew.too_cold");
            titleColor = 0xFFFF6A5A;
        } else {
            title = Component.translatable(holdingKey ? "thermometer.cauldronbrew.heating" : "thermometer.cauldronbrew.hold");
        }
        graphics.drawCenteredString(font, title, left + PANEL_W / 2, top, fade(titleColor));
    }

    /** The screen row for a heat: 0 at the bottom of the bulb (empty), 1 at the top of the tube (full). */
    private static int rowY(float value, int artTop) {
        return Math.round(rowYExact(value, artTop));
    }

    private static float rowYExact(float value, int artTop) {
        int span = TUBE_ROWS + BULB_ROWS;
        return artTop + (TUBE_TOP + span * (1.0F - Mth.clamp(value, 0.0F, 1.0F))) * SCALE;
    }

    private int fade(int argb) {
        return fadeBy(argb, 1.0F);
    }

    private int fadeBy(int argb, float by) {
        int a = Math.round((argb >>> 24) * Mth.clamp(alpha * by, 0.0F, 1.0F));
        return a << 24 | argb & 0x00FFFFFF;
    }

    @Override
    public boolean beside() {
        return true; // Not a dialog: the scene keeps its mouse and keys.
    }

    @Override
    public boolean contains(double x, double y) {
        return alpha > 0.01F && x >= left && x < left + PANEL_W && y >= top && y < top + PANEL_H;
    }
}
