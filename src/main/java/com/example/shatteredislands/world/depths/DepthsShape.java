package com.example.shatteredislands.world.depths;

import java.util.Random;

/**
 * The shapes of the Depths, free of Minecraft classes: the place under the opening in the fog
 * ({@link #arena}) and the small island whose broken bridge ends in the middle of the opening
 * ({@link #island}). Both are always the same, block for block.
 *
 * <p>The arena, around the point a player lands on (0, 0, 0 being where their feet go): a round paved
 * plaza {@link #PLAZA} blocks in radius, open to the sky; toward -z a cliff with a huge cave in it, the
 * colossus' lair ({@link #LAIR_Z}); on every other side the streets of a burned and ruined city, going on
 * past where the fog lets anyone see or go ({@link #BOUND}).
 */
public final class DepthsShape {
    /** What a block is made of; DepthsBlocks says which block that is. */
    public enum Material {
        PAVING, PAVING_CRACKED, TILES, GRAVEL, EARTH, TUFF, SCORCHED, EMBLEM, INLAY,
        ROCK, ROCK_ROUGH, ROCK_DARK, BASALT,
        BRICK, BRICK_CRACKED, BRICK_MOSSY, DARK_BRICK, DARK_BRICK_CRACKED, DEEP_BRICK, DEEP_BRICK_CRACKED,
        CHARRED, CHARRED_X, CHARRED_Z, ASH, RUBBLE, RUBBLE_SLAB, EMBERS, FIRE_BED, FIRE, SMOKE, POST,
        GRASS, SOIL, STONE, PILLAR, PARAPET, DECK, DECK_CRACKED, DECK_SLAB,
        /** Nothing: what is taken away (see {@link #flattened}). */
        AIR
    }

    /** Takes the blocks of a shape, one at a time; a later one at the same place replaces an earlier one. */
    public interface Sink {
        void put(int x, int y, int z, Material material);
    }

    /** The plaza's radius, and how far from its middle (or from the way into the cave) anyone can go. */
    public static final int PLAZA = 35, BOUND = 70;
    /**
     * How far the ground goes, past what can be reached, and the city on it; and how far it went before the second
     * phase's arena was made (the city out to there is as it was, for arenas built before).
     */
    public static final int GROUND = 224;
    private static final int GROUND_BEFORE = 94;
    /** Where the cave's mouth is, where in the cave the colossus stands, and where the cave ends. */
    public static final int MOUTH_Z = -46, LAIR_Z = -78, CAVE_END = -116;
    /** Half the width of the cave's mouth, and the cave's height there. */
    private static final double MOUTH_HALF = 25, CAVE_HEIGHT = 40;
    /** The cliff: how far it goes to the sides and to the back, and how high it is at most. */
    private static final int CLIFF_X = 150, CLIFF_BACK = -126, CLIFF_FRONT = -18, CLIFF_TOP = 78;
    /** How far to the sides the cliff's face curves forward as far as it once went (it goes on curving past there). */
    private static final double CLIFF_CURVE = 94;
    /** How far forward the cliff comes at all (at its ends, far to the sides). */
    private static final int CLIFF_REACHES = 24;
    /** How thick the cliff's skin is: behind it is hollow, as nobody sees that. */
    private static final int SKIN = 3;
    /** The city's lots: one building at most every this many blocks. */
    private static final int LOT = 16;

    /**
     * Where the colossus lands when it leaps out of its cave, out in the ruins away from it (z), the middle of the
     * second phase's arena: how far from there anyone can go then; how far round it the city is flattened (the last
     * {@link #FLAT_EDGE} of it less and less); and where it is flung at the end of that phase, far over the edge, past
     * the end of the city, where the fog hides it.
     */
    public static final int SECOND_Z = 48, SECOND_BOUND = 72, FLAT = 92, FLAT_EDGE = 12, THROWN_Z = SECOND_Z + SECOND_BOUND + 150;

    /** The small island's radius, and how far from its middle its bridge breaks off (toward +x). */
    public static final int ISLAND = 8, BRIDGE_END = 24;

    private DepthsShape() {}

