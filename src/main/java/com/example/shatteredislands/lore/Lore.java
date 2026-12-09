package com.example.shatteredislands.lore;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The four books of the Shattered Islands. They are not volumes of one story: each was written by
 * someone else, and tells its own part of why the world came to look so broken. The first, the
 * Research Log, was kept by the scientist who found solarium, learned to wake it, built wings of
 * it that grew into the animals he fitted them to, and was slowly driven mad by the metal; it
 * carries the wings' frame (see {@link #WINGS_PAGE}) and how to wake dull solarium (whichever way
 * is in use, see Refining). The second is the last chapter of a mage's notes, on the Soaring rite;
 * the third, the pocket notebook of a miner who dug the sphere out and lived through the calamity.
 * The fourth is the last survivor's notes to the people who came to help: how the rift sword was
 * made and sent. Their names and pages come
 * from tools/make_lore_pages.py: assets/shatteredislands/lore/volume_N.json, read by
 * client/LoreBookScreen (the item ids keep their old name, shattered_chronicle_N, so worlds keep
 * their books). Finding each earns its own advancement, for the whole server (SharedAdvancements). Only in the creative tab for now; later
 * they will be found in structures.
 */
public final class Lore {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);
    /**
     * The page (1-based, the inside of the front cover counted as the first, so one more than the number
     * printed on it) of book 1, the Research Log, that holds the Solarium Wings' recipe and teaches it if read
     * long enough; must match the "recipe" element in assets/shatteredislands/lore/volume_1.json.
     */
    public static final int WINGS_VOLUME = 1, WINGS_PAGE = 16;
    /**
     * Pages (1-based, counted the same way; book 2 has no cover) that teach a recipe when read long enough (see Discovery): how solarium is
     * woken (book 1), the Soaring rite (book 2), the solarium multitool (book 3), the sword (book 4). Each matches a
     * "learn" element in its book's layout; tools/make_lore_pages.py checks these numbers.
     */
    public static final int INGOT_PAGE = 8, RITE_PAGE = 10, TOOL_PAGE = 9, SWORD_PAGE = 14;

    public static final List<DeferredItem<LoreBookItem>> BOOKS = List.of(book(1), book(2), book(3), book(4));
    /**
     * The note that was in the rift sword's handle; opening it makes every book readable (see Library), and it starts the second advancement tree (note_read, earned by
     * reading it, see Discovery#NOTE_READ). It opens like the books, as "volume" {@link #NOTE_VOLUME}
     * (assets/shatteredislands/lore/volume_0.json).
     */
    public static final int NOTE_VOLUME = 0;
    public static final DeferredItem<LoreBookItem> NOTE = ITEMS.register("shattered_note",
            () -> new LoreBookItem(NOTE_VOLUME, new Item.Properties().stacksTo(1)));

    /**
     * The legend from the stronghold library (Legend), read like the books as "volume" {@link #LEGEND_VOLUME}
     * (assets/shatteredislands/lore/volume_5.json, drawn by tools/make_legend_book.py). Its pages that change
     * with the world (when, where) are written into the item itself, as WRITTEN_BOOK_CONTENT; the screen takes
     * them from there. Not one of the four; the creative tab holds it unwritten (ModTab), so it writes its prophecy when had.
     */
    public static final int LEGEND_VOLUME = 5;
    public static final DeferredItem<LoreBookItem> LEGEND = ITEMS.register("legend",
            () -> new LoreBookItem(LEGEND_VOLUME, new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    private Lore() {}

    private static DeferredItem<LoreBookItem> book(int volume) {
        return ITEMS.register("shattered_chronicle_" + volume,
                () -> new LoreBookItem(volume, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
