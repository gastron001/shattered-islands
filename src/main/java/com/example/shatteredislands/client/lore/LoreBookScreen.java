package com.example.shatteredislands.client.lore;

import com.example.shatteredislands.lore.Discovery;
import com.example.shatteredislands.ModTab;
import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.wings.Wings;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.PageButton;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads one of the four books of the Shattered Islands, open, two pages at a time. Each book's
 * pages are laid out in assets/shatteredislands/lore/volume_N.json (so resource packs can replace
 * them): an optional "background" (a 320x200 spread on a 512x256 sheet in textures/gui/, by
 * default lore_book), "single": true for a single sheet shown one page at a time, in the middle of
 * the spread, unnumbered (the note; a second page is its back, seen with a "Turn over" button, once it can all be read), optional inks ("ink", "heading", "faded", as #RRGGBB) and "pages", a list of
 * pages, each a list of elements drawn top to bottom —
 * <ul>
 *   <li>{@code {"title": key}}: large, centred;</li>
 *   <li>{@code {"log": 4, "day": "12"}}: a log entry's heading, "Log 4" left and "Day 12" right;</li>
 *   <li>{@code {"heading": key}}: a heading in the writer's own words, one line;</li>
 *   <li>{@code {"text": key, "wobble": 0-3, "center": true, "scale": n, "ink": "#RRGGBB"}}: wrapped text; wobble makes the
 *       handwriting unsteady (the writer's growing madness), 3 also turns the ink reddish;</li>
 *   <li>{@code {"image": "lore/crater", "width": w, "height": h, "labels": [{"text": key, "x", "y",
 *       "align": "left|center|right"}], "caption": key}}: a drawing from textures/gui/lore/, with
 *       translated labels over it and a caption under it;</li>
 *   <li>{@code {"recipe": "wings"}}: the Solarium Wings' recipe grid, its two mystery parts
 *       blacked out until known (gem or ingot by their c: tags), and its phantom membranes until had. Staying on it for
 *       {@link #LEARN_MILLIS} teaches the recipe (see Discovery);</li>
 *   <li>{@code {"grid": [nine item ids, "" for none], "result": id | "result_enchantment": id}}: any
 *       crafting recipe, drawn the same way;</li>
 *   <li>{@code {"overlay": "lore/ink_spill", "x", "y", "width", "height", "relative": true}}: a
 *       drawing laid over what is already on the page, taking no room; x, y from the page's top
 *       left, or with "relative", y from where the page has got to (so it can cover the lines just
 *       written, however many they took in this language), or with "after_text" instead, x, y from
 *       where the last line of text stopped (a pen trailing off);</li>
 *   <li>{@code {"learn": "ingot" | "rite" | "multitool" | "sword" | "note"}}: takes no room; the spread it is on,
 *       read for {@link #LEARN_MILLIS}, teaches that recipe (see Discovery);</li>
 *   <li>{@code {"leaf": "lore/log_leaf_front", "beneath": page}}: the page is a torn leaf, that picture
 *       (148x182, clear where torn away) over the page it lies on (from 1), which shows through;</li>
 *   <li>{@code {"gap": px}}.</li>
 * </ul>
 * Any element may carry {@code "only": "create"} or {@code "no_create"} to show only with or
 * without Create (see Refining). Text keys are translated, and may use § formatting codes.
 *
 * <p>A book may have a "cover" ({"background", inks, "elements"}), the closed book, shown alone before
 * the first opening; its first page is then the inside of the cover, on the left, and the numbers
 * printed count from the page after it. "openings" gives single openings (by number from 0, the cover not counted) a
 * background of their own, and "unnumbered" lists pages (from 1) with no number printed.
 *
 * <p>Each writer has a hand of their own: the book's "hand" (or an element's, written by someone else) is
 * {@code {"font": id, "tight": px, "jitter": px, "size": n, "slant": n, "sag": px, "drift": px, "fade": n,
 * "spread": px}}: the font its words are drawn in (tools/make_hand_fonts.py), how much closer its letters sit
 * than the font sets them, how far each strays off the line and how much its size varies, how far the
 * writing leans, how far a line droops by its end (a tired hand) or climbs (a hurried one), how faint a
 * letter may come out, and how far apart letters may stray. Text struck through (§m) is crossed out by
 * hand. "number_offset" adds that much to every page number printed (the pages before were torn out).
 *
 * <p>Until the Torn Note's spell has worked (see Library), the writing is runes, each standing where its
 * letter will be; as it works they turn, line by line from the top, glowing as they do. Until the last has turned, recipes show
 * only runes and nothing is learned. The legend (Lore#LEGEND_VOLUME) is the exception: it is in the
 * reader's own language from the start.
 */
public class LoreBookScreen extends Screen {
    private static final Logger LOG = LogUtils.getLogger();
    private static final long LEARN_MILLIS = 3000;
    /** The open book, unless the book's file names its own ("background": "lore_log" for textures/gui/lore_log.png). */
    private static final String DEFAULT_BACKGROUND = "lore_book";
    private static final int BOOK_W = 320, BOOK_H = 200, TEX_W = 512, TEX_H = 256;
    private static final int[] PAGE_X = {18, 170};
    private static final int PAGE_W = 132, TOP = 16, BOTTOM = 180, LINE = 10;
    private static final int MAD = 0xFF6E1E12, SLOT = 0x40503010;
    /** The book's inks; a book's file may set its own ("ink", "heading", "faded" as #RRGGBB). */
    private int ink = 0xFF3A2614, heading = 0xFF6B3410, faded = 0xFF7A6248;
    private static final int SLOT_SIZE = 18;

    private final int volume;
    private final List<JsonArray> pages = new ArrayList<>();
    private ResourceLocation background = texture(DEFAULT_BACKGROUND);
    private boolean single;
    /** How far the note's spell has come, 0 to 1; taken anew each frame. */
    private float understood;
    private static final Style RUNES = Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"));
    private static final int TURNING = 0xFF9A3FE0;
    /** The closed book, or null; and what is special about some openings and pages (see above). */
    private JsonObject cover;
    private final Map<String, Component> fromBook = new java.util.HashMap<>();
    private final java.util.Map<Integer, ResourceLocation> openings = new java.util.HashMap<>();
    private final java.util.Set<Integer> unnumbered = new java.util.HashSet<>();
    private static final int LEAF_W = 148, LEAF_H = 182;
    /** What is shown: the cover (if there is one), then each opening; see {@link #opening}. */
    private int spread;
    private int left, top;
    private PageButton back, forward;
    /** Turns a single sheet over. */
    private TurnOver over;
    private int lastSpread = -1;
    private long spreadSince;
    private boolean sent;
    /** Set while drawing: what the spread now open teaches, and on which page; what has been asked for. */
    private String learnHere;
    private int learnPage;
    private final java.util.Set<String> asked = new java.util.HashSet<>();
    /** Something just learned, shown over the book for {@link #BANNER_MILLIS} (more if long), and since when. */
    private Component banner;
    private long bannerSince;
    private static final long BANNER_MILLIS = 6000;
    /** A long message stays up longer: this much more per character past {@link #BANNER_SHORT} characters. */
    private static final long BANNER_PER_CHAR = 40;
    private static final int BANNER_SHORT = 40;
    /** Set while drawing: the tooltip to show for what the mouse is over. */
    private Component tooltip;
    private ItemStack hovered = ItemStack.EMPTY;
    /** Set while drawing: where the last line of text stopped. */
    private int textEndX, textEndY;
    /** The book's hand (see above), or null for the game's own font; and the hand of what is being drawn. */
    private Hand bookHand, hand;
    private final java.util.Map<JsonObject, Hand> elementHands = new java.util.IdentityHashMap<>();
    private int numberOffset;

    /** How a writer writes (see the class comment). */
    private record Hand(Style style, float tight, float jitter, float size, float slant, float sag, float drift,
                        float fade, float spread) {
        static Hand of(JsonObject o) {
            return new Hand(Style.EMPTY.withFont(ResourceLocation.parse(o.get("font").getAsString())), f(o, "tight"),
                    f(o, "jitter"), f(o, "size"), f(o, "slant"), f(o, "sag"), f(o, "drift"), f(o, "fade"), f(o, "spread"));
        }

        private static float f(JsonObject o, String key) {
            return o.has(key) ? o.get(key).getAsFloat() : 0;
        }
    }

    private LoreBookScreen(int volume, net.minecraft.world.item.ItemStack stack) {
        super(Component.translatable(volume == com.example.shatteredislands.lore.Lore.NOTE_VOLUME ? "item.shatteredislands.shattered_note"
                : volume == com.example.shatteredislands.lore.Lore.LEGEND_VOLUME ? "item.shatteredislands.legend"
                : "item.shatteredislands.shattered_chronicle_" + volume));
        this.volume = volume;
        // Pages written into this very book (the legend's when and where), by their key: "from_book" elements.
        var content = stack.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
        if (content != null) {
            for (Component page : content.getPages(false)) {
                if (page.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t) {
                    fromBook.put(t.getKey(), page);
                }
            }
        }
        load();
    }

    public static void open(int volume) {
        open(volume, net.minecraft.world.item.ItemStack.EMPTY);
    }

    public static void open(int volume, net.minecraft.world.item.ItemStack stack) {
        Minecraft.getInstance().setScreen(new LoreBookScreen(volume, stack));
    }

    /** A page's words: written into the book itself if it holds them (with what they name), else as the layout says. */
    private Component words(JsonObject e, String key) {
        Component own = e.has("from_book") ? fromBook.get(key) : null;
        return own != null ? own : Component.translatable(key);
    }

    private void load() {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "lore/volume_" + volume + ".json");
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            if (root.has("background")) {
                background = texture(root.get("background").getAsString());
            }
            single = root.has("single") && root.get("single").getAsBoolean();
            ink = colour(root, "ink", ink);
            heading = colour(root, "heading", heading);
            faded = colour(root, "faded", faded);
            if (root.has("cover")) {
                cover = root.getAsJsonObject("cover");
            }
            if (root.has("openings")) {
                root.getAsJsonObject("openings").entrySet().forEach(entry ->
                        openings.put(Integer.parseInt(entry.getKey()), texture(entry.getValue().getAsString())));
            }
            if (root.has("hand")) {
                bookHand = Hand.of(root.getAsJsonObject("hand"));
            }
            if (root.has("number_offset")) {
                numberOffset = root.get("number_offset").getAsInt();
            }
            if (root.has("unnumbered")) {
                root.getAsJsonArray("unnumbered").forEach(page -> unnumbered.add(page.getAsInt() - 1));
            }
            for (JsonElement page : root.getAsJsonArray("pages")) {
                pages.add(page.getAsJsonArray());
            }
        } catch (Exception e) {
            LOG.error("Could not read lore book {}", file, e);
        }
        if (pages.isEmpty()) {
            pages.add(new JsonArray());
        }
    }

    private static int colour(JsonObject root, String key, int fallback) {
        return root.has(key) ? 0xFF000000 | Integer.parseInt(root.get(key).getAsString().substring(1), 16) : fallback;
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/" + name + ".png");
    }

    private int spreads() {
        return (single ? pages.size() : (pages.size() + 1) / 2) + (cover != null ? 1 : 0);
    }

    /** The opening shown, from 0; -1 for the cover. */
    private int opening() {
        return cover != null ? spread - 1 : spread;
    }

    /** Whether what is shown is one sheet in the middle: the cover, or a single sheet's page. */
    private boolean alone() {
        return single || opening() < 0;
    }

    /** The note's spell works only while the note is open (see Library): the server is told when it is. */
    @Override
    public void added() {
        super.added();
        tellNoteOpen(true);
    }

    @Override
    public void removed() {
        super.removed();
        tellNoteOpen(false);
    }

    private void tellNoteOpen(boolean open) {
        if (volume == com.example.shatteredislands.lore.Lore.NOTE_VOLUME && LibraryScreen.understood() < 1
                && Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new com.example.shatteredislands.lore.Library.NotePayload(open));
        }
    }

    @Override
    protected void init() {
        left = (width - BOOK_W) / 2;
        top = Math.max(2, (height - BOOK_H) / 2);
        back = addRenderableWidget(new PageButton(left + 24, top + BOOK_H - 22, false, button -> turn(-1), true));
        forward = addRenderableWidget(new PageButton(left + BOOK_W - 24 - 23, top + BOOK_H - 22, true, button -> turn(1), true));
        over = addRenderableWidget(new TurnOver());
        updateButtons();
    }

    @Override
    public void tick() {
        updateButtons();  // the note's spell may have just been done
    }

    private void turn(int by) {
        if (!mayTurn()) {
            return;
        }
        int to = Mth.clamp(spread + by, 0, spreads() - 1);
        if (to != spread) {
            spread = to;
            updateButtons();
        }
    }

    /** Where the note's paper lies in its background pictures (lore_note, lore_note_back): x from, x to, last row. */
    private static final int NOTE_LEFT = 84, NOTE_RIGHT = 235, NOTE_BOTTOM = 196;
    /** The paper's colours, front and back: the folded corner shows the other side. */
    private static final int NOTE_FRONT = 0xFFC7BA9D, NOTE_BACK = 0xFFDDCFAE;

    /**
     * "Turn over", as part of the note: a dog-eared corner of the sheet, at whichever bottom corner is not
     * torn away (the left on the front, the right on the back), with the words written beside it in the
     * note's own hand and ink. Lifts further when pointed at.
     */
    private final class TurnOver extends net.minecraft.client.gui.components.AbstractButton {
        private static final int W = 78, H = 16;

        TurnOver() {
            super(0, 0, W, H, Component.translatable("shatteredislands.note.turn_over"));
        }

        /** By the corner of the side now shown. */
        void place() {
            boolean front = spread == 0;
            setPosition(front ? left + NOTE_LEFT : left + NOTE_RIGHT + 1 - W, top + NOTE_BOTTOM + 1 - H);
        }

        @Override
        public void onPress() {
            turn(spread == 0 ? 1 : -1);
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
            sounds.play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            place();
            boolean lit = isHoveredOrFocused(), front = spread == 0;
            int size = lit ? 13 : 9;
            int cornerX = front ? left + NOTE_LEFT : left + NOTE_RIGHT, cornerY = top + NOTE_BOTTOM;
            int flap = front ? NOTE_BACK : NOTE_FRONT;
            // Row by row up from the corner: the corner folded up over the sheet (the flap, the other side of
            // the paper, its fold a little darker), and a shadow where it was.
            for (int v = 0; v < size; v++) {
                int y = cornerY - v;
                for (int u = 0; u < size; u++) {
                    int x = front ? cornerX + u : cornerX - u;
                    int colour = u < size - v ? 0x60301808 : u == size - v ? 0xFFA08A64 : flap;
                    if (v == 0 && u >= size - v) {
                        continue;
                    }
                    graphics.fill(x, y, x + 1, y + 1, colour);
                }
            }
            Component label = getMessage().copy().withStyle(style -> bookHand == null ? style
                    : style.withFont(bookHand.style().getFont()));
            int textW = font.width(label);
            int textX = front ? cornerX + size + 4 : cornerX - size - 3 - textW;
            graphics.drawString(font, label, textX, cornerY - 10, lit ? heading : ink, false);
            if (lit) {
                graphics.fill(textX, cornerY - 1, textX + textW, cornerY, (ink & 0x00FFFFFF) | 0x80000000);
            }
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** A single sheet can be turned over only once its writing can be read in full. */
    private boolean mayTurn() {
        return !single || LibraryScreen.understood() >= 1;
    }

    private void updateButtons() {
        back.visible = !single && spread > 0;
        forward.visible = !single && spread < spreads() - 1;
        over.visible = single && spreads() > 1 && mayTurn();
        over.place();
        forward.setX(left + (opening() < 0 ? 200 : BOOK_W - 24 - 23));  // on the closed book, not beside it
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) {
            back.onPress();
            return true;
        }
        if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            forward.onPress();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            int before = spread;
            turn(scrollY > 0 ? -1 : 1);
            if (spread != before) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        tooltip = null;
        hovered = ItemStack.EMPTY;
        learnHere = null;
        // The legend is written in the reader's own language: it never needs the Torn Note's spell.
        understood = volume == com.example.shatteredislands.lore.Lore.LEGEND_VOLUME ? 1 : LibraryScreen.understood();
        if (spread != lastSpread || understood < 1) {  // runes do not count as reading
            lastSpread = spread;
            spreadSince = Util.getMillis();
        }
        if (opening() < 0) {
            drawCover(graphics, mouseX, mouseY);
        } else if (single) {
            drawPage(graphics, opening(), left + (BOOK_W - PAGE_W) / 2, mouseX, mouseY);
        }
        for (int side = 0; side < 2 && !alone(); side++) {
            int index = opening() * 2 + side;
            if (index < pages.size()) {
                drawPage(graphics, index, left + PAGE_X[side], mouseX, mouseY);
            }
        }
        // Read long enough, a page that teaches teaches it.
        // The note counts as read as soon as its first page can be read, without waiting there.
        long learnAfter = volume == com.example.shatteredislands.lore.Lore.NOTE_VOLUME ? 0 : LEARN_MILLIS;
        if (learnHere != null && understood >= 1 && !asked.contains(learnHere) && (ModTab.discovered() & lessonFlag(learnHere)) == 0
                && Util.getMillis() - spreadSince >= learnAfter) {
            asked.add(learnHere);
            PacketDistributor.sendToServer(new Discovery.ReadPayload(volume, learnPage + 1));
        }
        // Kept open long enough on its last opening, the book has been read to its end (Discovery#bookDone).
        if (!single && understood >= 1 && spread == spreads() - 1 && !asked.contains("finished")
                && volume <= com.example.shatteredislands.lore.Lore.BOOKS.size()
                && (ModTab.discovered() & Discovery.bookDone(volume)) == 0 && Util.getMillis() - spreadSince > LEARN_MILLIS) {
            asked.add("finished");
            PacketDistributor.sendToServer(new Discovery.ReadPayload(volume, Discovery.FINISHED));
        }
        if (tooltip != null) {
            graphics.renderTooltip(font, tooltip, mouseX, mouseY);
        } else if (!hovered.isEmpty()) {
            graphics.renderTooltip(font, hovered, mouseX, mouseY);
        }
        drawBanner(graphics);
    }

    /** The closed book, its name on it, in the cover's own inks. */
    private void drawCover(GuiGraphics graphics, int mouseX, int mouseY) {
        int pageInk = ink, pageHeading = heading;
        ink = colour(cover, "ink", ink);
        heading = colour(cover, "heading", heading);
        Hand pageHand = bookHand;
        // A cover's name is printed or tooled, not written; unless the cover says in what hand it was tooled.
        bookHand = cover.has("hand") ? Hand.of(cover.getAsJsonObject("hand")) : null;
        drawElements(graphics, cover.getAsJsonArray("elements"), -1, left + (BOOK_W - PAGE_W) / 2, mouseX, mouseY);
        bookHand = pageHand;
        ink = pageInk;
        heading = pageHeading;
    }

    private static int lessonFlag(String what) {
        return switch (what) {
            case "ingot" -> Discovery.INGOT_READ;
            case "rite" -> Discovery.RITE_READ;
            case "multitool" -> Discovery.TOOL_READ;
            case "sword" -> Discovery.SWORD_READ;
            case "note" -> Discovery.NOTE_READ;
            default -> 0;
        };
    }

    /**
     * Something was learned (see Discovery): shown over the book when it is open, so it is not
     * lost behind it; otherwise above the hotbar as usual.
     */
    public static void learned(Component message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof LoreBookScreen screen) {
            screen.banner = message;
            screen.bannerSince = Util.getMillis();
        } else {
            minecraft.gui.setOverlayMessage(message, false);
        }
    }

    /** The message just learned, across the lower middle of the book, fading in and out. */
    private void drawBanner(GuiGraphics graphics) {
        if (banner == null) {
            return;
        }
        long age = Util.getMillis() - bannerSince;
        long shown = BANNER_MILLIS + BANNER_PER_CHAR * Math.max(0, banner.getString().length() - BANNER_SHORT);
        if (age > shown) {
            banner = null;
            return;
        }
        float alpha = Mth.clamp(Math.min(age / 250f, (shown - age) / 600f), 0, 1);
        int a = (int) (alpha * 255);
        if (a < 8) {
            return;
        }
        List<FormattedCharSequence> lines = font.split(banner, BOOK_W - 40);
        int w = lines.stream().mapToInt(font::width).max().orElse(0) + 16, h = 8 + LINE * lines.size();
        int x = (width - w) / 2, y = top + BOOK_H - 34 - h;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        graphics.fill(x, y, x + w, y + h, (int) (alpha * 0xC0) << 24 | 0x1A1208);
        graphics.fill(x, y, x + w, y + 1, a << 24 | 0xC89030);
        graphics.fill(x, y + h - 1, x + w, y + h, a << 24 | 0xC89030);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(font, lines.get(i), width / 2, y + 5 + i * LINE, a << 24 | 0xFFD060);
        }
        graphics.pose().popPose();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blit(opening() < 0 ? texture(cover.get("background").getAsString())
                : openings.getOrDefault(opening(), background), left, top, 0, 0, BOOK_W, BOOK_H, TEX_W, TEX_H);
    }

    private void drawPage(GuiGraphics graphics, int index, int x, int mouseX, int mouseY) {
        for (JsonElement element : pages.get(index)) {
            JsonObject e = element.getAsJsonObject();
            if (e.has("leaf")) {
                // What lies under the torn leaf first, then the leaf, then (below) what is written on it.
                drawPage(graphics, e.get("beneath").getAsInt() - 1, x, mouseX, mouseY);
                graphics.flush();
                graphics.blit(texture(e.get("leaf").getAsString()), x - 8, top + 8, 0, 0, LEAF_W, LEAF_H, LEAF_W, LEAF_H);
            }
        }
        drawElements(graphics, pages.get(index), index, x, mouseX, mouseY);
        if (!single && !unnumbered.contains(index)) {
            String number = String.valueOf((cover != null ? index : index + 1) + numberOffset);
            graphics.drawString(font, number, x + (PAGE_W - font.width(number)) / 2, top + BOTTOM + 1, faded, false);
        }
    }

    private void drawElements(GuiGraphics graphics, JsonArray elements, int index, int x, int mouseX, int mouseY) {
        int y = top + TOP;
        graphics.enableScissor(x - 4, top + TOP - 2, x + PAGE_W + 4, top + BOTTOM + 1);
        for (JsonElement element : elements) {
            JsonObject e = element.getAsJsonObject();
            if (!shown(e)) {
                continue;
            }
            hand = e.has("hand") ? elementHands.computeIfAbsent(e, k -> Hand.of(k.getAsJsonObject("hand"))) : bookHand;
            y = drawElement(graphics, e, index, x, y, mouseX, mouseY);
        }
        hand = null;
        graphics.disableScissor();
        if (y > top + BOTTOM) {
            LOG.warn("Lore book {} page {} runs {} px past the bottom", volume, index + 1, y - (top + BOTTOM));
        }
    }

    private static boolean shown(JsonObject e) {
        if (!e.has("only")) {
            return true;
        }
        String only = e.get("only").getAsString();
        return only.equals("create") == Refining.CREATE;
    }

    private int drawElement(GuiGraphics graphics, JsonObject e, int page, int x, int y, int mouseX, int mouseY) {
        if (e.has("gap")) {
            return y + e.get("gap").getAsInt();
        }
        if (e.has("learn")) {
            learnHere = e.get("learn").getAsString();
            learnPage = page;
            return y;
        }
        if (e.has("title")) {
            Component title = written(Component.translatable(e.get("title").getAsString()));
            graphics.pose().pushPose();
            graphics.pose().translate(x + PAGE_W / 2f, y, 0);
            graphics.pose().scale(1.5f, 1.5f, 1);
            int lineY = 0;
            for (FormattedCharSequence line : font.split(title, (int) (PAGE_W / 1.5f))) {
                write(graphics, line, -width(line) / 2, lineY, heading, 0, page * 131 + lineY);
                lineY += LINE;
            }
            graphics.pose().popPose();
            return y + (int) (lineY * 1.5f) + 4;
        }
        if (e.has("heading")) {
            // A heading of the writer's own: one line, with a rule under it.
            write(graphics, written(Component.translatable(e.get("heading").getAsString())).getVisualOrderText(), x, y, heading, 0, page * 131 + y - top);
            graphics.fill(x, y + 9, x + PAGE_W, y + 10, 0x40503010);
            return y + LINE + 4;
        }
        if (e.has("log")) {
            Component entry = written(Component.translatable("shatteredislands.lore.log", e.get("log").getAsString()));
            write(graphics, entry.getVisualOrderText(), x, y, heading, 0, page * 131 + y - top);
            if (e.has("day")) {
                Component day = written(Component.translatable("shatteredislands.lore.day", e.get("day").getAsString()));
                write(graphics, day.getVisualOrderText(), x + PAGE_W - width(day.getVisualOrderText()), y, faded, 0, page * 131 + 7 + y - top);
            }
            graphics.fill(x, y + 9, x + PAGE_W, y + 10, 0x40503010);
            return y + LINE + 4;
        }
        if (e.has("text")) {
            Component text = written(words(e, e.get("text").getAsString()));
            int wobble = e.has("wobble") ? e.get("wobble").getAsInt() : 0;
            boolean center = e.has("center") && e.get("center").getAsBoolean();
            int colour = wobble >= 3 ? MAD : colour(e, "ink", ink);
            int lineNumber = 0;
            int scale = e.has("scale") ? e.get("scale").getAsInt() : 1;
            if (scale > 1) {
                // Large writing: always centred.
                for (FormattedCharSequence line : font.split(text, PAGE_W / scale)) {
                    graphics.pose().pushPose();
                    graphics.pose().translate(x + PAGE_W / 2f, y, 0);
                    graphics.pose().scale(scale, scale, 1);
                    write(graphics, line, -width(line) / 2, 0, colour, wobble, page * 131 + lineNumber++ * 17);
                    graphics.pose().popPose();
                    y += LINE * scale;
                }
                return y + 3;
            }
            for (FormattedCharSequence line : font.split(text, PAGE_W)) {
                int lineX = center ? x + (PAGE_W - width(line)) / 2 : x;
                textEndX = Math.round(write(graphics, line, lineX, y, colour, wobble, page * 131 + lineNumber * 17));
                textEndY = y;
                y += LINE;
                lineNumber++;
            }
            return y + 3;
        }
        if (e.has("overlay")) {
            // A drawing over what is already on the page, at a fixed place; it takes no room.
            int w = e.get("width").getAsInt(), h = e.get("height").getAsInt();
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 50);
            // "relative": y counts from where the page has got to (so it lands on the text just
            // drawn, however many lines it took in this language), not from the page's top.
            boolean afterText = e.has("after_text") && e.get("after_text").getAsBoolean();
            int baseX = afterText ? textEndX : x;
            int baseY = afterText ? textEndY : e.has("relative") && e.get("relative").getAsBoolean() ? y : top + TOP;
            graphics.blit(texture(e.get("overlay").getAsString()), baseX + e.get("x").getAsInt(), baseY + e.get("y").getAsInt(),
                    0, 0, w, h, w, h);
            graphics.pose().popPose();
            return y;
        }
        if (e.has("image")) {
            int w = e.get("width").getAsInt(), h = e.get("height").getAsInt();
            int imageX = x + (PAGE_W - w) / 2;
            ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID,
                    "textures/gui/" + e.get("image").getAsString() + ".png");
            graphics.blit(texture, imageX, y, 0, 0, w, h, w, h);
            if (e.has("labels")) {
                for (JsonElement l : e.getAsJsonArray("labels")) {
                    JsonObject label = l.getAsJsonObject();
                    Component text = written(Component.translatable(label.get("text").getAsString()));
                    int lx = imageX + label.get("x").getAsInt(), ly = y + label.get("y").getAsInt();
                    String align = label.has("align") ? label.get("align").getAsString() : "left";
                    int width = width(text.getVisualOrderText());
                    lx -= align.equals("center") ? width / 2 : align.equals("right") ? width : 0;
                    write(graphics, text.getVisualOrderText(), lx, ly, ink, 0, page * 131 + ly - top + lx - left);
                }
            }
            y += h + 2;
            if (e.has("caption")) {
                Component caption = written(Component.translatable(e.get("caption").getAsString()))
                        .withStyle(Style.EMPTY.withItalic(hand == null));   // a hand of its own needs no italics
                for (FormattedCharSequence line : font.split(caption, PAGE_W)) {
                    write(graphics, line, x + (PAGE_W - width(line)) / 2, y, faded, 0, page * 131 + y - top);
                    y += LINE;
                }
            }
            return y + 3;
        }
        if (understood < 1 && (e.has("recipe") || e.has("grid"))) {
            return drawUnreadGrid(graphics, x, y);
        }
        if (e.has("recipe")) {
            return drawRecipe(graphics, page, x, y, mouseX, mouseY);
        }
        if (e.has("grid")) {
            return drawGrid(graphics, e, x, y, mouseX, mouseY);
        }
        return y;
    }

    /** Words in the hand of whoever is writing them (see {@link Hand}). */
    private MutableComponent written(Component text) {
        MutableComponent out = text.copy();
        return hand == null ? out : out.withStyle(style -> style.withFont(hand.style().getFont()));
    }

    /** How wide a line comes out in the hand it is written in: its letters set closer, if the hand does. */
    private int width(FormattedCharSequence line) {
        int width = font.width(line);
        if (hand == null || hand.tight() == 0) {
            return width;
        }
        int[] letters = {0};
        line.accept((position, style, codepoint) -> {
            if (!Character.isWhitespace(codepoint)) {
                letters[0]++;
            }
            return true;
        });
        return Math.round(width - hand.tight() * Math.max(0, letters[0] - 1));
    }

    /**
     * A line of the writing: plain, or glyph by glyph if the hand is unsteady, is a writer's own, or cannot all be
     * read yet. Gives where it stopped.
     */
    private float write(GuiGraphics graphics, FormattedCharSequence line, int x, int y, int colour, int wobble, int seed) {
        if (wobble == 0 && hand == null && understood >= 1) {
            return graphics.drawString(font, line, x, y, colour, false);
        }
        return drawGlyphs(graphics, line, x, y, colour, wobble, seed);
    }

    /** A number from 0 to 1 that looks random but is the same for the same n every frame. */
    private static float noise(int n, int salt) {
        int h = n * 0x9E3779B1 + salt * 0x85EBCA77;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 13;
        return (h & 0xFFFF) / 65535f;
    }

    /** Words crossed out by hand: a scribble back and forth over them, from x0 to x1 on the line at y. */
    private static void scribble(GuiGraphics graphics, float x0, float x1, int y, int colour, int seed) {
        for (int pass = 0; pass < 2; pass++) {
            for (int px = (int) x0; px < (int) x1; px++) {
                float wave = Mth.sin(px * 0.9f + seed + pass * 2.1f) * 1.4f + (noise(px, seed + pass) - 0.5f);
                int py = Math.round(y + 3.5f + pass * 1.2f + wave);
                graphics.fill(px, py, px + 1, py + 1, colour);
            }
        }
    }

    /**
     * When, in the spell's course (0 to 1), the letter at this place on the screen turns: line by line down
     * the page, each from its left end to its right; both open pages at once.
     */
    private float turnsAt(org.joml.Vector3f at) {
        int pageX = left + (alone() ? (BOOK_W - PAGE_W) / 2 : PAGE_X[at.x < left + BOOK_W / 2f ? 0 : 1]);
        float along = Mth.clamp((at.x - pageX) / PAGE_W, 0, 1);
        float down = (at.y - top - TOP + along * LINE) / (BOTTOM - TOP);
        return 0.02f + 0.92f * Mth.clamp(down, 0, 1);
    }

    /** A recipe that cannot be read yet: a rune in every slot, whatever is in it. */
    private int drawUnreadGrid(GuiGraphics graphics, int x, int y) {
        int gridX = x + (PAGE_W - (3 * SLOT_SIZE + 18 + SLOT_SIZE)) / 2;
        for (int i = 0; i < 10; i++) {
            int sx = i < 9 ? gridX + i % 3 * SLOT_SIZE : gridX + 3 * SLOT_SIZE + 18;
            int sy = i < 9 ? y + i / 3 * SLOT_SIZE : y + SLOT_SIZE;
            graphics.fill(sx, sy, sx + SLOT_SIZE - 1, sy + SLOT_SIZE - 1, SLOT);
            graphics.drawString(font, rune(i * 7 + 3, Style.EMPTY), sx + 6, sy + 5, ink, false);
        }
        return y + 3 * SLOT_SIZE + 4;
    }

    private static FormattedCharSequence rune(int n, Style style) {
        return FormattedCharSequence.forward(String.valueOf((char) ('a' + Math.floorMod(n * 0x9E3779B9 >>> 12, 26))),
                RUNES.applyTo(style));
    }

    /**
     * One line drawn glyph by glyph, each a little off the line if the hand is unsteady (wobble); those the
     * note's spell has not reached yet as runes, in the place of the letter, so the lines do not move.
     */
    private float drawGlyphs(GuiGraphics graphics, FormattedCharSequence line, int x, int y, int colour, int wobble, int seed) {
        float[] pen = {x};
        int[] i = {0};
        float[] struck = {Float.NaN};   // where the words being crossed out began
        Hand h = hand;
        line.accept((position, style, codepoint) -> {
            boolean strike = style.isStrikethrough();
            Style plain = strike ? style.withStrikethrough(false) : style;
            FormattedCharSequence glyph = FormattedCharSequence.forward(new String(Character.toChars(codepoint)), plain);
            int n = seed + i[0]++;
            float dy = Mth.sin(n * 1.7f) * 0.6f * wobble + Mth.sin(n * 0.37f) * 0.4f * wobble;
            float dx = wobble >= 2 ? Mth.sin(n * 2.3f) * 0.3f * wobble : 0;
            float scale = 1;
            int glyphColour = colour;
            if (h != null) {
                float along = Mth.clamp((pen[0] - x) / PAGE_W, 0, 1);
                dy += (noise(n, 1) - 0.5f) * 2 * h.jitter() + h.sag() * along * along - h.drift() * along;
                scale += (noise(n, 2) - 0.5f) * 2 * h.size();
                if (h.fade() > 0) {
                    int alpha = (int) (255 * (1 - h.fade() * noise(n, 3) * noise(n, 4) * 1.6f));
                    glyphColour = Mth.clamp(alpha, 60, 255) << 24 | colour & 0xFFFFFF;
                }
            }
            if (strike && Float.isNaN(struck[0])) {
                struck[0] = pen[0];
            } else if (!strike && !Float.isNaN(struck[0])) {
                scribble(graphics, struck[0], pen[0], y, colour, seed);
                struck[0] = Float.NaN;
            }
            float turns = understood >= 1 ? 0 : turnsAt(graphics.pose().last().pose().transformPosition(pen[0], y, 0, new org.joml.Vector3f()));
            graphics.pose().pushPose();
            // Each letter about where it sits on the line (7 px down), so leaning and size do not lift it off it.
            graphics.pose().translate(pen[0] + dx, y + dy + 7, 0);
            if (h != null && h.slant() != 0) {
                graphics.pose().mulPose(new org.joml.Matrix4f().m10(-h.slant()));
            }
            graphics.pose().scale(scale, scale, 1);
            if (understood >= turns) {
                graphics.drawString(font, glyph, 0, -7, understood < 1 && understood - turns < 0.05f ? TURNING : glyphColour, false);
            } else if (!Character.isWhitespace(codepoint)) {
                graphics.drawString(font, rune(n, style.withStrikethrough(false)), 0, -7, colour, false);
            }
            graphics.pose().popPose();
            pen[0] += font.width(glyph);
            if (h != null && !Character.isWhitespace(codepoint)) {
                pen[0] += -h.tight() + noise(n, 5) * h.spread();
            }
            return true;
        });
        if (!Float.isNaN(struck[0])) {
            scribble(graphics, struck[0], pen[0], y, colour, seed);
        }
        return pen[0];
    }

    /**
     * Any crafting grid: "grid", nine item ids ("" for an empty slot), and "result", an item id, or
     * "result_enchantment" for an enchanted book holding that enchantment at level 1.
     */
    private int drawGrid(GuiGraphics graphics, JsonObject e, int x, int y, int mouseX, int mouseY) {
        JsonArray grid = e.getAsJsonArray("grid");
        int width = 3 * SLOT_SIZE + 18 + SLOT_SIZE;
        int gridX = x + (PAGE_W - width) / 2;
        for (int i = 0; i < 9; i++) {
            int sx = gridX + (i % 3) * SLOT_SIZE, sy = y + (i / 3) * SLOT_SIZE;
            graphics.fill(sx, sy, sx + SLOT_SIZE - 1, sy + SLOT_SIZE - 1, SLOT);
            String id = i < grid.size() ? grid.get(i).getAsString() : "";
            if (!id.isEmpty()) {
                ItemStack stack = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
                graphics.renderItem(stack, sx + 1, sy + 1);
                if (mouseX >= sx && mouseX < sx + SLOT_SIZE - 1 && mouseY >= sy && mouseY < sy + SLOT_SIZE - 1) {
                    hovered = stack;
                }
            }
        }
        int arrowX = gridX + 3 * SLOT_SIZE + 4;
        graphics.drawString(font, "→", arrowX, y + SLOT_SIZE + 5, ink, false);
        int outX = arrowX + 14, outY = y + SLOT_SIZE;
        graphics.fill(outX, outY, outX + SLOT_SIZE - 1, outY + SLOT_SIZE - 1, SLOT);
        ItemStack result = ItemStack.EMPTY;
        if (e.has("result")) {
            result = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.get("result").getAsString())));
        } else if (e.has("result_enchantment") && Minecraft.getInstance().level != null) {
            var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENCHANTMENT,
                    ResourceLocation.parse(e.get("result_enchantment").getAsString()));
            var holder = Minecraft.getInstance().level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolder(key);
            if (holder.isPresent()) {
                result = net.minecraft.world.item.EnchantedBookItem.createForEnchantment(
                        new net.minecraft.world.item.enchantment.EnchantmentInstance(holder.get(), 1));
            }
        }
        if (!result.isEmpty()) {
            graphics.renderItem(result, outX + 1, outY + 1);
            if (mouseX >= outX && mouseX < outX + SLOT_SIZE - 1 && mouseY >= outY && mouseY < outY + SLOT_SIZE - 1) {
                hovered = result;
            }
        }
        return y + 3 * SLOT_SIZE + 4;
    }

    /**
     * The wings' recipe: struts in the corners, membranes above and below the heart in the middle, ingots at the
     * sides, the wings after the arrow.
     */
    private int drawRecipe(GuiGraphics graphics, int page, int x, int y, int mouseX, int mouseY) {
        int known = ModTab.discovered();
        ItemStack strut = new ItemStack(Wings.SOLARIUM_STRUT.get()), heart = new ItemStack(Wings.SUNHEART.get());
        ItemStack ingot = new ItemStack(Solarium.SOLARIUM_INGOT.get()), wings = new ItemStack(Wings.SOLARIUM_WINGS.get());
        ItemStack membrane = new ItemStack(net.minecraft.world.item.Items.PHANTOM_MEMBRANE);
        boolean strutKnown = (known & Discovery.STRUT) != 0, heartKnown = (known & Discovery.HEART) != 0;
        boolean membraneKnown = (known & Discovery.MEMBRANE) != 0;
        ItemStack[][] grid = {
                {strut, membrane, strut},
                {ingot, heart, ingot},
                {strut, membrane, strut}};
        int width = 3 * SLOT_SIZE + 18 + SLOT_SIZE;
        int gridX = x + (PAGE_W - width) / 2;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int sx = gridX + col * SLOT_SIZE, sy = y + row * SLOT_SIZE;
                graphics.fill(sx, sy, sx + SLOT_SIZE - 1, sy + SLOT_SIZE - 1, SLOT);
                ItemStack stack = grid[row][col];
                if (stack.isEmpty()) {
                    continue;
                }
                boolean mystery = stack.is(Wings.SOLARIUM_STRUT.get()) && !strutKnown || stack.is(Wings.SUNHEART.get()) && !heartKnown
                        || stack.is(net.minecraft.world.item.Items.PHANTOM_MEMBRANE) && !membraneKnown;
                boolean over = mouseX >= sx && mouseX < sx + SLOT_SIZE - 1 && mouseY >= sy && mouseY < sy + SLOT_SIZE - 1;
                if (mystery) {
                    // Blacked out, but its kind shows: a gem or an ingot, by its c: tags.
                    String kind = stack.is(Tags.Items.GEMS) ? "gem" : stack.is(Tags.Items.INGOTS) ? "ingot" : null;
                    if (kind != null) {
                        graphics.blit(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID,
                                "textures/gui/unknown_" + kind + ".png"), sx + 1, sy + 1, 0, 0, 16, 16, 16, 16);
                    } else {
                        graphics.fill(sx + 1, sy + 1, sx + SLOT_SIZE - 2, sy + SLOT_SIZE - 2, 0x806A3AA0);
                    }
                    graphics.drawString(font, "?", sx + 6, sy + 5, 0xFFE8D8FF, true);
                    if (over) {
                        tooltip = Component.translatable(stack.is(net.minecraft.world.item.Items.PHANTOM_MEMBRANE)
                                ? "shatteredislands.wings.unknown_membrane"
                                : kind == null ? "shatteredislands.wings.unknown_part" : "shatteredislands.wings.unknown_" + kind);
                    }
                } else {
                    graphics.renderItem(stack, sx + 1, sy + 1);
                    if (over) {
                        hovered = stack;
                    }
                }
            }
        }
        int arrowX = gridX + 3 * SLOT_SIZE + 4;
        graphics.drawString(font, "→", arrowX, y + SLOT_SIZE + 5, ink, false);
        int outX = arrowX + 14, outY = y + SLOT_SIZE;
        graphics.fill(outX, outY, outX + SLOT_SIZE - 1, outY + SLOT_SIZE - 1, SLOT);
        graphics.renderItem(wings, outX + 1, outY + 1);
        if (mouseX >= outX && mouseX < outX + SLOT_SIZE - 1 && mouseY >= outY && mouseY < outY + SLOT_SIZE - 1) {
            hovered = wings;
        }
        // Read long enough, it teaches the recipe.
        if (!sent && (known & Discovery.WINGS) == 0 && Util.getMillis() - spreadSince > LEARN_MILLIS) {
            sent = true;
            PacketDistributor.sendToServer(new Discovery.ReadPayload(volume, page + 1));
        }
        return y + 3 * SLOT_SIZE + 4;
    }
}
