package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.world.depths.DescentPayloads.Tell;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Asked at the end of the broken bridge: jump into the opening, or not; and, back where one landed in the
 * Depths, whether to leave them. Only words over the view, low on the screen above the hotbar, nothing
 * behind them and nothing darkened; the options one under the other.
 */
public final class DescentScreen extends Screen {
    private static final int WIDTH = 250, OPTION_W = 130, OPTION_H = 16, LINE = 11;
    /** Room left under the options for the hotbar, hearts and armour. */
    private static final int BELOW = 52;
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

    /** Nothing behind it: no panel, no dark, no blur. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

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
