package com.example.shatteredislands.client.lore;

import com.example.shatteredislands.lore.Library;
import com.example.shatteredislands.lore.Lore;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The server's shared library (see Library): every book anyone on the server has found, to open
 * from here. Reached by the book button in the inventory, shown once there is something in it.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public class LibraryScreen extends Screen {
    private static final Set<Integer> FOUND = new TreeSet<>();
    private static final int WIDTH = 176, ROW = 22;
    private final Screen parent;

    /** The note's spell as the server last told it: how long it had worked, whether it is working, and when we heard. */
    private static int spell;
    private static boolean working;
    private static long heardAt;

    /** How far the note's spell has come (see Library), 0 to 1: how much of the books can be read. */
    static float understood() {
        Minecraft minecraft = Minecraft.getInstance();
        if (spell >= Library.SPELL_TICKS) {
            return 1;
        }
        float worked = spell;
        if (working && minecraft.level != null) {
            worked += Math.max(0, minecraft.level.getGameTime() - heardAt) + minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        }
        // Only the server says when it is done: the last moment waits for its word.
        return Math.clamp((worked - Library.WAIT_TICKS) / Library.TURN_TICKS, 0, 0.999f);
    }

    /** The volumes in the library, and how the note's spell stands, from the server. */
    public static void set(Library.Payload payload) {
        spell = payload.spell();
        working = payload.working();
        heardAt = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        FOUND.clear();
        FOUND.addAll(payload.volumes());
    }

    /** The shelf (textures/gui/library.png, drawn by tools/make_lore_book.py: the same numbers there). */
    private static final ResourceLocation SHEET = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/library.png");
    private static final int CABINET_W = 150, CABINET_H = 124, SHELF_Y = 104;
    /** Each book's spine (width, height), and where it stands on the shelf (from the cabinet's left). */
    private static final int[][] SPINES = {{20, 70, 36}, {18, 62, 62}, {14, 52, 86}, {22, 72, 108}};
    /** The legend (lore/Legend), when anyone has had it: its spine, drawn here, at the shelf's left end. */
    private static final int LEGEND_W = 16, LEGEND_H = 60, LEGEND_X = 14;
    private static ItemStack legend = ItemStack.EMPTY;

    /** The legend as written, from the server (empty until anyone has had it). */
    public static void setLegend(ItemStack book) {
        legend = book;
    }

    @SubscribeEvent
    static void onLoggingOut(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        legend = ItemStack.EMPTY;  // another world has its own (or none)
    }
    private static final int NOTE_U = 100, NOTE_V = 128, NOTE_W = 32, NOTE_H = 48;
    /** Where the note's cell sits on the cabinet's side, and the pin through its corner within it (NOTE_PIN there). */
    private static final int NOTE_X = CABINET_W - 8, NOTE_Y = 8, PIN_X = 6, PIN_Y = 4;
    /** The pin's head, as tools/make_lore_book.py's pin() draws it: rows of colours, 0 for none. */
    private static final int[][] PIN = {
            {0, 0xFFD6AC54, 0xFFD6AC54, 0},
            {0xFFD6AC54, 0xFFFCE6A0, 0xFFC4963E, 0xFF8C6224},
            {0xFFC4963E, 0xFFC4963E, 0xFF8C6224, 0xFF4E3414},
            {0, 0xFF4E3414, 0xFF4E3414, 0}};

    private LibraryScreen(Screen parent) {
        super(Component.translatable("shatteredislands.library.title"));
        this.parent = parent;
    }

    /** The note (volume 0), then the four books. */
    private static ItemStack stack(int volume) {
        return (volume == Lore.NOTE_VOLUME ? Lore.NOTE.get() : Lore.BOOKS.get(volume - 1).get()).getDefaultInstance();
    }

    private int cabinetX() {
        return (width - CABINET_W - 20) / 2;
    }

    private int cabinetY() {
        return (height - CABINET_H) / 2 + 6;
    }

    @Override
    protected void init() {
        int cx = cabinetX(), cy = cabinetY();
        for (int volume = 1; volume <= Lore.BOOKS.size(); volume++) {
            int[] spine = SPINES[volume - 1];
            addRenderableWidget(new Volume(volume, cx + spine[2], cy + SHELF_Y - spine[1], spine[0], spine[1],
                    24 * (volume - 1) + (24 - spine[0]) / 2, 128 + 80 - spine[1]));
        }
        if (!legend.isEmpty()) {
            addRenderableWidget(new LegendVolume(cx + LEGEND_X, cy + SHELF_Y - LEGEND_H));
        }
        // The note is pinned by its corner to the cabinet's side.
        addRenderableWidget(new Volume(Lore.NOTE_VOLUME, cx + NOTE_X, cy + NOTE_Y, NOTE_W, NOTE_H, NOTE_U, NOTE_V));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, cabinetX() + CABINET_W / 2, cabinetY() - 14, 0xFFE8D7A8);
        for (var child : children()) {
            if ((child instanceof Volume || child instanceof LegendVolume) && ((AbstractButton) child).isHovered()) {
                graphics.renderTooltip(font, ((AbstractButton) child).getMessage(), mouseX, mouseY);
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blit(SHEET, cabinetX(), cabinetY(), 0, 0, CABINET_W, CABINET_H, 256, 256);
        if (!FOUND.contains(Lore.NOTE_VOLUME)) {
            // Only the pin it will hang on.
            int px = cabinetX() + NOTE_X + PIN_X - 1, py = cabinetY() + NOTE_Y + PIN_Y - 1;
            graphics.fill(px + 2, py + 4, px + 4, py + 5, 0x78140C06);
            graphics.fill(px + 4, py + 2, px + 5, py + 5, 0x78140C06);
            for (int y = 0; y < PIN.length; y++) {
                for (int x = 0; x < PIN[y].length; x++) {
                    if (PIN[y][x] != 0) {
                        graphics.fill(px + x, py + y, px + x + 1, py + y + 1, PIN[y][x]);
                    }
                }
            }
        }
    }

    /** The inventory key goes back to the inventory, as Escape does. */
    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * A book on the shelf, or the note on its pin: found, it is drawn there, lifts a little when pointed at, and
     * opens; not found, a clean patch in the dust shows where it will stand.
     */
    private final class Volume extends AbstractButton {
        private final int volume, u, v;

        Volume(int volume, int x, int y, int width, int height, int u, int v) {
            super(x, y, width, height, FOUND.contains(volume) ? stack(volume).getHoverName()
                    : Component.translatable("shatteredislands.library.unknown").withStyle(ChatFormatting.DARK_GRAY));
            this.volume = volume;
            this.u = u;
            this.v = v;
            active = FOUND.contains(volume);
        }

        @Override
        public void onPress() {
            LoreBookScreen.open(volume);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!active) {
                if (volume != Lore.NOTE_VOLUME) {
                    graphics.fill(getX(), getY() + height - 1, getX() + width, getY() + height, 0x30F0E0C0);
                    graphics.fill(getX(), getY() + height - 8, getX() + 1, getY() + height, 0x18F0E0C0);
                    graphics.fill(getX() + width - 1, getY() + height - 8, getX() + width, getY() + height, 0x18F0E0C0);
                }
                return;
            }
            int lift = isHoveredOrFocused() ? 4 : 0;
            graphics.blit(SHEET, getX(), getY() - lift, u, v, width, height, 256, 256);
            if (lift > 0 && volume != Lore.NOTE_VOLUME) {
                graphics.fill(getX(), getY() + height - lift, getX() + width, getY() + height, 0x60000000);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /**
     * The legend on the shelf: a worn leather spine with gilt bands, drawn rather than from the sheet (its
     * pictures are the four books'). Lifts when pointed at, like the others, and opens as a book.
     */
    private final class LegendVolume extends AbstractButton {
        LegendVolume(int x, int y) {
            super(x, y, LEGEND_W, LEGEND_H, legend.getHoverName());
        }

        @Override
        public void onPress() {
            LoreBookScreen.open(Lore.LEGEND_VOLUME, legend);
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
            sounds.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, 1));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int lift = isHoveredOrFocused() ? 4 : 0;
            int x = getX(), y = getY() - lift, r = x + width, b = y + height;
            graphics.fill(x, y, r, b, 0xFF1E1A26);                 // outline
            graphics.fill(x + 1, y + 1, r - 1, b - 1, 0xFF3E3450);  // leather
            graphics.fill(x + 1, y + 1, x + 3, b - 1, 0xFF54486A);  // lit edge
            graphics.fill(r - 3, y + 1, r - 1, b - 1, 0xFF2C2438);  // shaded edge
            for (int band : new int[]{5, 9, height - 10, height - 6}) {   // gilt bands
                graphics.fill(x + 1, y + band, r - 1, y + band + 1, 0xFFC89A40);
            }
            // A little gilt moon between the bands, and wear along the foot.
            int cx = x + width / 2, cy = y + height / 2 - 4;
            graphics.fill(cx - 2, cy - 3, cx + 1, cy + 4, 0xFFD8B060);
            graphics.fill(cx - 1, cy - 2, cx + 2, cy + 3, 0xFF3E3450);
            graphics.fill(x + 3, b - 3, r - 3, b - 2, 0xFF5A4E70);
            if (lift > 0) {
                graphics.fill(x, b, r, b + lift, 0x60000000);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** The inventory button's little spines: x, height, width, colour, for each book. */
    private static final int[][] ICON_SPINES = {{4, 11, 3, 0xFF485040}, {7, 9, 3, 0xFFE2D2A8}, {10, 7, 2, 0xFF604A36},
            {12, 12, 3, 0xFF6C6256}};
    /** The legend's little spine, at the shelf's left end as in the cabinet: x, height, width, and its gilt band. */
    private static final int[] ICON_LEGEND = {2, 10, 2, 0xFF3E3450};

    /** The book button in the inventory, a little shelf showing what has been found, next to the recipe book's. */
    private static final class OpenButton extends AbstractButton {
        private final InventoryScreen screen;

        OpenButton(InventoryScreen screen) {
            super(0, 0, 20, 18, Component.translatable("shatteredislands.library.title"));
            this.screen = screen;
            place();
        }

        /** Where it may sit, relative to the inventory's corner, most wanted first. */
        private static final int[][] SPOTS = {
                {126, 61},                                      // by the recipe book's button
                {178, 61}, {178, 81}, {178, 101}, {178, 121},   // outside the right edge, going down
                {178, 41}, {178, 21}, {178, 1},                 // and up
                {-22, 61}, {-22, 81}, {-22, 41},                // outside the left edge
                {126, -20}, {104, -20}, {148, -20}};            // above the top

        /**
         * The recipe book moves the inventory sideways when it opens: follow it. Other mods put buttons in
         * the inventory too: take the first spot none of them covers (checked every frame, as they move too).
         */
        void place() {
            int left = screen.getGuiLeft(), top = screen.getGuiTop();
            List<int[]> taken = IpnButtons.bounds();
            for (int[] spot : SPOTS) {
                int x = left + spot[0], y = top + spot[1];
                if (x >= 0 && y >= 0 && x + width <= screen.width && y + height <= screen.height && isFree(x, y, taken)) {
                    setPosition(x, y);
                    return;
                }
            }
            setPosition(left + SPOTS[0][0], top + SPOTS[0][1]);  // nowhere free: the usual spot
        }

        private boolean isFree(int x, int y, List<int[]> taken) {
            for (var child : screen.children()) {
                if (child != this && child instanceof net.minecraft.client.gui.components.AbstractWidget other && other.visible
                        && overlaps(x, y, other.getX(), other.getY(), other.getWidth(), other.getHeight())) {
                    return false;
                }
            }
            for (int[] r : taken) {
                if (overlaps(x, y, r[0], r[1], r[2], r[3])) {
                    return false;
                }
            }
            return true;
        }

        private boolean overlaps(int x, int y, int ox, int oy, int ow, int oh) {
            return x < ox + ow && ox < x + width && y < oy + oh && oy < y + height;
        }

        /** How far the backing reaches round the button, and how far over the inventory's edge it runs. */
        private static final int PAD = 4, JOIN = 5;
        /** The shelf's own woods: a dark outline, the board, its lit and shaded edges, the grain, a nail. */
        private static final int WOOD_EDGE = 0xFF24160C, WOOD = 0xFF7A5430, WOOD_LIGHT = 0xFF9C7044,
                WOOD_SHADE = 0xFF4A3018, GRAIN = 0xFF664424, NAIL = 0xFFB0A898, NAIL_SHADE = 0xFF5A544C;

        /**
         * Outside the inventory, a wooden board behind the button, in the shelf's woods, nailed over the
         * inventory's edge, so the button is held up by it rather than floating beside it. Nothing inside.
         */
        private void drawBacking(GuiGraphics graphics, int x, int y) {
            int left = screen.getGuiLeft(), top = screen.getGuiTop();
            int right = left + screen.getXSize();
            int x0 = x - PAD, y0 = y - PAD, x1 = x + width + PAD, y1 = y + height + PAD;
            boolean east = x >= right, west = x + width <= left, north = y + height <= top;
            if (!east && !west && !north) {
                return;
            }
            // Reach back over the inventory's edge.
            if (east) {
                x0 = right - JOIN;
            } else if (west) {
                x1 = left + JOIN;
            } else {
                y1 = top + JOIN;
            }
            // The board: outline with its corners cut, lit top and left, shaded bottom and right.
            graphics.fill(x0 + 1, y0, x1 - 1, y1, WOOD_EDGE);
            graphics.fill(x0, y0 + 1, x1, y1 - 1, WOOD_EDGE);
            graphics.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, WOOD);
            // Grain along its length (across if it hangs from the top), broken here and there.
            if (north) {
                for (int gx = x0 + 4; gx < x1 - 2; gx += 4) {
                    int gap = y0 + 3 + Math.floorMod(gx * 7, Math.max(1, y1 - y0 - 6));
                    graphics.fill(gx, y0 + 2, gx + 1, gap, GRAIN);
                    graphics.fill(gx, gap + 2, gx + 1, y1 - 2, GRAIN);
                }
            } else {
                for (int gy = y0 + 4; gy < y1 - 2; gy += 4) {
                    int gap = x0 + 3 + Math.floorMod(gy * 7, Math.max(1, x1 - x0 - 6));
                    graphics.fill(x0 + 2, gy, gap, gy + 1, GRAIN);
                    graphics.fill(gap + 2, gy, x1 - 2, gy + 1, GRAIN);
                }
            }
            graphics.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, WOOD_LIGHT);
            graphics.fill(x0 + 1, y0 + 1, x0 + 2, y1 - 1, WOOD_LIGHT);
            graphics.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, WOOD_SHADE);
            graphics.fill(x1 - 2, y0 + 1, x1 - 1, y1 - 1, WOOD_SHADE);
            // Two nails where it lies over the inventory.
            if (east) {
                nail(graphics, x0 + 2, y0 + 3);
                nail(graphics, x0 + 2, y1 - 5);
            } else if (west) {
                nail(graphics, x1 - 4, y0 + 3);
                nail(graphics, x1 - 4, y1 - 5);
            } else {
                nail(graphics, x0 + 3, y1 - 4);
                nail(graphics, x1 - 5, y1 - 4);
            }
        }

        private static void nail(GuiGraphics graphics, int x, int y) {
            graphics.fill(x, y, x + 2, y + 2, NAIL_SHADE);
            graphics.fill(x, y, x + 1, y + 1, NAIL);
        }

        @Override
        public void onPress() {
            Minecraft.getInstance().setScreen(new LibraryScreen(screen));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            place();
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("shatteredislands.library.button")
                    .append("\n").append(Component.translatable("shatteredislands.library.count",
                            FOUND.size() + (legend.isEmpty() ? 0 : 1), Lore.BOOKS.size() + 1 + (legend.isEmpty() ? 0 : 1))
                            .withStyle(ChatFormatting.GRAY))));
            int x = getX(), y = getY();
            drawBacking(graphics, x, y);
            // A little shelf: its sides, its board, and a spine for each found, the note pinned at its end.
            graphics.fill(x, y, x + 20, y + 18, isHoveredOrFocused() ? 0xFF6E4A2A : 0xFF4A3018);
            graphics.fill(x + 1, y + 1, x + 19, y + 15, 0xFF24160C);
            graphics.fill(x, y + 15, x + 20, y + 18, 0xFF8C6238);
            for (int i = 0; i < ICON_SPINES.length; i++) {
                int[] s = ICON_SPINES[i];
                if (FOUND.contains(i + 1)) {
                    graphics.fill(x + s[0], y + 15 - s[1], x + s[0] + s[2], y + 15, s[3]);
                    graphics.fill(x + s[0], y + 15 - s[1], x + s[0] + s[2], y + 16 - s[1], 0x40FFFFFF);
                }
            }
            if (!legend.isEmpty()) {
                int[] s = ICON_LEGEND;
                graphics.fill(x + s[0], y + 15 - s[1], x + s[0] + s[2], y + 15, s[3]);
                graphics.fill(x + s[0], y + 15 - s[1] + 2, x + s[0] + s[2], y + 16 - s[1] + 2, 0xFFC89A40);
                graphics.fill(x + s[0], y + 12, x + s[0] + s[2], y + 13, 0xFFC89A40);
            }
            if (FOUND.contains(Lore.NOTE_VOLUME)) {
                graphics.fill(x + 15, y + 3, x + 19, y + 8, 0xFFE4D6B4);
                graphics.fill(x + 15, y + 7, x + 19, y + 8, 0xFFB8A27C);
            }
            if (isHoveredOrFocused()) {
                graphics.fill(x, y, x + 20, y + 18, 0x30FFE8B0);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /**
     * Inventory Profiles Next draws its buttons (sort, sort in columns and rows, move...) itself, not as the
     * screen's widgets, so they are looked up in its own list, by reflection so it need not be installed:
     * {x, y, width, height} on screen of each one showing. Nothing if it is missing or has changed.
     */
    private static final class IpnButtons {
        private static final int MAX_SIZE = 40;  // bigger than any button: a holder of buttons, not one
        private static boolean failed = !net.neoforged.fml.ModList.get().isLoaded("inventoryprofilesnext");
        private static Object handler;
        private static java.lang.reflect.Method currentWidgets, visible, children, screenX, screenY, widgetWidth, widgetHeight;

        static List<int[]> bounds() {
            List<int[]> out = new java.util.ArrayList<>();
            if (failed) {
                return out;
            }
            try {
                if (handler == null) {
                    Class<?> handlerClass = Class.forName("org.anti_ad.mc.ipnext.gui.inject.ContainerScreenEventHandler");
                    handler = handlerClass.getField("INSTANCE").get(null);
                    currentWidgets = handlerClass.getMethod("getCurrentWidgets");
                    Class<?> widget = Class.forName("org.anti_ad.mc.common.gui.widgets.Widget");
                    visible = widget.getMethod("getVisible");
                    children = widget.getMethod("getChildren");
                    screenX = widget.getMethod("getScreenX");
                    screenY = widget.getMethod("getScreenY");
                    widgetWidth = widget.getMethod("getWidth");
                    widgetHeight = widget.getMethod("getHeight");
                }
                Object roots = currentWidgets.invoke(handler);
                if (roots instanceof List<?> list) {
                    for (Object root : list) {
                        collect(root, out);
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                failed = true;  // not as expected: carry on without
                out.clear();
            }
            return out;
        }

        private static void collect(Object widget, List<int[]> out) throws ReflectiveOperationException {
            if (!(Boolean) visible.invoke(widget)) {
                return;
            }
            List<?> inner = (List<?>) children.invoke(widget);
            if (inner.isEmpty()) {
                int w = (Integer) widgetWidth.invoke(widget), h = (Integer) widgetHeight.invoke(widget);
                if (w > 0 && h > 0 && w <= MAX_SIZE && h <= MAX_SIZE) {
                    out.add(new int[]{(Integer) screenX.invoke(widget), (Integer) screenY.invoke(widget), w, h});
                }
                return;
            }
            for (Object child : inner) {
                collect(child, out);
            }
        }
    }

    @SubscribeEvent
    static void onInventory(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen inventory && (!FOUND.isEmpty() || !legend.isEmpty())) {
            event.addListener(new OpenButton(inventory));
        }
    }
}
