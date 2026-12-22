package com.example.shatteredislands.world;

import net.minecraft.server.MinecraftServer;

/**
 * Counts in-game time as the world's clock shows it, so that a night slept through counts whole; but a clock set back,
 * or stopped, holds nothing up: then it is the time that really passes.
 */
public final class DayClock {
    private long last = -1;

    /** The ticks gone by since this was last asked, at least 1. To be asked every tick. */
    public long passed(MinecraftServer server) {
        long now = server.overworld().getDayTime(), passed = last < 0 ? 1 : Math.max(1, now - last);
        last = now;
        return passed;
    }
}
