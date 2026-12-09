package com.example.shatteredislands.rift;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Arrays;

/** Where the world's rift is (one per world; older worlds may have several). */
public class RiftData extends SavedData {
    private int[] positions = new int[0];  // x, z pairs
    private int[] heights = new int[0];  // y of each rift; missing for rifts saved before heights were kept
    /** Whether this world has ever had a rift (its event, or one opened at once); kept when a rift is removed. */
    private boolean hadRift;

    public static RiftData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(RiftData::new, RiftData::load), "shatteredislands_rifts");
    }

    private static RiftData load(CompoundTag tag, HolderLookup.Provider registries) {
        RiftData data = new RiftData();
        data.positions = tag.getIntArray("positions");
        data.heights = tag.getIntArray("heights");
        // Worlds saved before this was kept: a rift there now means it has had one.
        data.hadRift = tag.getBoolean("had_rift") || data.positions.length > 0;
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putIntArray("positions", positions);
        tag.putIntArray("heights", heights);
        tag.putBoolean("had_rift", hadRift);
        return tag;
    }

    /** Whether this world has ever had a rift, even one removed since. */
    public boolean hadRift() {
        return hadRift;
    }

    /** Forgets every rift (not that there was one: see {@link #hadRift}). */
    public void clear() {
        positions = new int[0];
        heights = new int[0];
        setDirty();
    }

    /** @return x, y, z of every rift, one after another */
    public int[] all() {
        int count = positions.length / 2;
        int[] out = new int[count * 3];
        for (int i = 0; i < count; i++) {
            out[i * 3] = positions[i * 2];
            out[i * 3 + 1] = height(i < heights.length ? heights[i] : RiftEvents.HEIGHT);
            out[i * 3 + 2] = positions[i * 2 + 1];
        }
        return out;
    }

    /**
     * Where a rift saved at {@code y} is now. Rifts open low (up to y=249) with Do U Know De Y and high
     * (from y=285) without it (see RiftEvents#LOW_SKY); one saved in the other range is moved into this
     * one, by the difference of the ceilings, so it comes back where it was if the mod goes again. The
     * saved height itself is left as it is. Never above the ceiling.
     */
    private static int height(int y) {
        int shift = RiftEvents.HIGH_CEILING - RiftEvents.LOW_CEILING;
        if (RiftEvents.LOW_SKY && y > RiftEvents.LOW_CEILING) {
            y -= shift;
        } else if (!RiftEvents.LOW_SKY && y <= RiftEvents.LOW_CEILING) {
            y += shift;
        }
        return Math.min(y, RiftEvents.CEILING);
    }

    public void add(int x, int y, int z) {
        positions = Arrays.copyOf(positions, positions.length + 2);
        positions[positions.length - 2] = x;
        positions[positions.length - 1] = z;
        // Pad older rifts (saved without a height) with the default height.
        int oldLength = heights.length;
        heights = Arrays.copyOf(heights, positions.length / 2);
        Arrays.fill(heights, oldLength, heights.length - 1, RiftEvents.HEIGHT);
        heights[heights.length - 1] = y;
        hadRift = true;
        setDirty();
    }
}
