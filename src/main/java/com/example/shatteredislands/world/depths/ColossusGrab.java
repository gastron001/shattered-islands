package com.example.shatteredislands.world.depths;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * How the third phase of the fight begins: the player tries to pick up the magnetic manipulator the colossus has left
 * at the edge of the arena. It will not budge; something roars far off in the fog, and rocks come down on them out of the fog above;
 * in the last moment the manipulator comes to life in their hand, stops the rocks over their head, and tosses them
 * aside. Everything follows from the seed and the ticks since it began, so the server (ColossusFight) and the client
 * (client/depths/GrabScene, which shows it) agree.
 *
 * <p>Places are relative to the arena's middle, as in ColossusStrike.
 */
public final class ColossusGrab {
    /** The player is down at it; tugs at it, at each of these; the roar out of the fog (nothing is seen of the colossus yet); the rocks are flung. */
    public static final int DOWN = 16, EYE = 84, FLUNG = 104;
    public static final int[] TUGS = {30, 46, 62, 76};
    /** The player looks up and starts; it comes to life, the rocks stopped; they are tossed aside; the camera goes home; it is over. */
    public static final int STARTS = 116, WAKES = 142, TOSSED = 178, HOME = 206, LENGTH = 236;
    /** How many rocks there are, and how high the player's chest is. */
    private static final int ROCKS = 7;
    private static final double CHEST = 1.3;

    private ColossusGrab() {}

    /** Where the manipulator lies, knocked loose at the arena's edge. */
    public static Vec3 lies(int seed) {
        Random random = new Random(seed);
        return ColossusStrike.edge().add((random.nextDouble() - 0.5) * 10, 0, ColossusStrike.DISC - 4 - random.nextDouble() * 4);
    }

    /** Which way it lies (degrees): more or less with its head to the fog, its handle to whoever comes from the arena. */
    public static float turned(int seed) {
        return -90 + (new Random(seed * 31L + 7).nextFloat() - 0.5f) * 36;
    }

    /** Where the player stands as they pick it up, facing the fog (+z). */
    public static Vec3 stands(int seed) {
        return lies(seed).add(0, 0, -1.5);
    }

    /** One of the rocks: from high above to where it is stopped, and the way it is tossed from there. */
    public record Rock(Vec3 from, Vec3 stopped, Vec3 tossed, int leaves) {
        public Vec3 at(double t) {
            if (t < WAKES) {
                return from.lerp(stopped, Mth.clamp((t - leaves) / (WAKES - leaves), 0, 1));
            }
            if (t < TOSSED) {
                // Stopped dead, and trembling there.
                double s = t - WAKES, back = 0.7 * Math.exp(-s / 3) * Math.sin(s * 0.9);
                return stopped.add(0.05 * Math.sin(t * 2.3 + leaves), 0.12 * Math.sin(t * 0.4 + leaves), back);
            }
            double s = t - TOSSED;
            return stopped.add(tossed.scale(s)).add(0, -0.045 * s * s, 0);
        }

        /** The tick it is down on the ground, tossed. */
        public int down() {
            double up = tossed.y, high = stopped.y;
            return TOSSED + (int) Math.ceil((up + Math.sqrt(up * up + 4 * 0.045 * high)) / (2 * 0.045));
        }
    }

    public static List<Rock> rocks(int seed) {
        Random random = new Random(seed * 17L + 3);
        Vec3 chest = stands(seed).add(0, CHEST, 0);
        List<Rock> rocks = new ArrayList<>(ROCKS);
        for (int i = 0; i < ROCKS; i++) {
            double angle = (i + random.nextDouble() * 0.5) / ROCKS * 2 * Math.PI, wide = i == 0 ? 0 : 1.5 + random.nextDouble() * 0.8;
            Vec3 stopped = chest.add(Math.cos(angle) * wide * 1.25, 2.7 + random.nextDouble() * 1.1, 1.7 + Math.sin(angle) * wide * 0.9);
            // Flung high over the city: nearly straight down, by now.
            Vec3 from = stopped.add(Math.cos(angle) * 9 + 3, 72 + random.nextDouble() * 14, 24 + Math.sin(angle) * 8);
            double side = stopped.x >= chest.x ? 1 : -1;
            rocks.add(new Rock(from, stopped, new Vec3(side * (0.7 + random.nextDouble() * 0.5), 0.25 + random.nextDouble() * 0.2, 0.15 + random.nextDouble() * 0.3), FLUNG + i));
        }
        return rocks;
    }
}