    // ---- The arena ----

    /**
     * How far past where anyone can go x, z is (below 0 inside): from the line from the plaza's middle to the colossus,
     * or, once the second phase has been won ({@code won}), from where it landed in the flattened city as well.
     */
    public static double beyond(double x, double z, boolean won) {
        double out = fromMiddle(x, z) - BOUND;
        return won ? Math.min(out, Math.hypot(x, z - SECOND_Z) - SECOND_BOUND) : out;
    }

    /** How far x, z is from the line from the plaza's middle to the colossus. */
    public static double fromMiddle(double x, double z) {
        double along = Math.max(LAIR_Z, Math.min(0, z));
        return Math.hypot(x, z - along);
    }

    public static void arena(Sink sink) {
        ground(sink);
        city(sink);
        cliff(sink);
    }

    private static void ground(Sink sink) {
        for (int x = -GROUND; x <= GROUND; x++) {
            for (int z = CLIFF_BACK; z <= GROUND; z++) {
                if (fromMiddle(x, z) > GROUND) {
                    continue;
                }
                double r = Math.hypot(x, z);
                int rise = rise(x, z);
                sink.put(x, rise - 1, z, surface(x, z, r));
                for (int y = rise - 2; y >= -4; y--) {
                    sink.put(x, y, z, y > -3 ? Material.TUFF : Material.ROCK);
                }
            }
        }
    }

    /** The ground's height: flat on the plaza and in the cave, gently heaped with rubble in the city. */
    private static int rise(int x, int z) {
        double out = fromMiddle(x, z) - PLAZA - 3;
        if (out <= 0 || z < CLIFF_FRONT) {
            return 0;
        }
        return (int) Math.round(Math.min(1, out / 10) * 3.2 * Math.max(0, noise(11, x / 13.0, z / 13.0) - 0.35));
    }

    private static Material surface(int x, int z, double r) {
        double worn = noise(3, x / 7.0, z / 7.0), fine = hash(5, x, 0, z);
        if (z < MOUTH_Z + 4 && Math.abs(x) < 40) {
            return fine < 0.35 ? Material.ROCK_ROUGH : fine < 0.6 ? Material.TUFF : Material.ROCK_DARK;
        }
        if (r < 2.3) {
            return Material.EMBLEM;
        }
        if (r < PLAZA) {
            // Rings of the old inlay, and four spokes, mostly worn away.
            boolean ring = Math.abs(r - 8) < 0.7 || Math.abs(r - 21) < 0.9 || Math.abs(r - 32) < 1.1;
            boolean spoke = r > 8 && r < 32 && Math.min(Math.abs(x), Math.abs(z)) == 0;
            if ((ring || spoke) && worn * 0.6 + fine * 0.4 < 0.56) {
                return Material.INLAY;
            }
            if (worn > 0.74) {
                return fine < 0.5 ? Material.GRAVEL : Material.SCORCHED;
            }
            return fine < 0.5 * worn + 0.1 ? Material.PAVING_CRACKED : (x + z & 3) == 0 ? Material.TILES : Material.PAVING;
        }
        if (fine > 0.992) {
            return Material.EMBERS;
        }
        return worn < 0.35 ? Material.PAVING_CRACKED : worn < 0.5 ? Material.GRAVEL : worn < 0.62 ? Material.EARTH
                : worn < 0.78 ? Material.ASH : Material.SCORCHED;
    }

    // ---- The city ----

    private static void city(Sink sink) {
        // Near the plaza as it always was; further out, a city of its own, where there was none.
        Random random = new Random(90210);
        lots(sink, random, GROUND_BEFORE, 0);
        lots(sink, new Random(90211), GROUND, GROUND_BEFORE - 5);
        // Broken lamp posts round the plaza.
        for (int i = 0; i < 20; i++) {
            double angle = (i + 0.5) / 20 * Math.PI * 2;
            int x = (int) Math.round(Math.cos(angle) * (PLAZA + 0.5)), z = (int) Math.round(Math.sin(angle) * (PLAZA + 0.5));
            if (z < -26) {
                continue;
            }
            int tall = 1 + random.nextInt(5);
            for (int y = 0; y < tall; y++) {
                sink.put(x, y, z, Material.POST);
            }
        }
    }

