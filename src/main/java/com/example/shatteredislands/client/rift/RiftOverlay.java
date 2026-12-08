package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.rift.RiftMessagePayload;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Draws the current rift message a little below the crosshair, in the "Rift" font. Positions
 * are in GUI-scaled units, so it follows the GUI scale setting like the
 * rest of the HUD. Fades in and out.
 */
public final class RiftOverlay {
    public static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift_message");

    private static final ResourceLocation FONT = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift");

    /** Gap between the screen centre (the crosshair) and the first line, in GUI units. */
    private static final int BELOW_CROSSHAIR = 14;
    private static final float SCALE = 2.0f;
    private static final int FADE_IN = 10;
    private static final int FADE_OUT = 25;
    private static final int MAX_WIDTH = 220;

    private static Component message;
    private static int stage;
    private static int duration;
    private static long shownAt;

    private RiftOverlay() {}

    public static void show(RiftMessagePayload payload) {
        int clampedStage = Mth.clamp(payload.stage(), 1, 3);
        message = payload.message().copy().withStyle(style -> style.withFont(FONT).withItalic(false));
        stage = clampedStage;
        duration = payload.ticks();
        Minecraft minecraft = Minecraft.getInstance();
        shownAt = minecraft.level == null ? 0 : minecraft.level.getGameTime();
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (message == null || minecraft.level == null || minecraft.options.hideGui) {
            return;
        }
        float age = minecraft.level.getGameTime() - shownAt + deltaTracker.getGameTimeDeltaPartialTick(false);
        if (age >= duration || age < 0) {
            message = null;
            return;
        }
        float alpha = Math.min(1, Math.min(age / FADE_IN, (duration - age) / FADE_OUT));
        int alphaByte = (int) (alpha * 255);
        if (alphaByte < 8) {
            return;  // the text renderer treats near-zero alpha as fully opaque
        }

        Font font = minecraft.font;
        int maxWidth = (int) Math.min(MAX_WIDTH, (graphics.guiWidth() - 20) / SCALE);
        List<FormattedCharSequence> lines = font.split(message, maxWidth);
        float centerX = graphics.guiWidth() / 2f;
        float top = graphics.guiHeight() / 2f + BELOW_CROSSHAIR;

        // At the last stage the text trembles slightly.
        float shakeX = 0;
        float shakeY = 0;
        if (stage >= 3) {
            shakeX = (float) Math.sin(age * 2.3) * 0.6f;
            shakeY = (float) Math.cos(age * 3.1) * 0.4f;
        }

        // White at the top of the letters, a little violet at their foot.
        GradientText.drawCentred(graphics, font, lines, centerX + shakeX, top + shakeY, SCALE, font.lineHeight + 1,
                alphaByte, true, GradientText.TOP, GradientText.BOTTOM);
    }

    /** Drops the message when leaving a world. */
    public static void clear() {
        message = null;
    }
}
