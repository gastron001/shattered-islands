package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.rift.SwordRifts;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The Solarium Sword's memory (see SwordRifts): opened by using the sword, it reads as the blade
 * remembering. A dark panel edged in pulsing solarium gold, motes of light drifting up through it,
 * and one memory for each pedestal the sword was set in, surfacing one after another: its
 * engraved name and how far it is, or that it is in another world (out of reach), or, for a
 * pedestal that is gone, a garbled memory fading out. Picking one cuts the rift; the small mark
 * beside it forgets it. Below, the sword's charge, as a bar of light.
 */
public final class RiftDestinationScreen extends Screen {
    private static final int PANEL_W = 280, HEADER = 58, ROW_H = 24, FOOTER = 66, ROW_W = 248, FORGET_W = 18;
    /** Solarium gold, its pale light, its dim embers, and the panel's dark. */
    private static final int GOLD = 0xFFD9A441, PALE = 0xFFFFE6A8, EMBER = 0xFF8A6430, DIM = 0xFF5C4A34;
    private static final int MOTES = 28;
    private static final long SURFACE_MS = 260, STAGGER_MS = 80;

    private final SwordRifts.ListPayload list;
    private final long openedAt = Util.getMillis();
    private final float[] moteX = new float[MOTES], moteSpeed = new float[MOTES], motePhase = new float[MOTES];
    private int left, top, panelH;

    private RiftDestinationScreen(SwordRifts.ListPayload list) {
        super(Component.translatable("shatteredislands.rift_screen.memory"));
        this.list = list;
        java.util.Random random = new java.util.Random(list.destinations().size() * 31L + list.percent());
        for (int i = 0; i < MOTES; i++) {
            moteX[i] = random.nextFloat();
            moteSpeed[i] = 0.012f + random.nextFloat() * 0.025f;
            motePhase[i] = random.nextFloat();
        }
    }

    public static void open(SwordRifts.ListPayload list) {
        Minecraft.getInstance().setScreen(list.destinations().isEmpty() ? null : new RiftDestinationScreen(list));
    }

    @Override
    protected void init() {
        List<SwordRifts.Destination> destinations = list.destinations();
        panelH = HEADER + destinations.size() * ROW_H + FOOTER;
        left = (width - PANEL_W) / 2;
        top = Math.max(4, (height - panelH) / 2);
        int rowLeft = left + (PANEL_W - ROW_W) / 2;
        for (int i = 0; i < destinations.size(); i++) {
            SwordRifts.Destination destination = destinations.get(i);
            int y = top + HEADER + i * ROW_H;
            Memory memory = new Memory(rowLeft, y, ROW_W - FORGET_W - 4, ROW_H - 4, destination, i);
            memory.active = list.canCut() && !destination.gone() && destination.distance() >= 0;
            addRenderableWidget(memory);
            Forget forget = new Forget(rowLeft + ROW_W - FORGET_W, y, FORGET_W, ROW_H - 4, destination, i);
            forget.setTooltip(Tooltip.create(Component.translatable("shatteredislands.rift_screen.forget")));
            addRenderableWidget(forget);
        }
    }

    private void choose(SwordRifts.Destination destination, boolean open) {
        PacketDistributor.sendToServer(new SwordRifts.ChoosePayload(list.hand(), destination.id(), open));
        if (open) {
            onClose();
        }
        // Forgetting: the server sends the list again, which opens a fresh screen.
    }