    /** The buildings on a grid of lots out to {@code to} from the middle, but those of lots within {@code from} of it. */
    private static void lots(Sink sink, Random random, int to, int from) {
        int lots = to / LOT + 1;
        for (int i = -lots; i <= lots; i++) {
            for (int j = -lots; j <= lots; j++) {
                int cx = i * LOT + random.nextInt(5) - 2, cz = j * LOT + random.nextInt(5) - 2;
                int w = 9 + random.nextInt(5), d = 9 + random.nextInt(5);
                // Taller ones stand further back, so that they show over the ones in front.
                int h = 7 + random.nextInt(9) + (random.nextInt(3) == 0 ? 12 : 0);
                int style = random.nextInt(3);
                long seed = random.nextLong();
                double near = Math.hypot(Math.max(0, Math.abs(cx) - w / 2.0), Math.max(0, Math.abs(cz) - d / 2.0));
                if (near < PLAZA + 2.5 || Math.hypot(cx, cz) > to - 8 || Math.hypot(i * LOT, j * LOT) <= from
                        || cz - d / 2 < cliffFront(cx) + 6) {
                    continue;
                }
                ruin(sink, cx - w / 2, cz - d / 2, w, d, h, style, new Random(seed));
            }
        }
    }

    /** What is left of one building: broken walls with window holes, bits of floors, charred beams, rubble, fire. */
    private static void ruin(Sink sink, int x0, int z0, int w, int d, int h, int style, Random random) {
        int seed = random.nextInt(10000);
        int x1 = x0 + w - 1, z1 = z0 + d - 1;
        int storey = 5;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                int floor = rise(x, z);
                boolean wallX = x == x0 || x == x1, wallZ = z == z0 || z == z1;
                if (wallX || wallZ) {
                    int along = wallX ? z - z0 : x - x0;
                    boolean corner = wallX && wallZ;
                    double left = 0.15 + 1.05 * noise(seed, x / 3.5, z / 3.5) + (corner ? 0.3 : 0);
                    int top = (int) Math.round(h * Math.min(1, left));
                    for (int y = Math.min(0, floor); y < top; y++) {
                        int at = Math.floorMod(y, storey);
                        boolean window = !corner && (at == 2 || at == 3) && Math.floorMod(along, 4) >= 2;
                        boolean door = !corner && y < 3 && along == (wallX ? d : w) / 2;
                        boolean gone = y > 1 && hash(seed + 1, x, y, z) < 0.05 + 0.12 * y / h;
                        if (!window && !door && !gone) {
                            sink.put(x, y, z, wall(style, hash(seed + 2, x, y, z), y, top));
                        }
                    }
                } else {
                    // Floors burned through, only their edges and some beams left.
                    int in = Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z));
                    for (int y = storey; y < h; y += storey) {
                        if (noise(seed + y, x / 2.5, z / 2.5) > 0.42 + 0.12 * in) {
                            sink.put(x, y, z, Material.CHARRED);
                        } else if (Math.floorMod(x - x0, 4) == 2 && noise(seed + y + 7, 0, z / 4.0) > 0.45) {
                            sink.put(x, y, z, Material.CHARRED_Z);
                        }
                    }
                    if (hash(seed + 3, x, 0, z) < 0.4) {
                        sink.put(x, floor, z, hash(seed + 4, x, 0, z) < 0.5 ? Material.RUBBLE : Material.ASH);
                    }
                }
            }
        }
        // Rubble heaped against the walls.
        for (int i = 0; i < 4; i++) {
            boolean alongX = random.nextBoolean();
            int x = alongX ? x0 + random.nextInt(w) : random.nextBoolean() ? x0 - 1 : x1 + 1;
            int z = alongX ? random.nextBoolean() ? z0 - 1 : z1 + 1 : z0 + random.nextInt(d);
            heap(sink, x, z, 2 + random.nextInt(2), style, seed + 20 + i);
        }
        // A beam fallen across it, and fires still burning.
        int bx = x0 + 1 + random.nextInt(w - 2), by = 2 + random.nextInt(3);
        for (int z = z0 - 2; z <= z1 + 1; z++) {
            sink.put(bx, by + (z - z0) / 4, z, Material.CHARRED_Z);
        }
        int fires = 1 + random.nextInt(3);
        for (int i = 0; i < fires; i++) {
            int x = x0 + 1 + random.nextInt(w - 2), z = z0 + 1 + random.nextInt(d - 2), y = rise(x, z);
            sink.put(x, y, z, Material.FIRE_BED);
            sink.put(x, y + 1, z, i == 0 && random.nextInt(3) == 0 ? Material.SMOKE : Material.FIRE);
        }
    }

    private static Material wall(int style, double pick, int y, int top) {
        if (y >= top - 2 && pick < 0.35) {
            return Material.SCORCHED;
        }
        return switch (style) {
            case 0 -> pick < 0.45 ? Material.BRICK_CRACKED : pick < 0.55 ? Material.BRICK_MOSSY : Material.BRICK;
            case 1 -> pick < 0.45 ? Material.DARK_BRICK_CRACKED : Material.DARK_BRICK;
            default -> pick < 0.45 ? Material.DEEP_BRICK_CRACKED : Material.DEEP_BRICK;
        };
    }

    private static void heap(Sink sink, int cx, int cz, int size, int style, int seed) {
        for (int x = cx - size; x <= cx + size; x++) {
            for (int z = cz - size; z <= cz + size; z++) {
                if (Math.hypot(x, z) < PLAZA + 1) {
                    continue;
                }
                double tall = size * 0.9 - Math.hypot(x - cx, z - cz) + hash(seed, x, 1, z) * 0.9;
                int floor = rise(x, z);
                for (int y = 0; y < tall; y++) {
                    double pick = hash(seed, x, y + 2, z);
                    sink.put(x, floor + y, z, y + 1 >= tall && pick < 0.4 ? Material.RUBBLE_SLAB
                            : pick < 0.7 ? Material.RUBBLE : wall(style, pick, 0, 9));
                }
            }
        }
    }

    // ---- Flattened ----

    /**
     * What the colossus' leap out of its cave does to the arena (see world/depths/ColossusFight): round where it lands
     * the ruins are blown down to their footings, less and less so toward the edge, and the ground is strewn with
     * rubble and embers, to make room for the second phase. The plaza and the cliff stay as they are.
     */
    public static void flattened(Sink sink) {
        arena((x, y, z, material) -> {
            if (y >= 0 && flattens(x, z) && y >= kept(x, z)) {
                sink.put(x, y, z, Material.AIR);
            }
        });
        for (int x = -FLAT; x <= FLAT; x++) {
            for (int z = SECOND_Z - FLAT; z <= SECOND_Z + FLAT; z++) {
                if (!flattens(x, z) || kept(x, z) > 0 || Math.hypot(x, z) < PLAZA + 1) {
                    continue;
                }
                double pick = hash(61, x, 0, z), worn = noise(62, x / 6.0, z / 6.0);
                sink.put(x, -1, z, pick > 0.985 ? Material.EMBERS : worn < 0.3 ? Material.SCORCHED : worn < 0.5 ? Material.GRAVEL
                        : worn < 0.68 ? Material.ASH : worn < 0.8 ? Material.PAVING_CRACKED : Material.EARTH);
                if (pick < 0.05) {
                    sink.put(x, 0, z, Material.RUBBLE);
                } else if (pick < 0.08) {
                    sink.put(x, 0, z, Material.RUBBLE_SLAB);
                } else if (pick > 0.997) {
                    sink.put(x, -1, z, Material.FIRE_BED);
                    sink.put(x, 0, z, Material.FIRE);
                }
            }
        }
    }

    // ---- Torn away by the storm ----

    /** Which part of the arena something is done to. */
    public interface Part {
        boolean has(int x, int z);
    }

    /**
     * What the storm of the fight's last phase does to the city where it rises ({@code part}, round x0, z0, and the
     * way there from the arena): nothing is left standing over the bare ground. From its middle outward, so that it is
     * seen to eat its way through.
     */
    public static void torn(Sink sink, Part part, int x0, int z0) {
        java.util.List<int[]> all = new java.util.ArrayList<>();
        arena((x, y, z, material) -> {
            if (y >= 0 && part.has(x, z)) {
                all.add(new int[] {x, y, z, Material.AIR.ordinal()});
            }
        });
        for (int x = -GROUND; x <= GROUND; x++) {
            for (int z = CLIFF_FRONT; z <= GROUND; z++) {
                if (!part.has(x, z)) {
                    continue;
                }
                double pick = hash(71, x, 0, z), worn = noise(72, x / 5.0, z / 5.0);
                all.add(new int[] {x, -1, z, (pick > 0.985 ? Material.EMBERS : worn < 0.35 ? Material.SCORCHED : worn < 0.55 ? Material.GRAVEL
                        : worn < 0.7 ? Material.TUFF : Material.EARTH).ordinal()});
                // What the landing before may have strewn there.
                all.add(new int[] {x, 0, z, Material.AIR.ordinal()});
            }
        }
        all.sort(java.util.Comparator.comparingInt(at -> (int) Math.hypot(at[0] - x0, at[2] - z0)));
        Material[] materials = Material.values();
        all.forEach(at -> sink.put(at[0], at[1], at[2], materials[at[3]]));
    }

    /** All of that as it was before, the arena flattened. */
    public static void mended(Sink sink, Part part) {
        Sink there = (x, y, z, material) -> {
            if (part.has(x, z)) {
                sink.put(x, y, z, material);
            }
        };
        arena(there);
        flattened(there);
    }

    /** Whether the landing flattens anything there. */
    private static boolean flattens(int x, int z) {
        return Math.hypot(x, z - SECOND_Z) <= FLAT && z > cliffFront(x) + 3 && fromMiddle(x, z) <= GROUND;
    }

    /** How high what was there still stands: nothing near where it landed, more and more toward the edge. */
    private static double kept(int x, int z) {
        double out = Math.hypot(x, z - SECOND_Z) - (FLAT - FLAT_EDGE);
        return out <= 0 ? 0 : out * 2.4 + 3 * noise(63, x / 5.0, z / 5.0);
    }

    // ---- The cliff and the cave ----

    /** Where the cliff's face is at x: it comes forward to the sides, around the plaza. */
    private static double cliffFront(double x) {
        double side = Math.abs(x) / CLIFF_CURVE;
        return MOUTH_Z + 22 * side * side + 7 * (noise(21, x / 15.0, 0) - 0.5);
    }

    private static void cliff(Sink sink) {
        int sx = 2 * CLIFF_X + 1, sz = CLIFF_REACHES - CLIFF_BACK + 1, sy = CLIFF_TOP + 1;
        boolean[] solid = new boolean[sx * sy * sz];
        Random random = new Random(4477);
        // Fangs of rock hanging from the cave's roof, thickest at its mouth.
        double[][] fangs = new double[34][];
        for (int i = 0; i < fangs.length; i++) {
            double z = i < 14 ? MOUTH_Z - 4 - random.nextDouble() * 6 : MOUTH_Z - 8 - random.nextDouble() * 60;
            fangs[i] = new double[] {(random.nextDouble() * 2 - 1) * 23, z, 4 + random.nextDouble() * (i < 14 ? 8 : 5),
                    1.4 + random.nextDouble() * 1.6};
        }
        for (int ix = 0; ix < sx; ix++) {
            int x = ix - CLIFF_X;
            double front = cliffFront(x);
            for (int iz = 0; iz < sz; iz++) {
                int z = iz + CLIFF_BACK;
                double deep = front - z;
                if (deep < -6) {
                    continue;
                }
                double top = Math.min(58 + 18 * noise(22, x / 17.0, z / 17.0), 14 + deep * 6 + 16 * noise(23, x / 8.0, z / 8.0));
                for (int y = 0; y < sy && y < top; y++) {
                    if (behindFace(deep, x, y, z) && !cave(x, y, z) || fang(fangs, x, y, z)) {
                        solid[(ix * sz + iz) * sy + y] = true;
                    }
                }
            }
        }
        for (int ix = 0; ix < sx; ix++) {
            for (int iz = 0; iz < sz; iz++) {
                for (int y = 0; y < sy; y++) {
                    if (solid[(ix * sz + iz) * sy + y] && shows(solid, ix, y, iz, sx, sy, sz)) {
                        int x = ix - CLIFF_X, z = iz + CLIFF_BACK;
                        sink.put(x, y, z, rock(x, y, z));
                    }
                }
            }
        }
    }

    /** Whether a block {@code deep} behind where the cliff's face is drawn is behind it as it really is, rough and leaning back. */
    private static boolean behindFace(double deep, int x, int y, int z) {
        double rough = 7 * (noise3(24, x / 9.0, y / 7.0, z / 9.0) - 0.5) + 2.4 * (noise3(25, x / 3.5, y / 3.0, z / 3.5) - 0.5);
        return deep + rough - y * 0.06 > 0;
    }

    /** Whether a block is of the air in the cave: with rock all round it, not before the cliff. */
    public static boolean inCave(int x, int y, int z) {
        return cave(x, y, z) && behindFace(cliffFront(x) - z, x, y, z);
    }

    /** Whether open air is within the skin's thickness of a solid block, straight to any side. */
    private static boolean shows(boolean[] solid, int ix, int y, int iz, int sx, int sy, int sz) {
        for (int k = 1; k <= SKIN; k++) {
            if (open(solid, ix + k, y, iz, sx, sy, sz) || open(solid, ix - k, y, iz, sx, sy, sz)
                    || open(solid, ix, y + k, iz, sx, sy, sz) || open(solid, ix, y - k, iz, sx, sy, sz)
                    || open(solid, ix, y, iz + k, sx, sy, sz) || open(solid, ix, y, iz - k, sx, sy, sz)) {
                return true;
            }
        }
        return false;
    }

    private static boolean open(boolean[] solid, int ix, int y, int iz, int sx, int sy, int sz) {
        if (y < 0 || ix < 0 || iz < 0 || ix >= sx || iz >= sz) {
            return false;  // under the ground, or the far sides, which nobody sees
        }
        return y >= sy || !solid[(ix * sz + iz) * sy + y];
    }

    /** How wide (half) and high the cave is at z; nothing past its end. */
    private static double[] caveSize(double z) {
        double in = MOUTH_Z - z;
        double swell = Math.sin(Math.min(1, Math.max(0, in / 64)) * Math.PI);
        double close = z < LAIR_Z ? Math.sqrt(Math.max(0, 1 - Math.pow((LAIR_Z - z) / (LAIR_Z - CAVE_END), 2))) : 1;
        return new double[] {(MOUTH_HALF + 7 * swell) * close, (CAVE_HEIGHT + 5 * swell) * close};
    }

    private static boolean cave(int x, int y, int z) {
        double[] size = caveSize(z);
        if (size[0] < 1) {
            return false;
        }
        double rough = 0.2 * (noise3(26, x / 6.0, y / 6.0, z / 6.0) - 0.5);
        return Math.pow(Math.abs(x) / size[0], 2.4) + Math.pow(y / size[1], 2.4) < 1 + rough;
    }

    private static boolean fang(double[][] fangs, int x, int y, int z) {
        for (double[] fang : fangs) {
            double away = Math.hypot(x - fang[0], z - fang[1]);
            if (away > fang[3]) {
                continue;
            }
            double[] size = caveSize(z);
            double roof = size[1] * Math.pow(Math.max(0, 1 - Math.pow(Math.abs(x) / size[0], 2.4)), 1 / 2.4);
            double down = (roof + 2 - y) / (fang[2] + 2);
            if (down >= -0.3 && down < 1 && away < fang[3] * (1 - Math.max(0, down))) {
                return true;
            }
        }
        return false;
    }

    private static Material rock(int x, int y, int z) {
        double patch = noise3(27, x / 10.0, y / 5.0, z / 10.0), fine = hash(28, x, y, z);
        return patch > 0.66 ? Material.BASALT : patch > 0.5 ? Material.ROCK_DARK : fine < 0.3 ? Material.ROCK_ROUGH
                : patch < 0.3 ? Material.TUFF : Material.ROCK;
    }

    // ---- The small island ----

    /** The island and its bridge, its ground's top block at y = -1, the bridge going toward +x. */
    public static void island(Sink sink) {
        for (int x = -ISLAND - 2; x <= ISLAND + 2; x++) {
            for (int z = -ISLAND - 2; z <= ISLAND + 2; z++) {
                double r = Math.hypot(x, z), edge = ISLAND + 2.4 * (noise(41, x / 4.0, z / 4.0) - 0.4);
                if (r > edge) {
                    continue;
                }
                int deep = 1 + (int) Math.round(Math.pow(1 - r / (edge + 0.5), 0.7) * 9 + 3 * hash(42, x, 0, z));
                for (int y = 0; y < deep; y++) {
                    boolean path = Math.abs(z) <= 2 && x > 0;
                    sink.put(x, -1 - y, z, y == 0 ? path ? Material.DECK_CRACKED : Material.GRASS : y < 3 ? Material.SOIL : Material.STONE);
                }
            }
        }
        // Two pillars at the bridge's head, one broken short, and bits of a third.
        for (int side = -1; side <= 1; side += 2) {
            for (int y = 0; y < (side < 0 ? 5 : 2); y++) {
                sink.put(ISLAND - 3, y, side * 3, Material.PILLAR);
            }
        }
        sink.put(-3, 0, 4, Material.PILLAR);
        sink.put(-4, 0, -3, Material.RUBBLE_SLAB);
        for (int x = ISLAND - 2; x <= BRIDGE_END; x++) {
            double broken = Math.max(0, (x - ISLAND) / (double) (BRIDGE_END - ISLAND));
            for (int z = -2; z <= 2; z++) {
                double pick = hash(43, x, 0, z);
                // Its middle holds to the end; its sides crumble, and the last steps are ragged.
                boolean here = Math.abs(z) < 2 ? x < BRIDGE_END - 1 || z == 0 || pick < 0.4 : pick > broken * 0.95;
                if (!here) {
                    continue;
                }
                sink.put(x, -1, z, pick < 0.25 + 0.4 * broken ? Material.DECK_CRACKED : Material.DECK);
                if (Math.abs(z) < 2 && hash(44, x, 0, z) < 0.75 - 0.6 * broken) {
                    sink.put(x, -2, z, Material.STONE);
                }
                if (Math.abs(z) == 2 && hash(45, x, 0, z) < 0.85 - 0.7 * broken) {
                    sink.put(x, 0, z, Material.PARAPET);
                }
            }
        }
        // Pieces of the rest of it, floating off into nothing.
        int[][] pieces = {{27, -2, 1}, {28, -2, 1}, {28, -2, 2}, {31, -1, -2}, {32, -1, -2}, {32, -1, -3}, {33, -2, -2}, {36, -4, 2},
                {37, -4, 2}, {40, -3, -1}, {30, -6, 3}, {35, -7, -4}};
        for (int[] p : pieces) {
            sink.put(p[0], p[1], p[2], hash(46, p[0], p[1], p[2]) < 0.35 ? Material.DECK_SLAB : Material.DECK_CRACKED);
        }
    }

    // ---- Noise ----

    private static double hash(int seed, int x, int y, int z) {
        int h = seed * 0x27D4EB2F ^ x * 0x9E3779B1 ^ z * 0x85EBCA77 ^ y * 0xC2B2AE3D;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFFF) / (double) 0x100000;
    }

    /** Smooth noise, 0 to 1. */
    private static double noise(int seed, double x, double z) {
        return noise3(seed, x, 0, z);
    }

    private static double noise3(int seed, double x, double y, double z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = smooth(x - ix), fy = smooth(y - iy), fz = smooth(z - iz);
        double result = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2;
            double weight = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
            if (weight > 0) {
                result += weight * hash(seed, ix + dx, iy + dy, iz + dz);
            }
        }
        return result;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }
}
