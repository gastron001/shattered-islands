package com.example.shatteredislands.client.lore;

import com.example.shatteredislands.lore.Library;
import com.example.shatteredislands.lore.Lore;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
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
    private static final int[][] SPINES = {{20, 70, 18}, {18, 62, 46}, {14, 52, 74}, {22, 72, 100}};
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
        // The note is pinned by its corner to the cabinet's side.
        addRenderableWidget(new Volume(Lore.NOTE_VOLUME, cx + NOTE_X, cy + NOTE_Y, NOTE_W, NOTE_H, NOTE_U, NOTE_V));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, cabinetX() + CABINET_W / 2, cabinetY() - 14, 0xFFE8D7A8);
        for (var child : children()) {
            if (child instanceof Volume volume && volume.isHovered()) {
                graphics.renderTooltip(font, volume.getMessage(), mouseX, mouseY);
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

    /** The inventory button's little spines: x, height, width, colour, for each book. */
    private static final int[][] ICON_SPINES = {{2, 11, 3, 0xFF485040}, {5, 9, 3, 0xFFE2D2A8}, {8, 7, 2, 0xFF604A36},
            {10, 12, 3, 0xFF6C6256}};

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
            for (int[] spot : SPOTS) {
                int x = left + spot[0], y = top + spot[1];
                if (x >= 0 && y >= 0 && x + width <= screen.width && y + height <= screen.height && isFree(x, y)) {
                    setPosition(x, y);
                    return;
                }
            }
            setPosition(left + SPOTS[0][0], top + SPOTS[0][1]);  // nowhere free: the usual spot
        }

        private boolean isFree(int x, int y) {
            for (var child : screen.children()) {
                if (child != this && child instanceof net.minecraft.client.gui.components.AbstractWidget other && other.visible
                        && x < other.getX() + other.getWidth() && other.getX() < x + width
                        && y < other.getY() + other.getHeight() && other.getY() < y + height) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public void onPress() {
            Minecraft.getInstance().setScreen(new LibraryScreen(screen));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            place();
            setTooltip(Tooltip.create(Component.translatable("shatteredislands.library.button")
                    .append("\n").append(Component.translatable("shatteredislands.library.count", FOUND.size(), Lore.BOOKS.size() + 1)
                            .withStyle(ChatFormatting.GRAY))));
            int x = getX(), y = getY();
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

    @SubscribeEvent
    static void onInventory(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen inventory && !FOUND.isEmpty()) {
            event.addListener(new OpenButton(inventory));
        }
    }
}
