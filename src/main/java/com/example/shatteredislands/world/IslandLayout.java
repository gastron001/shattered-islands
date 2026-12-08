package com.example.shatteredislands.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Island shape maths, free of Minecraft classes.
 *
 * <p>The world is a grid of square cells with one island each. Most islands are a plain body made
 * of a few overlapping lobes. Some are giants, and only giants have small broken-off fragments
 * floating around them. Each island is moved randomly inside its cell, small ones further than
 * giants, but never so far that it comes within {@code minGap} of the cell edge, so neighbouring
 * islands never touch.
 *
 * <p>The cell at 0,0 holds the central island: roughly {@code 2 * centerRadius} across, with a
 * round hole of {@code centerHoleRadius} through its middle. Fragments keep a gap from each other
 * and from their island, so none run together. No other island comes within
 * {@code spawnClearance} of 0,0. An island that would is pushed straight outward instead, as far
 * as its cell allows. Fragments that would still fall inside that ring are left out.
 *
 * <p>Every island but the central one has relief: mountains rising up to {@link #MOUNTAIN_HEIGHT}
 * blocks and lowlands sinking up to {@link #LOWLAND_DEPTH} blocks, from smooth noise, scaled by a
 * per-island amount (some islands are nearly flat, some rugged) and fading out towards the edges.
 */
public final class IslandLayout {
    /** Top of the central island's rim, before its gentle dome. */
    public static final int CENTER_Y = 120;

    /** Lowest and highest base height for normal islands, and for giants. */
    private static final int MIN_Y = 70;
    private static final int MAX_Y = 250;
    private static final int GIANT_MIN_Y = 100;
    private static final int GIANT_MAX_Y = 210;
    /** Fragments float up to this many blocks above or below their giant. */
    private static final int FRAGMENT_Y_SPREAD = 25;

    /** Relief: tallest mountains and deepest lowlands (blocks), and the scale of the hills (blocks). */
    private static final double MOUNTAIN_HEIGHT = 30, LOWLAND_DEPTH = 7;
    private static final double RELIEF_SCALE = 46, RELIEF_DETAIL_SCALE = 17;
    /** Noise above this makes mountains, below that lowlands. */
    private static final double MOUNTAIN_FROM = 0.56, LOWLAND_BELOW = 0.36;

    /** The outline of a lobe bulges by up to this factor beyond its radius. */
    private static final double WOBBLE = 0.25;
    private static final double CENTER_WOBBLE = 0.15;
    /** Small-scale raggedness of the outline, as a share of the radius. */
    private static final double RAGGED = 0.08;
    /** The furthest a lobe's blocks can reach, as a multiple of its radius. */
    private static final double LOBE_REACH = (1 + WOBBLE) * (1 + RAGGED) + 0.01;

    /** Body: an inner lobe plus side lobes offset by up to this share of the island radius. */
    private static final double SIDE_LOBE_OFFSET_MAX = 0.5;
    private static final double SIDE_LOBE_RADIUS_MAX = 0.6;
    /** Fragments float this far from the centre, as a share of the island radius. */
    private static final double FRAGMENT_DISTANCE_MIN = 1.15;
    private static final double FRAGMENT_DISTANCE_MAX = 1.35;
    /** Fragments keep at least this many blocks from each other and from the island; tries per fragment. */
    private static final int FRAGMENT_GAP = 6, FRAGMENT_TRIES = 12;
    /** Fragment radius in blocks. */
    private static final int FRAGMENT_RADIUS_MIN = 4;
    private static final int FRAGMENT_RADIUS_MAX = 13;

    /** How far a body reaches, as a multiple of the island radius. */
    private static final double BODY_REACH = SIDE_LOBE_OFFSET_MAX + SIDE_LOBE_RADIUS_MAX * LOBE_REACH;

    /** Solid blocks from bottom to top, both inclusive. */
    public record Column(int bottom, int top) {}

    public interface CellSeed {
        long get(int cellX, int cellZ);
    }

    /** One roughly round piece of land. */
    private record Lobe(double x, double z, int y, double radius, double wobble, double depthScale, double hill,
                        double[] amps, double[] phases, double roughA, double roughB, double relief, long reliefSeed) {}

    /**
     * The main body of an island: where it is centred, the height of its rim, its radius, and
     * roughly how far its underside hangs below the rim at the deepest point.
     */
    public record IslandInfo(double x, double z, int y, double radius, double depth) {}

    /** The lobes are the main body first ({@code bodyLobes} of them), then the fragments. */
    private record Island(int cellX, int cellZ, long seed, List<Lobe> lobes, IslandInfo info, int bodyLobes) {}

    /** A small piece floating near a big island: centre, height of its top, radius. */
    public record Fragment(double x, double z, int y, double radius) {}

    private static final int[] HARMONICS = {2, 3, 5, 7};

    private final int spacing;
    private final int minRadius;
    private final int maxRadius;
    private final double giantChance;
    private final int giantMinRadius;
    private final int giantMaxRadius;
    private final int minGap;
    private final int spawnClearance;
    private final int centerRadius;
    private final int centerHoleRadius;
    /** Columns next to each other nearly always belong to the same island, so keep the last one. */
    private final ThreadLocal<Island> lastIsland = new ThreadLocal<>();

    public IslandLayout(int spacing, int minRadius, int maxRadius, double giantChance, int giantMinRadius,
                        int giantMaxRadius, int minGap, int spawnClearance, int centerRadius, int centerHoleRadius) {
        this.spacing = spacing;
        this.minRadius = minRadius;
        this.maxRadius = maxRadius;
        this.giantChance = giantChance;
        this.giantMinRadius = giantMinRadius;
        this.giantMaxRadius = giantMaxRadius;
        this.minGap = minGap;
        this.spawnClearance = spawnClearance;
        this.centerRadius = centerRadius;
        this.centerHoleRadius = centerHoleRadius;
        if (minRadius < 4 || maxRadius < minRadius || giantMinRadius < 4 || giantMaxRadius < giantMinRadius
                || minGap < 0 || giantChance < 0 || giantChance > 1 || centerHoleRadius >= centerRadius) {
            throw new IllegalArgumentException("Invalid island settings");
        }
        int room = spacing / 2 - minGap / 2;
        double widest = Math.max(maxRadius * BODY_REACH, Math.max(giantReach(giantMaxRadius), giantReach(centerRadius)));
        if (widest > room) {
            throw new IllegalArgumentException("Island settings do not fit: increase spacing or reduce radius/gap"
                    + " (spacing needs to be at least " + (int) Math.ceil(2 * widest + minGap) + ")");
        }
    }

    /** How far a giant and its fragments reach from its centre. */
    private static double giantReach(double radius) {
        return Math.max(radius * BODY_REACH, radius * FRAGMENT_DISTANCE_MAX + FRAGMENT_RADIUS_MAX * LOBE_REACH);
    }

    /** The grid cell an x or z coordinate belongs to. Biomes are chosen per cell too. */
    public static int cell(int blockCoordinate, int spacing) {
        return Math.floorDiv(blockCoordinate + spacing / 2, spacing);
    }

    /** @return the solid runs at this x/z from bottom to top, empty if it is open sky */
    public List<Column> columnsAt(int x, int z, CellSeed seeds) {
        int cellX = cell(x, spacing);
        int cellZ = cell(z, spacing);
        if (cellX == 0 && cellZ == 0 && (long) x * x + (long) z * z < (long) centerHoleRadius * centerHoleRadius) {
            return List.of();
        }
        Island island = island(cellX, cellZ, seeds.get(cellX, cellZ));
        if (island.lobes().isEmpty()) {
            return List.of();
        }

        List<Column> columns = new ArrayList<>(2);
        for (Lobe lobe : island.lobes()) {
            Column column = column(lobe, x, z);
            if (column != null) {
                columns.add(column);
            }
        }
        return merge(columns);
    }

    private Island island(int cellX, int cellZ, long seed) {
        Island cached = lastIsland.get();
        if (cached != null && cached.cellX() == cellX && cached.cellZ() == cellZ && cached.seed() == seed) {
            return cached;
        }
        Island island = buildIsland(cellX, cellZ, seed);
        lastIsland.set(island);
        return island;
    }

    /** @return the main body of the island in this cell, or null if the cell is empty */
    public IslandInfo islandInfo(int cellX, int cellZ, CellSeed seeds) {
        return island(cellX, cellZ, seeds.get(cellX, cellZ)).info();
    }

    /** The fragments floating around the island in this cell (only big islands have them). */
    public List<Fragment> fragments(int cellX, int cellZ, CellSeed seeds) {
        Island island = island(cellX, cellZ, seeds.get(cellX, cellZ));
        List<Fragment> fragments = new ArrayList<>();
        for (Lobe lobe : island.lobes().subList(island.bodyLobes(), island.lobes().size())) {
            fragments.add(new Fragment(lobe.x(), lobe.z(), lobe.y() + (int) Math.round(lobe.hill()), lobe.radius()));
        }
        return fragments;
    }

    public int spacing() {
        return spacing;
    }

    /**
     * The northernmost land of the central island's main body (fragments left out), as
     * {x, z, top}: the lowest z any of its columns has, and the highest top at that z.
     */
    public int[] centralNorth(CellSeed seeds) {
        Island island = buildIsland(0, 0, seeds.get(0, 0));
        Lobe body = island.lobes().get(0);
        int reach = (int) Math.ceil(body.radius() * LOBE_REACH);
        for (int z = -reach; z <= 0; z++) {
            int[] best = null;
            for (int x = -reach; x <= reach; x++) {
                Column column = column(body, x, z);
                if (column != null && (best == null || column.top() > best[2])) {
                    best = new int[]{x, z, column.top()};
                }
            }
            if (best != null) {
                return best;
            }
        }
        return new int[]{0, -centerRadius, CENTER_Y};
    }

    /** How far the central island and its fragments reach from 0,0, in blocks. */
    public double centralReach() {
        return giantReach(centerRadius);
    }

    private Island buildIsland(int cellX, int cellZ, long seed) {
        Random random = new Random(seed);
        if (cellX == 0 && cellZ == 0) {
            List<Lobe> lobes = new ArrayList<>();
            lobes.add(lobe(random, 0, 0, CENTER_Y, centerRadius, CENTER_WOBBLE, 0.5, 4));
            addFragments(random, lobes, 0, 0, CENTER_Y, centerRadius);
            return new Island(cellX, cellZ, seed, lobes, new IslandInfo(0, 0, CENTER_Y, centerRadius, centerRadius * 0.5), 1);
        }

        boolean giant = random.nextDouble() < giantChance;
        double radius = giant
                ? giantMinRadius + random.nextInt(giantMaxRadius - giantMinRadius + 1)
                : minRadius + random.nextInt(maxRadius - minRadius + 1);
        int centerY = giant
                ? GIANT_MIN_Y + random.nextInt(GIANT_MAX_Y - GIANT_MIN_Y + 1)
                : MIN_Y + random.nextInt(MAX_Y - MIN_Y + 1);
        double reach = giant ? giantReach(radius) : radius * BODY_REACH;
        int jitter = Math.max(0, (int) Math.floor(spacing / 2.0 - minGap / 2.0 - reach));

        int baseX = cellX * spacing;
        int baseZ = cellZ * spacing;
        double centerX = baseX + random.nextInt(2 * jitter + 1) - jitter;
        double centerZ = baseZ + random.nextInt(2 * jitter + 1) - jitter;

        // Push the island outward if its body would poke into the empty ring around the centre.
        double distance = Math.hypot(centerX, centerZ);
        double needed = spawnClearance + radius * BODY_REACH;
        if (distance < needed) {
            if (distance < 1) {
                return new Island(cellX, cellZ, seed, List.of(), null, 0);
            }
            centerX *= needed / distance;
            centerZ *= needed / distance;
            if (Math.abs(centerX - baseX) > jitter || Math.abs(centerZ - baseZ) > jitter) {
                return new Island(cellX, cellZ, seed, List.of(), null, 0);
            }
        }

        // Smaller islands are a bit deeper for their size, giants flatter.
        double depthScale = giant ? 0.6 : 0.8;
        // How rugged this island is: from nearly flat to fully mountainous.
        double relief = 0.2 + random.nextDouble() * 0.9;
        long reliefSeed = random.nextLong();
        List<Lobe> lobes = new ArrayList<>();
        lobes.add(withRelief(lobe(random, centerX, centerZ, centerY, radius * (0.65 + random.nextDouble() * 0.15),
                WOBBLE, depthScale, Math.max(1, radius * 0.06)), relief, reliefSeed));
        int sideLobes = 1 + random.nextInt(giant ? 4 : 3);
        for (int i = 0; i < sideLobes; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double offset = radius * (0.25 + random.nextDouble() * (SIDE_LOBE_OFFSET_MAX - 0.25));
            double lobeRadius = radius * (0.4 + random.nextDouble() * (SIDE_LOBE_RADIUS_MAX - 0.4));
            lobes.add(withRelief(lobe(random, centerX + Math.cos(angle) * offset, centerZ + Math.sin(angle) * offset,
                    centerY + random.nextInt(5) - 2, lobeRadius, WOBBLE, depthScale * 0.9,
                    Math.max(1, lobeRadius * 0.08)), relief, reliefSeed));
        }
        if (giant) {
            addFragments(random, lobes, centerX, centerZ, centerY, radius);
        }
        // The inner lobe is up to 0.8 of the radius, and its depth scales with that.
        return new Island(cellX, cellZ, seed, lobes,
                new IslandInfo(centerX, centerZ, centerY, radius, radius * 0.8 * depthScale), 1 + sideLobes);
    }

    /** Broken-off pieces around a big island, sometimes bunched on one side. */
    private void addFragments(Random random, List<Lobe> lobes, double centerX, double centerZ, int centerY,
                              double radius) {
        int bodyLobes = lobes.size();
        int fragments = 3 + random.nextInt(6);
        double clusterAngle = random.nextDouble() * Math.PI * 2;
        boolean clustered = random.nextBoolean();
        boolean central = Math.abs(centerX) < 1 && Math.abs(centerZ) < 1;
        for (int i = 0; i < fragments; i++) {
            // A few tries to find a spot clear of the island and of the other fragments.
            for (int attempt = 0; attempt < FRAGMENT_TRIES; attempt++) {
                double angle = clustered
                        ? clusterAngle + (random.nextDouble() - 0.5) * 1.8
                        : random.nextDouble() * Math.PI * 2;
                double offset = radius * (FRAGMENT_DISTANCE_MIN
                        + random.nextDouble() * (FRAGMENT_DISTANCE_MAX - FRAGMENT_DISTANCE_MIN));
                double fragmentRadius = FRAGMENT_RADIUS_MIN + random.nextInt(FRAGMENT_RADIUS_MAX - FRAGMENT_RADIUS_MIN + 1);
                double x = centerX + Math.cos(angle) * offset;
                double z = centerZ + Math.sin(angle) * offset;
                int y = centerY + random.nextInt(2 * FRAGMENT_Y_SPREAD + 1) - FRAGMENT_Y_SPREAD;
                Lobe fragment = lobe(random, x, z, y, fragmentRadius, WOBBLE, 1.1, Math.max(1, fragmentRadius * 0.08));
                if ((central || Math.hypot(x, z) - fragmentRadius * LOBE_REACH >= spawnClearance)
                        && clear(fragment, lobes, bodyLobes)) {
                    lobes.add(fragment);
                    break;
                }
            }
        }
    }

    /**
     * True if a new fragment keeps {@link #FRAGMENT_GAP} blocks from the other fragments and does
     * not touch the island's main body, so they never run together.
     */
    private static boolean clear(Lobe fragment, List<Lobe> lobes, int bodyLobes) {
        double reach = fragment.radius() * LOBE_REACH;
        for (int i = bodyLobes; i < lobes.size(); i++) {
            Lobe other = lobes.get(i);
            if (Math.hypot(fragment.x() - other.x(), fragment.z() - other.z()) < reach + other.radius() * LOBE_REACH + FRAGMENT_GAP) {
                return false;
            }
        }
        // Around its outline, with the gap, there must be none of the island's body.
        double ring = reach + FRAGMENT_GAP;
        for (int k = 0; k <= 24; k++) {
            double r = k == 24 ? 0 : ring;
            double angle = Math.PI * 2 * k / 24;
            int x = (int) Math.round(fragment.x() + Math.cos(angle) * r);
            int z = (int) Math.round(fragment.z() + Math.sin(angle) * r);
            for (int i = 0; i < bodyLobes; i++) {
                if (column(lobes.get(i), x, z) != null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Lobe lobe(Random random, double x, double z, int y, double radius, double wobble,
                             double depthScale, double hill) {
        double[] amps = new double[HARMONICS.length];
        double[] phases = new double[HARMONICS.length];
        double total = 0;
        for (int i = 0; i < amps.length; i++) {
            amps[i] = random.nextDouble();
            phases[i] = random.nextDouble() * Math.PI * 2;
            total += amps[i];
        }
        for (int i = 0; i < amps.length; i++) {
            amps[i] /= total;
        }
        return new Lobe(x, z, y, radius, wobble, depthScale, hill, amps, phases,
                random.nextDouble() * Math.PI * 2, random.nextDouble() * Math.PI * 2, 0, 0);
    }

    private static Lobe withRelief(Lobe l, double relief, long seed) {
        return new Lobe(l.x(), l.z(), l.y(), l.radius(), l.wobble(), l.depthScale(), l.hill(), l.amps(), l.phases(),
                l.roughA(), l.roughB(), relief, seed);
    }

    /**
     * Height added at x, z by the island's relief, before fading towards the edge: positive on
     * mountains, negative in lowlands, 0 on the plains between.
     */
    private static double relief(long seed, int x, int z) {
        double n = 0.7 * valueNoise(seed, x / RELIEF_SCALE, z / RELIEF_SCALE)
                + 0.3 * valueNoise(seed ^ 0x5DEECE66DL, x / RELIEF_DETAIL_SCALE, z / RELIEF_DETAIL_SCALE);
        if (n > MOUNTAIN_FROM) {
            double m = (n - MOUNTAIN_FROM) / (1 - MOUNTAIN_FROM);
            return MOUNTAIN_HEIGHT * Math.pow(m, 1.4) * 1.6;
        }
        if (n < LOWLAND_BELOW) {
            return -LOWLAND_DEPTH * (LOWLAND_BELOW - n) / LOWLAND_BELOW * 1.5;
        }
        return 0;
    }

    /** Smooth noise from 0 to 1: random values on a grid, blended between with a smooth curve. */
    private static double valueNoise(long seed, double x, double z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        double sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        double a = lattice(seed, x0, z0), b = lattice(seed, x0 + 1, z0);
        double c = lattice(seed, x0, z0 + 1), d = lattice(seed, x0 + 1, z0 + 1);
        return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz;
    }

    private static double lattice(long seed, int x, int z) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    private static Column column(Lobe lobe, int x, int z) {
        double dx = x - lobe.x();
        double dz = z - lobe.z();
        double distanceSq = dx * dx + dz * dz;
        double reach = lobe.radius() * LOBE_REACH;
        if (distanceSq >= reach * reach) {
            return null;
        }

        double angle = Math.atan2(dz, dx);
        double shape = 0;
        for (int i = 0; i < HARMONICS.length; i++) {
            shape += lobe.amps()[i] * Math.sin(HARMONICS[i] * angle + lobe.phases()[i]);
        }
        double edge = lobe.radius() * (1 + lobe.wobble() * shape);
        double ragged = RAGGED * Math.sin(x * 0.31 + lobe.roughA()) * Math.cos(z * 0.29 + lobe.roughB());
        double t = Math.sqrt(distanceSq) / edge - ragged;
        if (t >= 1) {
            return null;
        }
        t = Math.max(0, t);

        int top = lobe.y() + (int) Math.round(lobe.hill() * (1 - t * t));
        if (lobe.relief() > 0) {
            // Full relief in the middle, none at the edge, so the rim stays at the island's height.
            double fade = Math.min(1, (1 - t) / 0.45);
            fade = fade * fade * (3 - 2 * fade);
            top += (int) Math.round(relief(lobe.reliefSeed(), x, z) * lobe.relief() * fade);
        }
        double rough = Math.sin(x * 0.45 + lobe.roughA()) * Math.cos(z * 0.45 + lobe.roughB()) * 3;
        int depth = 2 + (int) Math.max(0, Math.round(
                lobe.radius() * lobe.depthScale() * Math.pow(1 - t, 1.2) + rough * (1 - t)));
        int bottom = Math.max(1, lobe.y() - depth);
        return new Column(bottom, Math.max(top, bottom + 2));
    }

    /** Joins runs that overlap or touch, and sorts them from bottom to top. */
    private static List<Column> merge(List<Column> columns) {
        if (columns.size() < 2) {
            return columns;
        }
        columns.sort((a, b) -> Integer.compare(a.bottom(), b.bottom()));
        List<Column> merged = new ArrayList<>(columns.size());
        Column current = columns.get(0);
        for (int i = 1; i < columns.size(); i++) {
            Column next = columns.get(i);
            if (next.bottom() <= current.top() + 1) {
                current = new Column(current.bottom(), Math.max(current.top(), next.top()));
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }
}
