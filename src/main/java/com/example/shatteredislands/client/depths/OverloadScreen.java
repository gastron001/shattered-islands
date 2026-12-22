package com.example.shatteredislands.client.depths;

import java.util.Random;

import com.example.shatteredislands.world.depths.StormShape;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * What comes up once the colossus has destroyed itself and the world with it, and time stands still: what looks like
 * the game's own screen for a lost connection, as if the server had been overloaded by that. Nothing is lost, it is
 * only drawn: the player stays connected all the while. A little later it says that it goes back to what was last
 * whole, breaks up, and behind it all of it runs backward (StormView). It goes by the time of that, and closes with it.
 */
final class OverloadScreen extends Screen {
    /** The ticks after which it goes back by itself, and how long before its end it starts breaking up. */
    private static final int RESTORES = 100, BREAKS = 22;
    private static final int LINE = 11;

    private Button button;
    private boolean restores;

    OverloadScreen() {
        super(Component.translatable("disconnect.lost"));
    }

    /** How long it is there (ticks). */
    private static int stays() {
        return StormShape.BACKWARD - StormShape.WORDS;
    }

    @Override
    protected void init() {
        // It can be pressed, as one would; but it leads nowhere, only on.
        button = addRenderableWidget(Button.builder(Component.translatable(minecraft.isLocalServer() ? "gui.toTitle" : "gui.toMenu"), pressed -> restore())
                .bounds(width / 2 - 100, height / 2 + 40, 200, 20).build());
        button.active = !restores;
    }

    private void restore() {
        restores = true;
        button.active = false;
    }

    @Override
    public void tick() {
        double shown = StormView.words(1);
        if (shown < 0 || shown >= stays()) {
            onClose();
        } else if (shown >= RESTORES && !restores) {
            restore();
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** As without a world: nothing of it is to be seen behind. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderPanorama(graphics, partial);
        renderBlurredBackground(partial);
        renderMenuBackgroundTexture(graphics, MENU_BACKGROUND, 0, 0, 0, 0, width, height);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        double shown = Math.max(0, StormView.words(partial)), left = stays() - shown;
        Random random = new Random((long) shown * 7919);
        boolean breaks = left < BREAKS;
        graphics.pose().pushPose();
        if (breaks && random.nextInt(3) > 0) {
            graphics.pose().translate(random.nextInt(13) - 6, random.nextInt(5) - 2, 0);
        }
        super.render(graphics, mouseX, mouseY, partial);
        int y = height / 2 - 50;
        graphics.drawCenteredString(font, title, width / 2, y, 0xFFFFFF);
        // It falls further and further behind, until it gives up on that.
        int behind = 5000 + (int) Math.min(shown, RESTORES) * 850;
        y = rows(graphics, Component.translatable("shatteredislands.colossus.overload.reason"), y + 24, 0xFFFFFF);
        y = rows(graphics, Component.translatable("shatteredislands.colossus.overload.behind", behind, behind / 50), y, 0xFFFFFF);
        if (restores) {
            rows(graphics, Component.translatable("shatteredislands.colossus.overload.restore"), y + 6, 0xFFB45A);
        }
        graphics.pose().popPose();
        if (breaks) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            for (int i = 0; i < (BREAKS - left) / 2; i++) {
                int top = random.nextInt(height), from = random.nextInt(width) - width / 4;
                graphics.fill(from, top, from + 40 + random.nextInt(width / 2), top + 1 + random.nextInt(7), random.nextInt(3) == 0 ? 0xE0FF8C32 : random.nextBoolean() ? 0xE0A050FF : 0xF0000000);
            }
            graphics.pose().popPose();
        }
    }

    private int rows(GuiGraphics graphics, Component text, int y, int colour) {
        for (FormattedCharSequence row : font.split(text, Math.max(120, width - 50))) {
            graphics.drawCenteredString(font, row, width / 2, y, colour);
            y += LINE;
        }
        return y;
    }
}
