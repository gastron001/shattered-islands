package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.resources.ResourceLocation;

/**
 * The Shattered Islands' own day: days last twice as long as in the overworld and nights half as
 * long. The dimension still runs on the overworld's clock (custom dimensions cannot have their
 * own), so that clock is read differently here: one Shattered Islands day of {@link #CYCLE} ticks
 * is {@link #DAY} ticks of day and {@link #NIGHT} ticks of night, mapped onto the vanilla cycle
 * (day 0-12000, night 12000-24000), which sets the sun, moon, sky light and mob spawning alike.
 * See mixin/DimensionTypeMixin.
 */
public final class ShatteredTime {
    /** Overworld: 12000 ticks of day and 12000 of night. */
    private static final long VANILLA_HALF = 12000, VANILLA_CYCLE = 24000;
    public static final long DAY = VANILLA_HALF * 2, NIGHT = VANILLA_HALF / 2, CYCLE = DAY + NIGHT;

    /** The dimension type's "effects", which identifies it. */
    public static final ResourceLocation EFFECTS =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "shattered_islands");

    private ShatteredTime() {}

    /** The vanilla clock time that looks like {@code dayTime} does in the Shattered Islands. */
    public static long toVanilla(long dayTime) {
        long days = Math.floorDiv(dayTime, CYCLE);
        long t = Math.floorMod(dayTime, CYCLE);
        long vanilla = t < DAY ? t * VANILLA_HALF / DAY : VANILLA_HALF + (t - DAY) * VANILLA_HALF / NIGHT;
        return days * VANILLA_CYCLE + vanilla;
    }

    /** The next Shattered Islands morning after {@code dayTime}, for sleeping. */
    public static long nextMorning(long dayTime) {
        return (Math.floorDiv(dayTime, CYCLE) + 1) * CYCLE;
    }
}
