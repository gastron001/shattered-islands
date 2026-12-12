package com.example.shatteredislands.compat;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.slf4j.Logger;

/**
 * Changes to Sable ships as they are saved. Sable numbers a ship's block sections from the bottom of
 * the world and does not say where that was, while block entities, the pose and all else are saved at
 * their real heights. So ships have to be renumbered when the bottom of their world is another one than
 * when they were saved: in a rift (SableRiftShips), and in worlds from before the Shattered Islands
 * reached down to y -128 ({@link #raise}). Uses no Sable classes.
 */
public final class SableSavedShips {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The Shattered Islands as they were up to then: y 0 to 384. */
    private static final int OLD_MIN_SECTION = 0, OLD_HEIGHT = 384;
    /** Written by Dimensional Sable, where it is installed: the section the world began at. */
    private static final String MIN_SECTION = "min_section_y";

    private SableSavedShips() {}

    /**
     * Puts the blocks of a ship saved in the old, lower Shattered Islands back at their height. A ship
     * saved since is left alone: its heightmaps, packed to fit the world's height, have another size.
     * Doing it twice does nothing more.
     *
     * @param plot the ship's saved plot, changed in place
     * @param minSection the lowest section of the Shattered Islands now
     * @param height the height of the Shattered Islands now
     */
    public static void raise(CompoundTag plot, String ship, int minSection, int height) {
        int savedMin;
        if (plot.contains(MIN_SECTION, Tag.TAG_ANY_NUMERIC)) {
            savedMin = plot.getInt(MIN_SECTION);
        } else if (heightmapSize(height) != heightmapSize(OLD_HEIGHT) && savedWith(plot, heightmapSize(OLD_HEIGHT))) {
            savedMin = OLD_MIN_SECTION;
        } else {
            return;
        }
        if (savedMin == minSection) {
            return;
        }
        if (!shiftSections(plot, savedMin - minSection, height >> 4)) {
            LOGGER.error("Shattered Islands: the blocks of ship {} do not fit in the dimension's height; left as saved", ship);
            return;
        }
        // Done: so Dimensional Sable does not do it again.
        plot.remove(MIN_SECTION);
        LOGGER.info("Shattered Islands: ship {} was saved when the dimension began at y {}; its blocks are back at their height",
                ship, savedMin * 16);
    }

    /** How many longs a heightmap takes in a world this high: 256 numbers from 0 to the height. */
    private static int heightmapSize(int height) {
        int perLong = 64 / (32 - Integer.numberOfLeadingZeros(height));
        return (256 + perLong - 1) / perLong;
    }

    private static boolean savedWith(CompoundTag plot, int size) {
        CompoundTag chunks = plot.getCompound("chunks");
        for (String chunk : chunks.getAllKeys()) {
            CompoundTag heightmaps = chunks.getCompound(chunk).getCompound("heightmaps");
            for (String type : heightmaps.getAllKeys()) {
                return heightmaps.getLongArray(type).length == size;
            }
        }
        return false;
    }

    /**
     * Renumbers the sections of a saved plot by {@code offset}, so that every block keeps its height
     * in a world that begins elsewhere. The heightmaps, counted from the bottom too, are left out:
     * Sable works them out anew.
     *
     * @return false, with nothing changed, if a section would not fit in {@code sectionsCount}
     */
    static boolean shiftSections(CompoundTag plot, int offset, int sectionsCount) {
        if (offset == 0) {
            return true;
        }
        CompoundTag chunks = plot.getCompound("chunks").copy();
        for (String chunkKey : chunks.getAllKeys()) {
            CompoundTag chunk = chunks.getCompound(chunkKey);
            CompoundTag sections = chunk.getCompound("sections");
            CompoundTag shifted = new CompoundTag();
            for (String key : sections.getAllKeys()) {
                int index;
                try {
                    index = Integer.parseInt(key) + offset;
                } catch (NumberFormatException e) {
                    return false;
                }
                if (index < 0 || index >= sectionsCount) {
                    return false;
                }
                shifted.put(Integer.toString(index), sections.get(key));
            }
            chunk.put("sections", shifted);
            chunk.remove("heightmaps");
        }
        plot.put("chunks", chunks);
        return true;
    }
}
