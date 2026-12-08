package com.example.shatteredislands.client;

import com.example.shatteredislands.ModTab;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.mixin.client.CreativeModeTabsAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The mod's creative tab on the client: lays its items out in sections, each starting on a new
 * row under a banner row (like Create Aeronautics' tab), draws the banners, and shows or hides the
 * tab and the mod's items (also in JEI and EMI) when the server says whether the player has been to
 * the Shattered Islands (see Discovery). Banner pictures: textures/gui/tab_banner/{section}.png,
 * 162x18 (tools/make_tab_banners.py).
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class TabSections {
    private static final int COLUMNS = 9, VISIBLE_ROWS = 5;
    private static final int BANNER_WIDTH = 162, BANNER_HEIGHT = 18;

    /** Banners of the current layout: {row in the item grid, section index}. */
    private static final List<int[]> banners = new ArrayList<>();
    private static boolean active;
    private static int currentRow;

    private TabSections() {}

    // ---- Visibility ----

    public static void setDiscovery(int flags) {
        if (flags == ModTab.discovered()) {
            return;
        }
        ModTab.setDiscovered(flags);
        rebuildTabs();
        if (ModList.get().isLoaded("jei")) {
            com.example.shatteredislands.compat.JeiCompat.update();
        }
        if (ModList.get().isLoaded("emi")) {
            com.example.shatteredislands.compat.EmiCompat.update();
        }
    }

    /** Builds the creative tabs again (also the search tab), as the game does when they change. */
    private static void rebuildTabs() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;  // they are built when the inventory is first opened
        }
        CreativeModeTabsAccessor.shatteredislands$setCachedParameters(null);
        CreativeModeTabs.tryRebuildTabContents(player.connection.enabledFeatures(),
                minecraft.options.operatorItemsTab().get() && player.canUseGameMasterBlocks(),
                player.level().registryAccess());
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ModTab.setDiscovered(0);
    }

    // ---- Layout ----

    /** After the creative screen picks a tab: spaces out the mod tab's items into sections. */
    public static void tabSelected(CreativeModeInventoryScreen screen, CreativeModeTab tab) {
        banners.clear();
        active = tab == ModTab.TAB.get();
        if (!active) {
            return;
        }
        CreativeModeInventoryScreen.ItemPickerMenu menu = screen.getMenu();
        List<ItemStack> items = new ArrayList<>(menu.items);
        menu.items.clear();
        for (int section = 0; section < ModTab.SECTIONS.size(); section++) {
            List<ItemStack> in = new ArrayList<>();
            for (ItemStack stack : items) {
                if (ModTab.sectionOf(stack.getItem()) == section) {
                    in.add(stack);
                }
            }
            if (in.isEmpty()) {
                continue;
            }
            banners.add(new int[]{menu.items.size() / COLUMNS, section});
            pad(menu.items, COLUMNS);
            menu.items.addAll(in);
            pad(menu.items, 0);
        }
        menu.scrollTo(0);
    }

    /** Fills the last row with empty slots, then adds {@code extra} more. */
    private static void pad(List<ItemStack> items, int extra) {
        while (items.size() % COLUMNS != 0) {
            items.add(ItemStack.EMPTY);
        }
        for (int i = 0; i < extra; i++) {
            items.add(ItemStack.EMPTY);
        }
    }

    public static void scrolledTo(int row) {
        currentRow = row;
    }

    // ---- Banners ----

    @SubscribeEvent
    static void onForeground(ContainerScreenEvent.Render.Foreground event) {
        if (!active || !(event.getContainerScreen() instanceof CreativeModeInventoryScreen)) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        var font = Minecraft.getInstance().font;
        for (int[] banner : banners) {
            int row = banner[0] - currentRow;
            if (row < 0 || row >= VISIBLE_ROWS) {
                continue;
            }
            ModTab.Section section = ModTab.SECTIONS.get(banner[1]);
            int x = 8, y = 17 + row * 18;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            graphics.blit(texture(section), x, y, 0, 0, BANNER_WIDTH, BANNER_HEIGHT, BANNER_WIDTH, BANNER_HEIGHT);
            graphics.drawString(font, section.title(), x + 6, y + 5, 0xFFFFFF, true);
            graphics.pose().popPose();
        }
    }

    private static ResourceLocation texture(ModTab.Section section) {
        return ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/tab_banner/" + section.id() + ".png");
    }
}
