package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.world.depths.DescentPayloads.Tell;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Asked at the end of the broken bridge: jump into the opening, or not; and, back where one landed in the
 * Depths, whether to leave them. Only words over the view, low on the screen above the hotbar, with a
 * soft shade behind them that fades out to all sides; the options one under the other.
 */
public final class DescentScreen extends Screen {
    private static final int WIDTH = 250, OPTION_W = 130, OPTION_H = 16, LINE = 11;
    /** Room left under the options for the hotbar, hearts and armour. */
    private static final int BELOW = 52;
    /** How far past the words the shade goes. */
    private static final int SHADE_OUT = 46;
    private static final int GOLD = 0xFFF0BE5A, PALE = 0xFFFFF0C4, TEXT = 0xFFEBDCC0;

    private final boolean leaving;
    private List<FormattedCharSequence> lines = List.of();
    private int top;

    private DescentScreen(boolean leaving) {
        super(Component.translatable(key(leaving, "title")));
        this.leaving = leaving;
    }

    private static String key(boolean leaving, String name) {
        return "shatteredislands.descent." + (leaving ? "leave." : "jump.") + name;
    }

    public static void ask(boolean leaving) {
        Minecraft minecraft = Minecraft.getInstance();
        // Not over something else the player has open.
        if (minecraft.screen == null && !DescentCutscene.active()) {
            minecraft.setScreen(new DescentScreen(leaving));
        }
    }

    @Override
    protected void init() {
        lines = font.split(Component.translatable(key(leaving, "text")), WIDTH);
        int options = height - BELOW - 2 * OPTION_H;
        top = options - 8 - lines.size() * LINE - 16;
        int x = (width - OPTION_W) / 2;
        addRenderableWidget(new Option(x, options, Component.translatable(key(leaving, "yes")), true));
        addRenderableWidget(new Option(x, options + OPTION_H, Component.translatable(key(leaving, "no")), false));
    }

    /** No panel and no blur, only a shade: darkest behind the words, gone before it has an edge. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int wide = font.width(title);
        for (FormattedCharSequence line : lines) {
            wide = Math.max(wide, font.width(line));
        }
        float midX = width / 2f, midY = (top + height - BELOW) / 2f, halfX = wide / 2f + SHADE_OUT, halfY = (height - BELOW - top) / 2f + SHADE_OUT * 0.6f;
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.pose().last().pose();
        int cells = 20;
        for (int i = 0; i < cells; i++) {
            for (int j = 0; j < cells; j++) {
                for (int[] corner : new int[][] {{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
                    float u = 2f * (i + corner[0]) / cells - 1, v = 2f * (j + corner[1]) / cells - 1;
                    // Nearly a box with round corners.
                    float out = (float) Math.pow(Math.pow(Math.abs(u), 3) + Math.pow(Math.abs(v), 3), 1 / 3.0);
                    float shade = Mth.clamp((1 - out) / 0.45f, 0, 1);
                    buffer.addVertex(matrix, midX + u * halfX, midY + v * halfY, 0)
                            .setColor(0.07f, 0.045f, 0.03f, 0.66f * shade * shade * (3 - 2 * shade));
                }
            }
        }
        graphics.flush();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), width / 2, top, PALE);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(font, lines.get(i), width / 2, top + 16 + i * LINE, TEXT);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class Option extends AbstractButton {
        private final boolean yes;

        Option(int x, int y, Component text, boolean yes) {
            super(x, y, OPTION_W, OPTION_H, text);
            this.yes = yes;
        }

        @Override
        public void onPress() {
            onClose();
            if (yes) {
                PacketDistributor.sendToServer(new Tell(leaving ? Tell.LEAVE : Tell.JUMP));
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean lit = isHoveredOrFocused();
            int middle = getX() + width / 2, y = getY() + (height - 8) / 2, half = font.width(getMessage()) / 2;
            graphics.drawCenteredString(font, getMessage(), middle, y, lit ? PALE : GOLD);
            if (lit) {
                graphics.drawString(font, ">", middle - half - 12, y, PALE);
                graphics.drawString(font, "<", middle + half + 7, y, PALE);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
