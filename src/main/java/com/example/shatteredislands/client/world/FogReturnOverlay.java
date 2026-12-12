package com.example.shatteredislands.client.world;

import com.example.shatteredislands.world.FogFloor;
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
 * Falling deep into the fog under the Shattered Islands, the screen goes dark, black at the bottom
 * ({@link #DARK_FROM} blocks above it). When the fog floor catches the player (see FogFloor) it
 * stays black for {@link #HOLD} ticks while a message says what happened, then fades back in.
 */
public final class FogReturnOverlay {
    public static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "fog_return");
    private static final ResourceLocation FONT = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift");
    private static final Component MESSAGE = Component.translatable("shatteredislands.fog.returned");

    /** The screen starts darkening this many blocks above the bottom of the fog. */
    private static final float DARK_FROM = 14;
    /** After being caught: fully black this long, then fading back in over FADE_OUT (ticks). */
    private static final int HOLD = 80, FADE_OUT = 40;
    /** The message fades in and out within the black time (ticks). */
    private static final int TEXT_DELAY = 10, TEXT_FADE = 15;
    private static final float SCALE = 1.5f;
    private static final int MAX_WIDTH = 240;

    private static long caughtAt = Long.MIN_VALUE;

    private FogReturnOverlay() {}

    public static void caught() {
        Minecraft minecraft = Minecraft.getInstance();
        caughtAt = minecraft.level == null ? 0 : minecraft.level.getGameTime();
    }

    public static void clear() {
        caughtAt = Long.MIN_VALUE;
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        float black = 0;
        // Going down to the bottom of the fog.
        if (minecraft.level.dimension().equals(ShatteredIslands.DIMENSION) && !minecraft.player.isSpectator()
                && !com.example.shatteredislands.client.depths.DepthsView.descending()) {
            float above = (float) minecraft.gameRenderer.getMainCamera().getPosition().y - FogFloor.BOTTOM;
            black = Mth.clamp(1 - above / DARK_FROM, 0, 1);
        }
        // Just caught.
        float age = -1;
        if (caughtAt != Long.MIN_VALUE) {
            age = minecraft.level.getGameTime() - caughtAt + deltaTracker.getGameTimeDeltaPartialTick(false);
            if (age < 0 || age > HOLD + FADE_OUT) {
                caughtAt = Long.MIN_VALUE;
                age = -1;
            } else {
                black = Math.max(black, age < HOLD ? 1 : 1 - (age - HOLD) / FADE_OUT);
            }
        }
        if (black <= 0.002f) {
            return;
        }
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), ((int) (black * 255) << 24));

        if (age >= 0) {
            float textAlpha = Mth.clamp(Math.min((age - TEXT_DELAY) / TEXT_FADE, (HOLD - age) / TEXT_FADE), 0, 1);
            int alphaByte = (int) (textAlpha * 255);
            if (alphaByte < 8) {
                return;  // the text renderer treats near-zero alpha as fully opaque
            }
            Font font = minecraft.font;
            Component message = MESSAGE.copy().withStyle(style -> style.withFont(FONT));
            int maxWidth = (int) Math.min(MAX_WIDTH, (graphics.guiWidth() - 20) / SCALE);
            List<FormattedCharSequence> lines = font.split(message, maxWidth);
            float lineHeight = font.lineHeight + 2;
            com.example.shatteredislands.client.rift.GradientText.drawCentred(graphics, font, lines,
                    graphics.guiWidth() / 2f, graphics.guiHeight() / 2f - lines.size() * lineHeight * SCALE / 2, SCALE,
                    lineHeight, alphaByte, false, com.example.shatteredislands.client.rift.GradientText.TOP,
                    com.example.shatteredislands.client.rift.GradientText.BOTTOM);
        }
    }
}
