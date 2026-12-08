package com.example.shatteredislands.client.rift;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Lines of text shaded from top to bottom, each line on its own: from white at the top of the letters
 * to a soft violet at their foot. Text is drawn in one colour, so each line is drawn again in thin
 * horizontal bands, one GUI unit tall, clipped (scissor) to its band and in that band's colour.
 */
public final class GradientText {
    public static final int TOP = 0xFFFFFF, BOTTOM = 0xC49CFF;
    /** The glyphs of the font fill the top this many rows of a line; the gradient runs over them. */
    private static final float GLYPH_ROWS = 8;

    private GradientText() {}

    /**
     * Draws lines centred on centreX, the first with its top at top (GUI units), scaled by scale,
     * each lineStep font rows below the last.
     */
    public static void drawCentred(GuiGraphics graphics, Font font, List<FormattedCharSequence> lines,
                                   float centreX, float top, float scale, float lineStep, int alpha,
                                   boolean shadow, int topColour, int bottomColour) {
        graphics.pose().pushPose();
        graphics.pose().translate(centreX, top, 0);
        graphics.pose().scale(scale, scale, 1);
        int width = graphics.guiWidth();
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            int x = -font.width(line) / 2;
            int y = (int) (i * lineStep);
            float lineTop = top + y * scale;
            // One more font row below the glyphs, for the shadow.
            int from = Mth.floor(lineTop), to = Mth.ceil(lineTop + (font.lineHeight + 1) * scale);
            for (int band = from; band < to; band++) {
                float t = Mth.clamp((band + 0.5f - lineTop) / (GLYPH_ROWS * scale), 0, 1);
                int colour = (alpha << 24) | lerp(t, topColour, bottomColour);
                graphics.enableScissor(0, band, width, band + 1);
                graphics.drawString(font, line, x, y, colour, shadow);
                graphics.disableScissor();
            }
        }
        graphics.pose().popPose();
    }

    private static int lerp(float t, int a, int b) {
        int r = (int) Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF);
        int g = (int) Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF);
        int bl = (int) Mth.lerp(t, a & 0xFF, b & 0xFF);
        return r << 16 | g << 8 | bl;
    }
}
