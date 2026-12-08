package com.example.shatteredislands.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Cloud shapes, free of Minecraft classes.
 *
 * <p>Free clouds: the sky is a grid of {@link #CELL} square cells, each holding at most one cloud.
 * Most of them float around the height band where most islands are, the rest anywhere from
 * {@link #MIN_Y} to {@link #MAX_Y}.
 *
 * <p>Skirt clouds: every island also gets a few small clouds clinging to its underside.
 *
 * <p>No cloud comes near the central island (see IslandChunkGenerator).
 *
 * <p>A cloud is a cluster of flattened puffs with a flatter bottom than top. Its density
 * (0 = thinnest, 3 = thickest) follows its size: the more blocks it is made of, the less you
 * can see through it.
 */
public final class CloudLayout {
    private static final int CELL = 112;
    /** Share of cells that have a free cloud. */
    private static final double CHANCE = 0.55;
    private static final int MIN_Y = 140;
    private static final int MAX_Y = 320;
    /** Share of free clouds placed around the island band, centred on {@link #BAND_Y}. */
    private static final double BAND_SHARE = 0.65;
    private static final int BAND_Y = 160;
    private static final int BAND_SPREAD = 40;
    private static final int BAND_MIN_Y = 90;
    private static final int MIN_RADIUS = 6;
    private static final int MAX_RADIUS = 40;
    /** Puffs sit within this share of the cloud radius and are up to this share of it in size. */
    private static final double PUFF_SPREAD = 0.7;
    private static final double PUFF_RADIUS_MAX = 0.55;
    private static final int REACH = (int) Math.ceil(MAX_RADIUS * (PUFF_SPREAD + PUFF_RADIUS_MAX));
    /** Approximate block counts at which a cloud becomes density 1, 2 and 3. */
    private static final double[] DENSITY_VOLUMES = {600, 3000, 12000};

    public record Puff(double x, double y, double z, double radius, double squash) {}

    /** One cloud, with its density and its bounding box on the x/z plane. */
    public record Cloud(List<Puff> puffs, int density, int minX, int minZ, int maxX, int maxZ) {}

    private CloudLayout() {}

    /** Free clouds that may reach into the given x/z area (both corners inclusive). */
    public static List<Cloud> cloudsNear(int minX, int minZ, int maxX, int maxZ, IslandLayout.CellSeed seeds) {
        List<Cloud> clouds = new ArrayList<>();
        for (int cellX = Math.floorDiv(minX - REACH, CELL); cellX <= Math.floorDiv(maxX + REACH, CELL); cellX++) {
            for (int cellZ = Math.floorDiv(minZ - REACH, CELL); cellZ <= Math.floorDiv(maxZ + REACH, CELL); cellZ++) {
                Cloud cloud = freeCloud(cellX, cellZ, seeds.get(cellX, cellZ));
                if (cloud != null && overlaps(cloud, minX, minZ, maxX, maxZ)) {
                    clouds.add(cloud);
                }
            }
        }
        return clouds;
    }

    /** Skirt clouds of the islands near the given x/z area. */
    public static List<Cloud> skirtCloudsNear(int minX, int minZ, int maxX, int maxZ, IslandLayout islands,
                                              IslandLayout.CellSeed islandSeeds, IslandLayout.CellSeed cloudSeeds) {
        List<Cloud> clouds = new ArrayList<>();
        int spacing = islands.spacing();
        int margin = spacing / 2;
        for (int cellX = IslandLayout.cell(minX - margin, spacing); cellX <= IslandLayout.cell(maxX + margin, spacing); cellX++) {
            for (int cellZ = IslandLayout.cell(minZ - margin, spacing); cellZ <= IslandLayout.cell(maxZ + margin, spacing); cellZ++) {
                IslandLayout.IslandInfo island = islands.islandInfo(cellX, cellZ, islandSeeds);
                if (island == null) {
                    continue;
                }
                for (Cloud cloud : skirtClouds(island, cloudSeeds.get(cellX, cellZ))) {
                    if (overlaps(cloud, minX, minZ, maxX, maxZ)) {
                        clouds.add(cloud);
                    }
                }
            }
        }
        return clouds;
    }

    /** True if any part of the cloud's x/z bounding box is within {@code radius} of 0,0. */
    public static boolean within(Cloud cloud, double radius) {
        double nearestX = Math.max(cloud.minX(), Math.min(0, cloud.maxX()));
        double nearestZ = Math.max(cloud.minZ(), Math.min(0, cloud.maxZ()));
        return nearestX * nearestX + nearestZ * nearestZ < radius * radius;
    }

    private static boolean overlaps(Cloud cloud, int minX, int minZ, int maxX, int maxZ) {
        return cloud.maxX() >= minX && cloud.minX() <= maxX && cloud.maxZ() >= minZ && cloud.minZ() <= maxZ;
    }

    private static Cloud freeCloud(int cellX, int cellZ, long seed) {
        Random random = new Random(seed);
        if (random.nextDouble() >= CHANCE) {
            return null;
        }
        double centerX = cellX * CELL + random.nextDouble() * CELL;
        double centerZ = cellZ * CELL + random.nextDouble() * CELL;
        double centerY = random.nextDouble() < BAND_SHARE
                ? Math.max(BAND_MIN_Y, Math.min(MAX_Y, BAND_Y + random.nextGaussian() * BAND_SPREAD))
                : MIN_Y + random.nextDouble() * (MAX_Y - MIN_Y);
        // Small clouds are more common than big ones.
        double radius = MIN_RADIUS + Math.pow(random.nextDouble(), 1.6) * (MAX_RADIUS - MIN_RADIUS);
        return build(random, centerX, centerY, centerZ, radius);
    }

    /** A few small clouds clinging to the underside of an island, at different depths. */
    private static List<Cloud> skirtClouds(IslandLayout.IslandInfo island, long seed) {
        Random random = new Random(seed);
        int count = 2 + (int) (island.radius() / 25) + random.nextInt(3);
        List<Cloud> clouds = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // How far down the underside, as a share of its depth; the underside narrows going down.
            double down = 0.15 + random.nextDouble() * 0.45;
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = island.radius() * (0.8 - 0.55 * down) + random.nextDouble() * 4;
            double radius = 4 + random.nextDouble() * 5 + island.radius() * 0.04;
            clouds.add(build(random,
                    island.x() + Math.cos(angle) * distance,
                    island.y() - island.depth() * down,
                    island.z() + Math.sin(angle) * distance,
                    radius));
        }
        return clouds;
    }

    private static Cloud build(Random random, double centerX, double centerY, double centerZ, double radius) {
        // Stretch some clouds along one direction.
        double stretch = 1 + random.nextDouble() * 1.2;
        double angle = random.nextDouble() * Math.PI;

        int puffCount = 3 + (int) (radius / 4) + random.nextInt(4);
        List<Puff> puffs = new ArrayList<>(puffCount);
        double volume = 0;
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < puffCount; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            double d = Math.sqrt(random.nextDouble()) * radius * PUFF_SPREAD;
            double along = Math.cos(a) * d;
            double across = Math.sin(a) * d / stretch;
            double x = centerX + along * Math.cos(angle) - across * Math.sin(angle);
            double z = centerZ + along * Math.sin(angle) + across * Math.cos(angle);
            double puffRadius = Math.max(3, radius * (0.25 + random.nextDouble() * (PUFF_RADIUS_MAX - 0.25)));
            double y = centerY + (random.nextDouble() - 0.4) * puffRadius * 0.4;
            double squash = 0.35 + random.nextDouble() * 0.2;
            puffs.add(new Puff(x, y, z, puffRadius, squash));
            // Half-ellipsoid volumes above and below the puff's centre; overlaps make this an overestimate.
            volume += 2.0 / 3.0 * Math.PI * puffRadius * puffRadius * puffRadius * squash * (1 + 0.45);
            minX = Math.min(minX, x - puffRadius);
            minZ = Math.min(minZ, z - puffRadius);
            maxX = Math.max(maxX, x + puffRadius);
            maxZ = Math.max(maxZ, z + puffRadius);
        }
        int density = 0;
        while (density < DENSITY_VOLUMES.length && volume >= DENSITY_VOLUMES[density]) {
            density++;
        }
        return new Cloud(puffs, density, (int) Math.floor(minX), (int) Math.floor(minZ),
                (int) Math.ceil(maxX), (int) Math.ceil(maxZ));
    }

    /** Adds the cloud runs at this x/z to {@code out}, each as {bottom, top} inclusive. */
    public static void runsAt(Cloud cloud, int x, int z, List<int[]> out) {
        if (x < cloud.minX() || x > cloud.maxX() || z < cloud.minZ() || z > cloud.maxZ()) {
            return;
        }
        for (Puff puff : cloud.puffs()) {
            double dx = x + 0.5 - puff.x();
            double dz = z + 0.5 - puff.z();
            double left = puff.radius() * puff.radius() - dx * dx - dz * dz;
            if (left <= 0) {
                continue;
            }
            double half = Math.sqrt(left) * puff.squash();
            int bottom = (int) Math.round(puff.y() - half * 0.45);
            int top = (int) Math.round(puff.y() + half);
            if (top >= bottom) {
                out.add(new int[]{bottom, top});
            }
        }
    }
}