    /** How far the memory at this index has surfaced, 0 to 1, since the screen opened. */
    private float surfaced(int index) {
        float t = (Util.getMillis() - openedAt - index * STAGGER_MS) / (float) SURFACE_MS;
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Seconds since the screen opened, for the slow pulses. */
    private float seconds() {
        return (Util.getMillis() - openedAt) / 1000f;
    }

    private static int alpha(int color, float alpha) {
        int a = Math.max(5, Math.round(((color >>> 24) & 0xFF) * Mth.clamp(alpha, 0, 1)));
        return a << 24 | color & 0xFFFFFF;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The world sinks away into warm dark, the panel's light the only light left.
        graphics.fillGradient(0, 0, width, height, 0xB0120B04, 0xE0050302);
        float pulse = 0.5f + 0.5f * Mth.sin(seconds() * 2.2f);
        int right = left + PANEL_W, bottom = top + panelH;

        // A glow spilling out around the panel, then the panel itself.
        for (int g = 6; g >= 1; g--) {
            graphics.fill(left - g, top - g, right + g, bottom + g, alpha(0xFFD9A441, (0.05f + 0.04f * pulse) / g));
        }
        graphics.fillGradient(left, top, right, bottom, 0xF01C1309, 0xF00A0704);
        // Its edge: a thin line of gold, brighter at the corners, breathing.
        int edge = alpha(GOLD, 0.55f + 0.45f * pulse);
        graphics.fill(left, top, right, top + 1, edge);
        graphics.fill(left, bottom - 1, right, bottom, edge);
        graphics.fill(left, top, left + 1, bottom, edge);
        graphics.fill(right - 1, top, right, bottom, edge);
        for (int[] c : new int[][]{{left, top}, {right - 4, top}, {left, bottom - 4}, {right - 4, bottom - 4}}) {
            graphics.fill(c[0], c[1], c[0] + 4, c[1] + 4, alpha(PALE, 0.7f + 0.3f * pulse));
        }

        // Motes of light rising through the panel, flickering, fading towards the top.
        float time = seconds();
        for (int i = 0; i < MOTES; i++) {
            float rise = (motePhase[i] + time * moteSpeed[i] * 4) % 1f;
            int x = left + 4 + Math.round((moteX[i] + 0.02f * Mth.sin(time * 1.3f + i)) * (PANEL_W - 8));
            int y = bottom - 4 - Math.round(rise * (panelH - 8));
            float flicker = 0.5f + 0.5f * Mth.sin(time * 5f + i * 1.7f);
            float fade = Mth.sin(rise * Mth.PI);
            int size = i % 5 == 0 ? 2 : 1;
            graphics.fill(x, y, x + size, y + size, alpha(i % 3 == 0 ? PALE : GOLD, 0.15f + 0.55f * fade * flicker));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int centre = left + PANEL_W / 2;
        float intro = surfaced(0);

        // The heading, and under it the blade itself as a divider: a line of gold with a gem at its middle.
        graphics.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), centre, top + 12, alpha(PALE, intro));
        graphics.drawCenteredString(font, Component.translatable("shatteredislands.rift_screen.subtitle")
                .withStyle(ChatFormatting.ITALIC), centre, top + 26, alpha(EMBER, intro));
        int lineY = top + 42, half = Math.round(100 * intro);
        graphics.fillGradient(centre - half, lineY, centre, lineY + 1, alpha(GOLD, 0.05f), alpha(GOLD, 0.9f));
        graphics.fill(centre, lineY, centre + half, lineY + 1, alpha(GOLD, 0.6f));
        graphics.fill(centre - 2, lineY - 2, centre + 3, lineY + 3, alpha(GOLD, intro));
        graphics.fill(centre - 1, lineY - 1, centre + 2, lineY + 2, alpha(PALE, intro));

        // The charge: a bar of light, full and breathing when a rift can be cut.
        int count = list.destinations().size();
        int barY = top + HEADER + count * ROW_H + 8;
        int barW = 160, barX = centre - barW / 2;
        float charge = Mth.clamp(list.percent() / 100f, 0, 1);
        float pulse = 0.5f + 0.5f * Mth.sin(seconds() * 3f);
        graphics.fill(barX - 1, barY - 1, barX + barW + 1, barY + 5, 0xFF2A1E10);
        graphics.fill(barX, barY, barX + barW, barY + 4, 0xFF140E07);
        int filled = Math.round(barW * charge);
        if (filled > 0) {
            int from = list.canCut() ? alpha(GOLD, 0.8f + 0.2f * pulse) : EMBER;
            int to = list.canCut() ? PALE : DIM;
            graphics.fillGradient(barX, barY, barX + filled, barY + 4, to, from);
        }
        Component chargeText = Component.translatable("shatteredislands.sword.charge", list.percent());
        graphics.drawCenteredString(font, chargeText, centre, barY + 9, list.canCut() ? GOLD : EMBER);
        Component hint = list.canCut() ? Component.translatable("shatteredislands.rift_screen.hint")
                : Component.translatable("shatteredislands.sword.no_charge");
        List<FormattedCharSequence> lines = font.split(hint.copy().withStyle(ChatFormatting.ITALIC), PANEL_W - 24);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(font, lines.get(i), centre, barY + 25 + i * 10, list.canCut() ? 0xFF9A8060 : 0xFFA07050);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** One remembered pedestal: picked, the sword cuts a rift to it. */
    private final class Memory extends AbstractButton {
        private final SwordRifts.Destination destination;
        private final int index;

        Memory(int x, int y, int width, int height, SwordRifts.Destination destination, int index) {
            super(x, y, width, height, label(destination));
            this.destination = destination;
            this.index = index;
        }

        @Override
        public void onPress() {
            choose(destination, true);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            float shown = surfaced(index + 1);
            if (shown <= 0) {
                return;
            }
            Font font = Minecraft.getInstance().font;
            int x = getX() + Math.round((1 - shown) * -10), y = getY(), w = getWidth(), h = getHeight();
            boolean lit = isHoveredOrFocused() && active;
            boolean reachable = !destination.gone() && destination.distance() >= 0;

            // The memory's shard of light: a soft band, warmer and brighter under the cursor.
            int band = lit ? 0x60D9A441 : reachable ? 0x26D9A441 : 0x14806040;
            graphics.fillGradient(x, y, x + w, y + h, alpha(band, shown), alpha(band & 0x00FFFFFF | 0x08000000, shown));
            graphics.fill(x, y, x + 2, y + h, alpha(lit ? PALE : reachable ? GOLD : DIM, shown));
            if (lit) {
                graphics.fill(x, y + h - 1, x + w, y + h, alpha(GOLD, 0.6f * shown));
            }

            // A gem for each memory, glowing when it can be reached.
            int gemX = x + 9, gemY = y + h / 2;
            float glow = 0.6f + 0.4f * Mth.sin(seconds() * 3f + index);
            int gem = reachable ? alpha(lit ? PALE : GOLD, (lit ? 1 : glow) * shown) : alpha(DIM, shown);
            graphics.fill(gemX - 1, gemY - 2, gemX + 2, gemY + 3, gem);
            graphics.fill(gemX - 2, gemY - 1, gemX + 3, gemY + 2, gem);

            // Its name, and how far, set right; a lost one comes through garbled.
            int textY = y + (h - 8) / 2;
            if (destination.gone()) {
                Component garbled = Component.literal("▒▒▒▒▒▒").withStyle(Style.EMPTY.withObfuscated(true));
                graphics.drawString(font, garbled, x + 18, textY, alpha(DIM, shown), false);
                Component gone = Component.translatable("shatteredislands.rift_screen.gone").withStyle(ChatFormatting.ITALIC);
                graphics.drawString(font, gone, x + w - 6 - font.width(gone), textY, alpha(0xFF6E5A44, shown), false);
                return;
            }
            Component name = destination.name();
            Component where = destination.distance() < 0
                    ? Component.translatable("shatteredislands.rift_screen.elsewhere").withStyle(ChatFormatting.ITALIC)
                    : Component.translatable("shatteredislands.rift_screen.blocks", destination.distance());
            int whereW = font.width(where);
            int nameRoom = w - 18 - 12 - whereW;
            String shownName = font.plainSubstrByWidth(name.getString(), Math.max(10, nameRoom));
            int nameColor = !reachable ? 0xFF7A6A58 : lit ? PALE : active ? GOLD : EMBER;
            graphics.drawString(font, shownName, x + 18, textY, alpha(nameColor, shown), lit);
            graphics.drawString(font, where, x + w - 6 - whereW, textY, alpha(reachable ? 0xFFB09070 : 0xFF6E5A44, shown), false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** The small mark beside a memory: picked, the sword forgets that pedestal. */
    private final class Forget extends AbstractButton {
        private final SwordRifts.Destination destination;
        private final int index;

        Forget(int x, int y, int width, int height, SwordRifts.Destination destination, int index) {
            super(x, y, width, height, Component.translatable("shatteredislands.rift_screen.forget"));
            this.destination = destination;
            this.index = index;
        }

        @Override
        public void onPress() {
            choose(destination, false);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            float shown = surfaced(index + 1);
            if (shown <= 0) {
                return;
            }
            boolean lit = isHoveredOrFocused();
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            if (lit) {
                graphics.fill(x, y, x + w, y + h, alpha(0x50A03020, shown));
            }
            Font font = Minecraft.getInstance().font;
            graphics.drawCenteredString(font, "✕", x + w / 2, y + (h - 8) / 2, alpha(lit ? 0xFFFF7A5A : 0xFF6E5A44, shown));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** What a memory reads as, for narration (and the button's message). */
    private static Component label(SwordRifts.Destination destination) {
        if (destination.gone()) {
            return Component.translatable("shatteredislands.rift_screen.gone");
        }
        if (destination.distance() < 0) {
            return destination.name().copy().append(" · ")
                    .append(Component.translatable("shatteredislands.rift_screen.elsewhere"));
        }
        MutableComponent where = Component.translatable("shatteredislands.rift_screen.blocks", destination.distance());
        return destination.name().copy().append(" · ").append(where);
    }
}
