package com.example.shatteredislands.compat;

import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.wings.SoaringRite;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;

import java.util.ArrayList;
import java.util.List;

/**
 * The Soaring rite (see SoaringRite) as recipes for EMI and JEI: what lies on the table, what it
 * becomes, and the four offerings on the pedestals. One for each level it can make. Both draw it
 * the same way, like an altar in a circle: the table large in the middle with the book over it,
 * the offerings on a ring of runes around it, light running in. Under it, what the enchantment is
 * for: the wings and the Solarium Sword, each once the player has found it (one set of pages for
 * each of the four cases; the viewers show only the set that fits, see {@link #known}).
 */
final class RiteRecipes {
    /** One rite: the book laid on the table, the book it becomes, and what that is for (as far as known). */
    record Rite(ItemStack in, ItemStack out, int level, List<ItemStack> usedOn) {}

    /** Which of the things Soaring is for the player has found: 1 the wings, 2 the sword. */
    static int known() {
        return (com.example.shatteredislands.ModTab.knows(com.example.shatteredislands.lore.Discovery.WINGS) ? 1 : 0)
                | (com.example.shatteredislands.ModTab.swordKnown() ? 2 : 0);
    }

    /** The row under the circle: "Used on:", then a slot for each thing. */
    static final int USED_Y = 104;

    static net.minecraft.network.chat.Component usedOnLabel() {
        return net.minecraft.network.chat.Component.translatable("shatteredislands.rite.used_on");
    }

    /** Left edge of the i-th "used on" slot, after the label. */
    static int usedOnX(int i) {
        return net.minecraft.client.Minecraft.getInstance().font.width(usedOnLabel()) + 6 + i * 20;
    }

    static void drawUsedOn(net.minecraft.client.gui.GuiGraphics graphics, Rite rite) {
        if (!rite.usedOn().isEmpty()) {
            graphics.drawString(net.minecraft.client.Minecraft.getInstance().font, usedOnLabel(), 0, USED_Y + 5, 0xFF404040, false);
        }
    }

    /** Page layout shared by JEI and EMI: the rune circle at 0,0 (100x100), and where things sit on it. */
    static final ResourceLocation CIRCLE = ResourceLocation.fromNamespaceAndPath(
            com.example.shatteredislands.ShatteredIslands.MOD_ID, "textures/gui/rite_circle.png");
    static final int WIDTH = 160, HEIGHT = 124;
    /** Top-left of each offering's slot: north, east, south, west, on the circle's diamonds. */
    static final int[][] OFFERING_SLOTS = {{41, 5}, {77, 41}, {41, 77}, {5, 41}};
    /** The book's slot, just over the table, and where the table is drawn (at twice size). */
    static final int BOOK_X = 41, BOOK_Y = 26, TABLE_X = 34, TABLE_Y = 40;
    static final int ARROW_X = 106, ARROW_Y = 42, OUT_X = 134, OUT_Y = 41, SUN_X = 128, INFO_X = 150;

    /** The enchanting table, large, in the middle of the circle. */
    static void drawTable(net.minecraft.client.gui.GuiGraphics graphics) {
        graphics.pose().pushPose();
        graphics.pose().translate(TABLE_X, TABLE_Y, 0);
        graphics.pose().scale(2, 2, 1);
        graphics.renderItem(new ItemStack(Items.ENCHANTING_TABLE), 0, 0);
        graphics.pose().popPose();
    }

    /** Where the pedestals' distance is shown: a measuring bar, "1-3 blocks" and "all the same", under the result. */
    static final int DISTANCE_X = 104, DISTANCE_Y = 74, DISTANCE_W = 52;

    /** How far the pedestals stand from the table, shown on the page, not only in a tooltip. */
    static void drawDistance(net.minecraft.client.gui.GuiGraphics graphics) {
        int x0 = DISTANCE_X + 4, x1 = DISTANCE_X + DISTANCE_W - 4, y = DISTANCE_Y;
        int colour = 0xFF404040;
        graphics.fill(x0, y, x1, y + 1, colour);
        graphics.fill(x0, y - 2, x0 + 1, y + 3, colour);
        graphics.fill(x1 - 1, y - 2, x1, y + 3, colour);
        var font = net.minecraft.client.Minecraft.getInstance().font;
        net.minecraft.network.chat.Component text = net.minecraft.network.chat.Component.translatable("shatteredislands.rite.distance");
        graphics.drawString(font, text, DISTANCE_X + (DISTANCE_W - font.width(text)) / 2, y + 5, colour, false);
        net.minecraft.network.chat.Component same = net.minecraft.network.chat.Component.translatable("shatteredislands.rite.distance_same");
        graphics.drawString(font, same, DISTANCE_X + (DISTANCE_W - font.width(same)) / 2, y + 15, colour, false);
    }

    /** True if the mouse is over the distance shown by {@link #drawDistance}. */
    static boolean overDistance(double mouseX, double mouseY) {
        return mouseX >= DISTANCE_X && mouseX < DISTANCE_X + DISTANCE_W && mouseY >= DISTANCE_Y - 3 && mouseY < DISTANCE_Y + 25;
    }

    private RiteRecipes() {}

    /** The offerings, one per pedestal, north, east, south, west (any order will do). */
    static List<ItemStack> offerings() {
        return List.of(new ItemStack(Solarium.SOLARIUM_NUGGET.get()), new ItemStack(com.example.shatteredislands.ModBlocks.CLOUD.get()),
                new ItemStack(Solarium.SOLARIUM_NUGGET.get()), new ItemStack(com.example.shatteredislands.rift.SwordRifts.RIFT_ESSENCE.get()));
    }

    /** Book to Soaring I, I to II, II to III, for what the player knows of (see {@link #known}); none before a world is loaded. */
    static List<Rite> all(int known) {
        List<ItemStack> usedOn = new ArrayList<>();
        if ((known & 1) != 0) {
            usedOn.add(new ItemStack(com.example.shatteredislands.wings.Wings.SOLARIUM_WINGS.get()));
        }
        if ((known & 2) != 0) {
            usedOn.add(new ItemStack(Solarium.SOLARIUM_SWORD.get()));
        }
        List<Rite> rites = new ArrayList<>();
        if (Minecraft.getInstance().level == null) {
            return rites;
        }
        Holder<Enchantment> soaring = SoaringRite.soaring(Minecraft.getInstance().level);
        if (soaring == null) {
            return rites;
        }
        ItemStack in = new ItemStack(Items.BOOK);
        for (int level = 1; level <= SoaringRite.MAX_LEVEL; level++) {
            ItemStack out = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(soaring, level));
            rites.add(new Rite(in, out, level, List.copyOf(usedOn)));
            in = out;
        }
        return rites;
    }
}
