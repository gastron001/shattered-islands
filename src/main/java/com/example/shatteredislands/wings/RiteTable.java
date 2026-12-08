package com.example.shatteredislands.wings;

import net.minecraft.world.item.ItemStack;

/**
 * What an enchanting table holds for the Soaring rite (see SoaringRite): the book laid on it.
 * Every enchanting table has one, added by mixin/EnchantingTableBlockEntityMixin, saved with it and
 * sent to players so the book can be drawn lying on the table. While a rite is under way, also
 * when it began and how far its pedestals are, so players' games can draw it (client/RiteTableRenderer).
 */
public interface RiteTable {
    ItemStack shatteredislands$book();

    void shatteredislands$setBook(ItemStack book);

    /** Game time the rite under way at this table began, or -1 if none (sent to players, not saved). */
    long shatteredislands$riteStart();

    /** How far the pedestals of the rite under way stand from the table, in blocks. */
    int shatteredislands$riteDistance();

    void shatteredislands$setRite(long start, int distance);
}
