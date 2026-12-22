package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.rift.GradientText;
import com.example.shatteredislands.world.depths.ColossusFight;
import com.example.shatteredislands.world.depths.Manipulator;
import com.example.shatteredislands.world.depths.StormShape;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Random;

/**
 * What the fight with the Relic Colossus puts on the screen (see {@link ColossusFightView}): at the top the
 * time still to be survived, an eye between two fuses that burn down toward it; and, once it has been
 * survived, what the colossus has to say to that, its letters all wrong at first. In the third phase (HuntView), how
 * many hits it can still take, round its eye, open while it can be hit; and over the crosshair the manipulator's charge.
 */
public final class ColossusHud {
    public static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "colossus_timer");
    private static final Style STYLE = Style.EMPTY.withFont(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift"));

    /** How long a fuse is, and from how many ticks left on the time is red. */
    private static final int FUSE = 72, LAST = 30 * 20;
    /** The eye's half width at each row, from its middle up or down. */
    private static final int[] EYE = {10, 9, 8, 6, 3};

    // What it says, in ticks since the fight was over: when each line comes (the first once its eye has narrowed), and how long until it can be read; when they go.
    private static final int FIRST = ColossusFightView.WITHDRAW + 10, FIRST_CLEARS = 45, SECOND = FIRST + 75, SECOND_CLEARS = 65, GOES = SECOND + 140, FADE = 25;
    /** The tick it has all been said. */
    static final int SPOKEN = GOES + FADE;
    /** What stands for the letters that cannot be read yet. */
    private static final String WRONG = "ABCDEFGHKLMNOPRSTUVXYZabcdefghiklmnorstuvxyz0123456789#%&?@$ЖЯЮЭФЦШИДЛжяюэфцшидлзч<>/|\\!;:ijlt.,'";

    private ColossusHud() {}

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        StormView.renderWhite(graphics, partial);
        if (minecraft.options.hideGui || minecraft.player == null || !DepthsView.active() && !StormView.on()) {
            return;
        }
        double since = ColossusFightView.since(partial);
        if (StormView.on()) {
            storm(graphics, minecraft, since, partial);
        } else if (ColossusFightView.on()) {
            timer(graphics, minecraft.font, ColossusFightView.timeLeft(partial), since, (float) Mth.clamp(since / 20, 0, 1), partial);
        } else if (HuntView.hunting()) {
            hunted(graphics, since);
            if (HuntView.carrying() && !HuntView.falling()) {
                manipulator(graphics);
            }
            Component use = minecraft.options.keyUse.getTranslatedKeyMessage();
            hint(graphics, minecraft.font, Component.translatable("shatteredislands.colossus.hint.catch", use), since - 20, 170);
            hint(graphics, minecraft.font, Component.translatable("shatteredislands.colossus.hint.strike"), since - 200, 170);
        } else if (ColossusFightView.leftLying()) {
            Vec3 lies = ColossusFightView.leftBehind();
            boolean near = lies != null && minecraft.player.position().distanceTo(Vec3.atBottomCenterOf(DepthsView.middle()).add(lies)) < 5;
            if (near) {
                hint(graphics, minecraft.font, Component.translatable("shatteredislands.colossus.hint.take", minecraft.options.keyUse.getTranslatedKeyMessage()), 20, 60);
            } else {
                hint(graphics, minecraft.font, Component.translatable("shatteredislands.colossus.hint.left"), since - 10, 200);
            }
        } else if (ColossusFightView.cooling(partial) >= 0) {
            cooling(graphics, ColossusFightView.cooling(partial), ColossusFightView.moduleHits());
        } else if (ColossusFightView.over()) {
            if (since < 20) {
                timer(graphics, minecraft.font, 0, since + 1000, (float) (1 - since / 20), partial);
            }
            say(graphics, minecraft.font, "shatteredislands.colossus.voice.1", since - FIRST, FIRST_CLEARS, since, 0.27f, 2.2f, 1);
            say(graphics, minecraft.font, "shatteredislands.colossus.voice.2", since - SECOND, SECOND_CLEARS, since, 0.39f, 1.5f, 2);
        }
    }

    // ---- The storm ----

    private static int hinted, hintedFor;
    /** Its casing, what burns in that, the two halves of the ball, the core between them, the nodes' lamps (made by tools/make_meltdown_timer.py). */
    private static final ResourceLocation MELTDOWN = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/meltdown.png");
    private static final int CASING = 200, CASING_HIGH = 20, CHANNEL = 76, CHANNEL_FROM = 8;

    /**
     * The time till it destroys itself: what burns in the casing goes out from its ends toward the core in the middle,
     * the ball round that comes apart further and further, and under it is a lamp for each power node.
     */
    private static void meltdown(GuiGraphics graphics, Font font, double left, float shown, float partial) {
        int alpha = (int) (shown * 255), middle = graphics.guiWidth() / 2, x = middle - CASING / 2, y = 7;
        if (alpha < 8) {
            return;
        }
        boolean last = left < 60 * 20;
        double beat = last ? Math.pow(1 - (20 - left % 20) / 20, 3) : 0;
        if (left < LAST) {
            // It shakes itself apart.
            Random random = new Random((long) left * 31);
            x += random.nextInt(3) - 1;
            y += random.nextInt(3) - 1;
        }
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        graphics.setColor(1, 1, 1, shown);
        graphics.blit(MELTDOWN, x, y, 0, 0, CASING, CASING_HIGH, 256, 96);
        int burns = (int) Math.round(CHANNEL * Math.min(1, left / StormShape.LENGTH)), row = last ? 40 : 20;
        if (burns > 0) {
            int from = CHANNEL_FROM + CHANNEL - burns, right = CASING - CHANNEL_FROM - CHANNEL;
            graphics.blit(MELTDOWN, x + from, y, from, row, burns, CASING_HIGH, 256, 96);
            graphics.blit(MELTDOWN, x + right, y, right, row, burns, CASING_HIGH, 256, 96);
            int flicker = new Random((long) (left * 0.6) * 17).nextInt(2);
            graphics.fill(x + from, y + 7 - flicker, x + from + 1, y + 13, 0xFFFFF0C8);
            graphics.fill(x + right + burns - 1, y + 7 - flicker, x + right + burns, y + 13, 0xFFFFF0C8);
        }
        int apart = (int) Math.round(2 + 4 * (1 - left / StormShape.LENGTH) + 2 * beat), ball = x + CASING / 2 - 14, centre = y + CASING_HIGH / 2;
        graphics.blit(MELTDOWN, x + CASING / 2 - 7, centre - 7, last ? 214 : 200, 26, 14, 14, 256, 96);
        graphics.blit(MELTDOWN, ball, centre - 13 - apart, 200, 0, 28, 13, 256, 96);
        graphics.blit(MELTDOWN, ball, centre + apart, 200, 13, 28, 13, 256, 96);
        for (int i = 0; i < StormShape.NODES; i++) {
            boolean broken = i >= StormShape.NODES - StormView.broken();
            graphics.blit(MELTDOWN, x + CASING / 2 - 5 + (i - 1) * 13, y + 50, broken ? 211 : 200, 40, 11, 9, 256, 96);
        }
        graphics.setColor(1, 1, 1, 1);
        int seconds = Mth.ceil(left / 20);
        FormattedCharSequence time = Component.literal(String.format("%d:%02d", seconds / 60, seconds % 60)).withStyle(STYLE).getVisualOrderText();
        float scale = 1.5f + 0.25f * (float) beat;
        GradientText.drawCentred(graphics, font, List.of(time), middle + 0.5f, y + 34 - 4 * (scale - 1.5f), scale, 0, alpha, true, last ? 0xFFD0B8 : 0xF0E2FF, last ? 0xFF2E1C : 0xFF9436);
        int told = (int) (alpha * Mth.clamp((120 - (StormShape.LENGTH - left)) / 30, 0, 1));
        if (told >= 8) {
            FormattedCharSequence word = Component.translatable("shatteredislands.colossus.destruct").withStyle(STYLE).getVisualOrderText();
            GradientText.drawCentred(graphics, font, List.of(word), middle + 0.5f, y + 63, 1, 0, told, true, 0xF0E2FF, 0xFF9436);
        }
    }

    /** The time left till it destroys itself, a mark for each power node, what there is to do. */
    private static void storm(GuiGraphics graphics, Minecraft minecraft, double since, float partial) {
        double left = StormView.left(partial);
        if (left >= 0) {
            float shown = (float) Mth.clamp((StormShape.LENGTH - left) / 20, 0, 1);
            meltdown(graphics, minecraft.font, left, shown, partial);
        }
        int hint = StormView.hint();
        if (hint > 0) {
            Component line = switch (hint) {
                case 1 -> Component.translatable("shatteredislands.colossus.hint.climb");
                case 2 -> Component.translatable("shatteredislands.colossus.hint.lift");
                case 3 -> Component.translatable("shatteredislands.colossus.hint.nodes");
                case 5 -> Component.translatable("shatteredislands.colossus.hint.crumbles");
                default -> Component.translatable("shatteredislands.colossus.hint.core", minecraft.options.keyUse.getTranslatedKeyMessage());
            };
            hint(graphics, minecraft.font, line, hint == hinted ? hintedFor + partial : 0, 100000);
        }
    }

    // ---- The time ----

    private static void timer(GuiGraphics graphics, Font font, double left, double since, float shown, float partial) {
        int alpha = (int) (shown * 255);
        if (alpha < 8) {
            return;
        }
        boolean last = left < LAST;
        int middle = graphics.guiWidth() / 2, y = 13;
        double beat = last ? Math.pow(1 - (20 - left % 20) / 20, 3) : 0;  // once a second, dying away

        // The fuses: what is burnt, what is left, notches, and the fire at their ends.
        int burning = (int) Math.round(FUSE * Math.min(1, left / ColossusFight.LENGTH));
        for (int side = -1; side <= 1; side += 2) {
            int in = middle + side * 14;
            bar(graphics, in, side, 0, FUSE + 1, y - 2, y + 3, fade(0x0C0806, alpha * 3 / 4));
            bar(graphics, in, side, 1, FUSE, y - 1, y + 2, fade(0x2C1B12, alpha));
            bar(graphics, in, side, 1, burning, y - 1, y + 2, fade(last ? 0xB0261A : 0xC8641E, alpha));
            bar(graphics, in, side, 1, burning, y - 1, y, fade(last ? 0xFF6A4A : 0xFFB45A, alpha));
            for (int notch = 1; notch < 6; notch++) {
                bar(graphics, in, side, FUSE * notch / 6, FUSE * notch / 6 + 1, y - 1, y + 2, fade(0x0C0806, alpha * 3 / 4));
            }
            if (burning > 1) {
                int flicker = new Random((long) (since * 0.7) * 31 + side).nextInt(3);
                bar(graphics, in, side, burning - 1, burning + 1, y - 2 - flicker, y + 3, fade(0xFFE9B0, alpha));
                bar(graphics, in, side, burning + 1, burning + 2, y - 1, y + 2, fade(0xFF8A2E, alpha * 2 / 3));
            }
            // A little spike to close it off.
            bar(graphics, in, side, FUSE + 1, FUSE + 4, y, y + 1, fade(0x8A6A48, alpha));
        }

        // The eye: its pupil goes the way the real one does. It blinks now and then.
        double blinks = since % 90;
        double open = blinks < 6 ? Math.abs(blinks - 3) / 3 : 1;
        int look = (int) Math.round(ColossusFightView.leaning(partial) * 5);
        for (int row = -EYE.length; row <= EYE.length; row++) {
            int at = (int) Math.round(Math.abs(row) / Math.max(0.12, open));
            if (at > EYE.length) {
                continue;
            }
            int rim = at == EYE.length ? 3 : EYE[at] + 2;
            graphics.fill(middle - rim, y + row, middle + rim + 1, y + row + 1, fade(0x0C0806, alpha));
            if (at < EYE.length) {
                int half = EYE[at];
                graphics.fill(middle - half, y + row, middle + half + 1, y + row + 1, fade(last ? mix(0x8A1A10, 0xFF5A3A, beat) : 0xA8481A, alpha));
                int iris = 4 - Math.abs(row);
                if (iris >= 0) {
                    int from = Math.max(middle - half, middle + look - iris), to = Math.min(middle + half, middle + look + iris);
                    graphics.fill(from, y + row, to + 1, y + row + 1, fade(0xFFB040, alpha));
                }
                if (Math.abs(row) <= 2) {
                    graphics.fill(middle + look, y + row, middle + look + 1, y + row + 1, fade(0xFFF6D8, alpha));
                }
            }
        }

        int seconds = Mth.ceil(left / 20);
        FormattedCharSequence time = Component.literal(String.format("%d:%02d", seconds / 60, seconds % 60)).withStyle(STYLE).getVisualOrderText();
        float scale = 1.6f + 0.25f * (float) beat;
        // Around its own middle as it beats.
        GradientText.drawCentred(graphics, font, List.of(time), middle + 0.5f, y + 15 - 4 * (scale - 1.6f), scale, 0, alpha, true,
                last ? 0xFFD0B8 : 0xFFF3CF, last ? 0xFF2E1C : 0xFF9436);

        // For a while at the start, what it is all about.
        int told = (int) (alpha * Mth.clamp((120 - since) / 30, 0, 1));
        if (told >= 8) {
            FormattedCharSequence word = Component.translatable("shatteredislands.colossus.survive").withStyle(STYLE).getVisualOrderText();
            GradientText.drawCentred(graphics, font, List.of(word), middle + 0.5f, y + 32, 1, 0, told, true, 0xFFF3CF, 0xFF9436);
        }
    }

    // ---- Its cooling ----

    /**
     * While the colossus cools, its module out to be hit: a bar of cold light, burning down from both ends toward the
     * middle as the time runs out, and under it a mark for each of the module's three lives, dark once it is hit.
     */
    private static void cooling(GuiGraphics graphics, double left, int hits) {
        // In as it begins, out as it ends.
        int alpha = (int) (255 * Mth.clamp((1 - left) * 12, 0, 1) * Mth.clamp(left * 20, 0, 1));
        if (alpha < 8) {
            return;
        }
        int middle = graphics.guiWidth() / 2, y = 13, length = (int) Math.round(FUSE * left);
        boolean last = left < 0.25;
        for (int side = -1; side <= 1; side += 2) {
            bar(graphics, middle, side, 0, FUSE + 1, y - 2, y + 3, fade(0x06090C, alpha * 3 / 4));
            bar(graphics, middle, side, 1, FUSE, y - 1, y + 2, fade(0x142028, alpha));
            bar(graphics, middle, side, 0, length, y - 1, y + 2, fade(last ? 0x3A78A8 : 0x3AA8D8, alpha));
            bar(graphics, middle, side, 0, length, y - 1, y, fade(0xC8F4FF, alpha));
            if (length > 1) {
                bar(graphics, middle, side, length - 1, length + 1, y - 2, y + 3, fade(0xF0FCFF, alpha));
            }
        }
        for (int i = 0; i < ColossusFight.MODULE_HITS; i++) {
            int x = middle + (i - 1) * 9;
            graphics.fill(x - 3, y + 6, x + 4, y + 13, fade(0x06090C, alpha));
            graphics.fill(x - 2, y + 7, x + 3, y + 12, fade(i < ColossusFight.MODULE_HITS - hits ? 0x78E2FF : 0x3A1410, alpha));
        }
    }

    // ---- The hunt ----

    /** A line over the hotbar, {@code t} ticks after it came, for {@code stays} of them. */
    private static void hint(GuiGraphics graphics, Font font, Component line, double t, double stays) {
        int alpha = (int) (255 * Mth.clamp(Math.min(t / 12, (stays - t) / 20), 0, 1));
        if (alpha >= 8) {
            List<FormattedCharSequence> rows = font.split(line, Math.max(120, graphics.guiWidth() - 24));
            for (int i = 0; i < rows.size(); i++) {
                graphics.drawCenteredString(font, rows.get(i), graphics.guiWidth() / 2, graphics.guiHeight() - 72 - (rows.size() - 1 - i) * 10, fade(0xE9DCFF, alpha));
            }
        }
    }

    /** The hits it can still take, half to each side of its eye: wide open while it can be hit, lowered while it fends off, shut while it hides. */
    private static void hunted(GuiGraphics graphics, double since) {
        int alpha = (int) (255 * Mth.clamp(since / 20, 0, 1)), middle = graphics.guiWidth() / 2, y = 13, pips = ColossusFight.HUNT_HITS / 2;
        if (alpha < 8) {
            return;
        }
        int left = ColossusFight.HUNT_HITS - HuntView.hits();
        boolean open = HuntView.busy() && !HuntView.hidden();
        for (int side = -1; side <= 1; side += 2) {
            int in = middle + side * 14, lit = side < 0 ? (left + 1) / 2 : left / 2;
            bar(graphics, in, side, 0, pips * 5 + 2, y - 3, y + 4, fade(0x0C0806, alpha * 3 / 4));
            for (int i = 0; i < pips; i++) {
                boolean there = i < lit;
                bar(graphics, in, side, i * 5 + 1, i * 5 + 5, y - 2, y + 3, fade(there ? open ? 0xC8641E : 0x74401E : 0x24160F, alpha));
                if (there) {
                    bar(graphics, in, side, i * 5 + 1, i * 5 + 5, y - 2, y - 1, fade(open ? 0xFFB45A : 0xA86A34, alpha));
                }
            }
        }
        double lids = HuntView.falling() ? 0.3 : HuntView.hidden() ? 0.12 : open ? 1 : 0.5;
        for (int row = -EYE.length; row <= EYE.length; row++) {
            int at = (int) Math.round(Math.abs(row) / lids);
            if (at > EYE.length) {
                continue;
            }
            int rim = at == EYE.length ? 3 : EYE[at] + 2;
            graphics.fill(middle - rim, y + row, middle + rim + 1, y + row + 1, fade(0x0C0806, alpha));
            if (at < EYE.length) {
                graphics.fill(middle - EYE[at], y + row, middle + EYE[at] + 1, y + row + 1, fade(open ? 0xC8501A : HuntView.hidden() ? 0x2C1B12 : 0x5A3A8A, alpha));
                int iris = 4 - Math.abs(row);
                if (iris >= 0 && !HuntView.hidden()) {
                    graphics.fill(middle - iris, y + row, middle + iris + 1, y + row + 1, fade(open ? 0xFFC050 : 0xB08AE8, alpha));
                }
            }
        }
    }

    /** Over the crosshair, clear of the path shown under it: how much charge is left, dull while it cannot be used; and a mark for each thing it holds. */
    private static void manipulator(GuiGraphics graphics) {
        Manipulator has = HuntView.manipulator();
        int middle = graphics.guiWidth() / 2, y = graphics.guiHeight() / 2 - 26, half = 20;
        if (!has.on() && has.ready() && has.charge() >= Manipulator.CHARGE) {
            return;  // ready: nothing to tell
        }
        graphics.fill(middle - half - 1, y - 1, middle + half + 1, y + 3, 0xA00A0610);
        int full = Math.round(2f * half * has.charge() / Manipulator.CHARGE);
        graphics.fill(middle - half, y, middle - half + full, y + 2, has.on() ? 0xFFC49CFF : has.ready() ? 0xFF8A5CD8 : has.spent() ? 0xFF9A3A3A : 0xFF55486A);
        for (int i = 0; i < HuntView.holding(); i++) {
            int x = middle + i * 5 - HuntView.holding() * 5 / 2;
            graphics.fill(x, y + 5, x + 4, y + 9, 0xC00A0610);
            graphics.fill(x + 1, y + 6, x + 3, y + 8, 0xFFE9DCFF);
        }
    }

        /** A piece of what goes out to one side: {@code from} and {@code to} count from {@code in} that way. */
    private static void bar(GuiGraphics graphics, int in, int side, int from, int to, int top, int bottom, int colour) {
        if (to > from) {
            graphics.fill(side > 0 ? in + from : in - to + 1, top, side > 0 ? in + to : in - from + 1, bottom, colour);
        }
    }

    private static int fade(int colour, int alpha) {
        return alpha << 24 | colour;
    }

    private static int mix(int a, int b, double t) {
        int colour = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            colour |= (int) Mth.lerp(t, a >> shift & 0xFF, b >> shift & 0xFF) << shift;
        }
        return colour;
    }

    // ---- What it says ----

    /** A line, {@code t} ticks after it came: wrong letters that one by one, in no order, turn into the right ones. */
    private static void say(GuiGraphics graphics, Font font, String key, double t, int clears, double since, float height, float scale, int seed) {
        float shown = (float) Mth.clamp(Math.min(t / 12, (SPOKEN - since) / FADE), 0, 1);
        int alpha = (int) (shown * 255);
        if (t < 0 || alpha < 8) {
            return;
        }
        String line = Component.translatable(key).getString();
        FormattedCharSequence text = Component.literal(scrambled(font, line, t, clears, seed)).withStyle(STYLE).getVisualOrderText();
        scale = Math.min(scale, (graphics.guiWidth() - 24f) / Math.max(1, font.width(Component.literal(line).withStyle(STYLE))));
        float x = graphics.guiWidth() / 2f, y = graphics.guiHeight() * height;
        // It shakes, less and less, with torn ghosts of itself to both sides.
        float wild = (float) Mth.clamp(1 - t / clears, 0, 1);
        Random random = new Random((long) t * 7919 + seed);
        if (wild > 0) {
            x += (random.nextFloat() - 0.5f) * 5 * wild;
            y += (random.nextFloat() - 0.5f) * 3 * wild;
            int ghost = (int) (alpha * 0.35f * wild);
            if (ghost >= 8) {
                float apart = 2 + random.nextFloat() * 5 * wild;
                GradientText.drawCentred(graphics, font, List.of(text), x - apart, y, scale, 0, ghost, false, 0xFF2A18, 0xFF2A18);
                GradientText.drawCentred(graphics, font, List.of(text), x + apart, y, scale, 0, ghost, false, 0x8A4CFF, 0x8A4CFF);
            }
        }
        GradientText.drawCentred(graphics, font, List.of(text), x, y, scale, 0, alpha, true, 0xFFF3CF, 0xFF7A26);
    }

    private static String scrambled(Font font, String line, double t, int clears, int seed) {
        Random order = new Random(seed * 31L), random = new Random((long) (t / 2) * 104729 + seed);
        StringBuilder out = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            char right = line.charAt(i);
            // None is right at first, all are at the end.
            boolean clear = t >= clears * (0.35 + 0.65 * order.nextDouble());
            out.append(clear || right == ' ' ? right : wrong(font, right, random));
        }
        return out.toString();
    }

    /** Another letter as wide as this one, so that the line keeps its place. */
    private static char wrong(Font font, char right, Random random) {
        int width = width(font, right);
        char pick = right;
        for (int i = 0; i < 30; i++) {
            pick = WRONG.charAt(random.nextInt(WRONG.length()));
            if (pick != right && width(font, pick) == width) {
                break;
            }
        }
        return pick;
    }

    private static int width(Font font, char letter) {
        return font.width(Component.literal(String.valueOf(letter)).withStyle(STYLE));
    }

    /** The sounds to it all, once a tick. */
    static void tick(LocalPlayer player, int since) {
        int hint = StormView.hint();
        hintedFor = hint == hinted ? hintedFor + 1 : 0;
        hinted = hint;
        if (ColossusFightView.on()) {
            double left = ColossusFightView.timeLeft(1);
            if (left > 0 && left <= 10 * 20 && left % 20 == 0) {
                sound(player, SoundEvents.WARDEN_HEARTBEAT, 1, 0.8f);
            }
        } else if (ColossusFightView.over()) {
            if (since == FIRST || since == SECOND) {
                sound(player, SoundEvents.WARDEN_NEARBY_CLOSER, 2, 0.5f);
            } else if (since == FIRST + FIRST_CLEARS || since == SECOND + SECOND_CLEARS) {
                sound(player, SoundEvents.WARDEN_HEARTBEAT, 2, 0.5f);
            } else if (since % 3 == 0 && (since > FIRST && since < FIRST + FIRST_CLEARS || since > SECOND && since < SECOND + SECOND_CLEARS)) {
                sound(player, SoundEvents.SCULK_CLICKING, 0.6f, 0.5f + player.getRandom().nextFloat() * 0.5f);
            }
        }
    }

    private static void sound(LocalPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playLocalSound(player, sound, SoundSource.HOSTILE, volume, pitch);
    }
}
