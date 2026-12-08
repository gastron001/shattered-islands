package com.example.shatteredislands.world;

import com.example.shatteredislands.ModBlocks;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.landmarks.Ruins;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.Sunstone;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class IslandChunkGenerator extends ChunkGenerator {
    public static final MapCodec<IslandChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource),
            Codec.INT.fieldOf("spacing").forGetter(g -> g.spacing),
            Codec.INT.fieldOf("min_radius").forGetter(g -> g.minRadius),
            Codec.INT.fieldOf("max_radius").forGetter(g -> g.maxRadius),
            Codec.DOUBLE.optionalFieldOf("giant_chance", 0.3).forGetter(g -> g.giantChance),
            Codec.INT.optionalFieldOf("giant_min_radius", 70).forGetter(g -> g.giantMinRadius),
            Codec.INT.optionalFieldOf("giant_max_radius", 100).forGetter(g -> g.giantMaxRadius),
            Codec.INT.fieldOf("min_gap").forGetter(g -> g.minGap),
            Codec.INT.optionalFieldOf("spawn_clearance", 300).forGetter(g -> g.spawnClearance),
            Codec.INT.optionalFieldOf("center_radius", 100).forGetter(g -> g.centerRadius),
            Codec.INT.optionalFieldOf("center_hole_radius", 20).forGetter(g -> g.centerHoleRadius),
            Codec.BOOL.optionalFieldOf("clouds", true).forGetter(g -> g.clouds)
    ).apply(instance, IslandChunkGenerator::new));

    private static final ResourceLocation RANDOM_ID =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "islands");
    /** No cloud comes closer than this to the central island's farthest fragment, in blocks. */
    private static final double CENTRAL_CLOUD_MARGIN = 16;
    private static final ResourceLocation CLOUD_RANDOM_ID =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "clouds");
    private static final ResourceLocation SOLARIUM_RANDOM_ID =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "solarium");

    /**
     * Solarium ore, very rare: one try per chunk that comes off only {@link #SOLARIUM_CHANCE} of the
     * time, at a random spot in the chunk and a random height in the island rock there (none if the
     * spot is open sky), a vein of 1 to {@link #SOLARIUM_VEIN} blocks, always wrapped in a pocket of
     * sunstone, so it is only ever found in sunstone. About 0.7 ore per chunk of island rock at most.
     */
    private static final int SOLARIUM_TRIES = 1, SOLARIUM_VEIN = 3;
    private static final double SOLARIUM_CHANCE = 0.35;
    private static final int SOLARIUM_MIN_Y = 0, SOLARIUM_MAX_Y = 280;
    private static final double SOLARIUM_POCKET = 2.2;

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
    private final boolean clouds;
    private final IslandLayout layout;

    public IslandChunkGenerator(BiomeSource biomes, int spacing, int minRadius, int maxRadius, double giantChance,
                                int giantMinRadius, int giantMaxRadius, int minGap, int spawnClearance,
                                int centerRadius, int centerHoleRadius, boolean clouds) {
        super(biomes);
        this.clouds = clouds;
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
        this.layout = new IslandLayout(spacing, minRadius, maxRadius, giantChance, giantMinRadius, giantMaxRadius,
                minGap, spawnClearance, centerRadius, centerHoleRadius);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public int spacing() {
        return spacing;
    }

    /** The main body of the island in this cell, or null if the cell is empty. */
    public IslandLayout.IslandInfo islandInfo(int cellX, int cellZ, RandomState randomState) {
        PositionalRandomFactory factory = randomState.getOrCreateRandomFactory(RANDOM_ID);
        return layout.islandInfo(cellX, cellZ, (cx, cz) -> factory.at(cx, 0, cz).nextLong());
    }

    /** The fragments floating around the island in this cell. */
    public List<IslandLayout.Fragment> fragments(int cellX, int cellZ, RandomState randomState) {
        PositionalRandomFactory factory = randomState.getOrCreateRandomFactory(RANDOM_ID);
        return layout.fragments(cellX, cellZ, (cx, cz) -> factory.at(cx, 0, cz).nextLong());
    }

    public int centerRadius() {
        return centerRadius;
    }

    public int centerHoleRadius() {
        return centerHoleRadius;
    }

    private volatile int[] centralNorth;

    /** The northernmost land of the central island's main body, as {x, z, top}; see IslandLayout. */
    public int[] centralNorth(RandomState randomState) {
        int[] north = centralNorth;
        if (north == null) {
            PositionalRandomFactory factory = randomState.getOrCreateRandomFactory(RANDOM_ID);
            north = layout.centralNorth((cellX, cellZ) -> factory.at(cellX, 0, cellZ).nextLong());
            centralNorth = north;
        }
        return north;
    }

    /** @return the solid runs the generator puts at this x/z, from bottom to top */
    public List<IslandLayout.Column> columns(int x, int z, RandomState randomState) {
        PositionalRandomFactory factory = randomState.getOrCreateRandomFactory(RANDOM_ID);
        return layout.columnsAt(x, z, (cellX, cellZ) -> {
            RandomSource random = factory.at(cellX, 0, cellZ);
            return random.nextLong();
        });
    }

    private static BlockState blockAt(int x, int y, int z, int top) {
        return blockAt(x, y, z, top, false);
    }

    private static BlockState blockAt(int x, int y, int z, int top, boolean cracked) {
        if (y == top) {
            return Blocks.GRASS_BLOCK.defaultBlockState();
        }
        if (y >= top - 3) {
            return CrackedBlock.state(Blocks.DIRT, cracked);
        }
        return CrackedBlock.state(rockAt(x, y, z).getBlock(), cracked);
    }

    /**
     * Cracks: the world broke apart at the islands' edges, so blocks there are cracked, the more
     * often the nearer the open air beside or below them (the sides and the hanging underside,
     * not the top), up to {@link #CRACK_REACH} blocks in. Near the rift every block is cracked,
     * as everywhere used to be (and the cracked models still pick their own pattern).
     */
    private static final int CRACK_REACH = 4;
    private static final double CRACK_AT_EDGE = 0.9;
    /** Blocks beyond the edge of the Rift Barrens that are still all cracked, where its colour fades out. */
    private static final int RIFT_CRACK_MARGIN = 12;

    /**
     * For each column of the chunk, per distance k (1..CRACK_REACH): the lowest top and the highest
     * bottom of the land around it within k blocks, so a block at y is near the edge at k if its
     * neighbours there end below it or start above it. A neighbour with no land beside this
     * column's run counts as ending below everything.
     */
    @SuppressWarnings("unchecked")
    private int[][][] edgeProfile(ChunkAccess chunk, RandomState randomState) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX(), minZ = chunkPos.getMinBlockZ(), r = CRACK_REACH, size = 16 + 2 * r;
        List<IslandLayout.Column>[] around = new List[size * size];
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                around[i * size + j] = columns(minX - r + i, minZ - r + j, randomState);
            }
        }
        int[][][] profile = new int[256][][];
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                List<IslandLayout.Column> own = around[(lx + r) * size + lz + r];
                if (own.isEmpty()) {
                    continue;
                }
                int[][] perRun = new int[own.size()][];
                for (int c = 0; c < own.size(); c++) {
                    IslandLayout.Column run = own.get(c);
                    // lowTop[k], highBottom[k]: interleaved as {lowTop1, highBottom1, lowTop2, ...}.
                    int[] limits = new int[2 * (r + 1)];
                    for (int k = 1; k <= r; k++) {
                        limits[2 * k] = Integer.MAX_VALUE;
                        limits[2 * k + 1] = Integer.MIN_VALUE;
                    }
                    for (int dx = -r; dx <= r; dx++) {
                        for (int dz = -r; dz <= r; dz++) {
                            int d2 = dx * dx + dz * dz;
                            if (d2 == 0 || d2 > r * r) {
                                continue;
                            }
                            int k = (int) Math.ceil(Math.sqrt(d2));
                            // No land there: open air beside the whole run (the island's rim). Land
                            // there: only its underside counts (its top being lower is just a slope).
                            int top = Integer.MIN_VALUE, bottom = Integer.MAX_VALUE;
                            for (IslandLayout.Column n : around[(lx + r + dx) * size + lz + r + dz]) {
                                if (n.bottom() <= run.top() && n.top() >= run.bottom()) {
                                    top = Integer.MAX_VALUE;
                                    bottom = n.bottom();
                                    break;
                                }
                            }
                            for (int kk = k; kk <= r; kk++) {
                                limits[2 * kk] = Math.min(limits[2 * kk], top);
                                limits[2 * kk + 1] = Math.max(limits[2 * kk + 1], bottom);
                            }
                        }
                    }
                    perRun[c] = limits;
                }
                profile[lx * 16 + lz] = perRun;
            }
        }
        return profile;
    }

    /** Whether the block at y of this run is cracked: see {@link #CRACK_REACH}. */
    private static boolean cracked(int[] limits, int x, int y, int z) {
        for (int k = 1; k <= CRACK_REACH; k++) {
            if (y > limits[2 * k] || y < limits[2 * k + 1]) {
                double chance = CRACK_AT_EDGE * (1 - (k - 1) / (double) CRACK_REACH);
                return (mix(x * 0x2545F4914F6CDD1DL ^ y * 0x9E3779B97F4A7C15L ^ z * 0x632BE59BD9B4E019L) >>> 11)
                        / (double) (1L << 53) < chance;
            }
        }
        return false;
    }

    /**
     * Sunstone veins in island rock. The rock is split into cubes of {@code cell} blocks; one in
     * {@code oneIn} cubes holds a small vein (a ragged blob of about {@code radius} blocks) at a
     * spot inside it.
     */
    private static final int SUNSTONE_CELL = 8, SUNSTONE_ONE_IN = 9;
    private static final double SUNSTONE_RADIUS = 1.8;

    private static boolean vein(int x, int y, int z, int cell, int oneIn, double radius, long salt) {
        int cx = Math.floorDiv(x, cell), cy = Math.floorDiv(y, cell), cz = Math.floorDiv(z, cell);
        long h = mix(cx * 0x9E3779B97F4A7C15L ^ cy * 0xC2B2AE3D27D4EB4FL ^ cz * 0x165667B19E3779F9L ^ salt);
        if (Math.floorMod(h, (long) oneIn) != 0) {
            return false;
        }
        double room = cell - 2 * (radius + 1);
        double vx = cx * cell + radius + 1 + room * ((h >>> 8 & 0xFF) / 255.0);
        double vy = cy * cell + radius + 1 + room * ((h >>> 16 & 0xFF) / 255.0);
        double vz = cz * cell + radius + 1 + room * ((h >>> 24 & 0xFF) / 255.0);
        double dx = x + 0.5 - vx, dy = y + 0.5 - vy, dz = z + 0.5 - vz;
        double ragged = 0.6 + 0.8 * ((mix(x * 31L + y * 1237L + z * 92821L + salt) >>> 40 & 0xFF) / 255.0);
        return dx * dx + dy * dy + dz * dz < radius * radius * ragged;
    }

    private static long mix(long h) {
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        h *= 0x94D049BB133111EBL;
        return h ^ (h >>> 32);
    }

    /**
     * The rock of the island bases: mostly sky stone, with blobs of sky andesite (smooth
     * 3D waves, so they form patches like vanilla andesite) and a scattering of sky cobblestone.
     */
    private static BlockState rockAt(int x, int y, int z) {
        if (vein(x, y, z, SUNSTONE_CELL, SUNSTONE_ONE_IN, SUNSTONE_RADIUS, 0x5D7L)) {
            return Sunstone.SUNSTONE.get().defaultBlockState();
        }
        double blob = Math.sin(x * 0.19 + y * 0.07) * Math.sin(y * 0.23 - z * 0.05)
                + Math.sin(z * 0.17 + x * 0.06) * Math.sin(y * 0.13 + 1.7);
        if (blob > 0.75) {
            return Blocks.ANDESITE.defaultBlockState();
        }
        long h = (x * 3129871L) ^ (z * 116129781L) ^ (y * 0x5DEECE66DL);
        h = h * h * 42317861L + h * 11L;
        if (((h >>> 16) & 15) == 0) {
            return Blocks.COBBLESTONE.defaultBlockState();
        }
        return Blocks.STONE.defaultBlockState();
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState,
                                                        StructureManager structures, ChunkAccess chunk) {
        Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        ChunkPos chunkPos = chunk.getPos();
        int[][][] edges = edgeProfile(chunk, randomState);
        IslandBiomeSource biomes = getBiomeSource() instanceof IslandBiomeSource source ? source : null;

        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                int x = chunkPos.getMinBlockX() + localX;
                int z = chunkPos.getMinBlockZ() + localZ;
                boolean rift = biomes != null && biomes.nearRift(x, z, RIFT_CRACK_MARGIN);
                List<IslandLayout.Column> runs = columns(x, z, randomState);
                for (int c = 0; c < runs.size(); c++) {
                    IslandLayout.Column column = runs.get(c);
                    int[] limits = edges[localX * 16 + localZ][c];
                    for (int y = column.bottom(); y <= column.top(); y++) {
                        BlockState state = blockAt(x, y, z, column.top(), rift || cracked(limits, x, y, z));
                        chunk.setBlockState(pos.set(x, y, z), state, false);
                        ocean.update(localX, y, localZ, state);
                        surface.update(localX, y, localZ, state);
                    }
                }
            }
        }
        placeSolarium(chunk, randomState);
        Bridges.place(chunk, this, randomState, ocean, surface);
        if (clouds) {
            placeClouds(chunk, randomState, surface);
        }
        // After the clouds, so none drift into the houses.
        Ruins.place(chunk, this, randomState, ocean, surface);
        return CompletableFuture.completedFuture(chunk);
    }

    private static boolean isRock(BlockState state) {
        return state.is(Blocks.STONE) || state.is(Blocks.ANDESITE) || state.is(Blocks.COBBLESTONE)
                || state.is(ModBlocks.SHATTERED_STONE.get()) || state.is(ModBlocks.SHATTERED_ANDESITE.get())
                || state.is(ModBlocks.SHATTERED_COBBLESTONE.get()) || state.is(Sunstone.SUNSTONE.get());
    }

    /** See {@link #SOLARIUM_TRIES}. Stays inside this chunk. */
    private static void placeSolarium(ChunkAccess chunk, RandomState randomState) {
        ChunkPos chunkPos = chunk.getPos();
        RandomSource random = randomState.getOrCreateRandomFactory(SOLARIUM_RANDOM_ID).at(chunkPos.x, 0, chunkPos.z);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState sunstone = Sunstone.SUNSTONE.get().defaultBlockState();
        BlockState ore = Solarium.SOLARIUM_ORE.get().defaultBlockState();
        for (int i = 0; i < SOLARIUM_TRIES; i++) {
            if (random.nextDouble() >= SOLARIUM_CHANCE) {
                continue;
            }
            int x = chunkPos.getMinBlockX() + random.nextInt(16);
            int z = chunkPos.getMinBlockZ() + random.nextInt(16);
            // A height inside the island rock at that spot, if there is any.
            List<Integer> rock = new java.util.ArrayList<>();
            for (int ry = Math.max(SOLARIUM_MIN_Y, chunk.getMinBuildHeight()); ry <= Math.min(SOLARIUM_MAX_Y, chunk.getMaxBuildHeight() - 1); ry++) {
                if (isRock(chunk.getBlockState(pos.set(x, ry, z)))) {
                    rock.add(ry);
                }
            }
            if (rock.isEmpty()) {
                continue;
            }
            int y = rock.get(random.nextInt(rock.size()));
            // The sunstone pocket.
            int reach = (int) Math.ceil(SOLARIUM_POCKET);
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dy = -reach; dy <= reach; dy++) {
                    for (int dz = -reach; dz <= reach; dz++) {
                        double limit = SOLARIUM_POCKET * (0.75 + 0.35 * random.nextDouble());
                        if (dx * dx + dy * dy + dz * dz > limit * limit
                                || (x + dx) >> 4 != chunkPos.x || (z + dz) >> 4 != chunkPos.z) {
                            continue;
                        }
                        pos.set(x + dx, y + dy, z + dz);
                        if (isRock(chunk.getBlockState(pos))) {
                            chunk.setBlockState(pos, sunstone, false);
                        }
                    }
                }
            }
            // The vein: a short random walk through the pocket's middle.
            int vx = x, vy = y, vz = z;
            int size = 1 + random.nextInt(SOLARIUM_VEIN);
            for (int n = 0; n < size; n++) {
                if (vx >> 4 == chunkPos.x && vz >> 4 == chunkPos.z
                        && chunk.getBlockState(pos.set(vx, vy, vz)).is(Sunstone.SUNSTONE.get())) {
                    chunk.setBlockState(pos, ore, false);
                }
                switch (random.nextInt(6)) {
                    case 0 -> vx++;
                    case 1 -> vx--;
                    case 2 -> vy++;
                    case 3 -> vy--;
                    case 4 -> vz++;
                    default -> vz--;
                }
            }
        }
    }

    /**
     * A cloud's own density, shifted one step thinner or thicker in soft patches so the same
     * cloud is not evenly see-through everywhere.
     */
    private static int cloudDensity(int base, int x, int y, int z) {
        double n = Math.sin(x * 0.29 + y * 0.53 + z * 0.11) * Math.sin(z * 0.31 - y * 0.27 + x * 0.07)
                + 0.35 * Math.sin(x * 0.83 - z * 0.67 + y * 0.9);
        int shift = n > 0.5 ? 1 : n < -0.5 ? -1 : 0;
        return Math.max(0, Math.min(CloudBlock.MAX_DENSITY, base + shift));
    }

    /** Fills cloud shapes with cloud blocks wherever the islands left air. */
    private void placeClouds(ChunkAccess chunk, RandomState randomState, Heightmap surface) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        PositionalRandomFactory factory = randomState.getOrCreateRandomFactory(CLOUD_RANDOM_ID);
        PositionalRandomFactory islandFactory = randomState.getOrCreateRandomFactory(RANDOM_ID);
        List<CloudLayout.Cloud> nearby = new java.util.ArrayList<>(CloudLayout.cloudsNear(minX, minZ, minX + 15, minZ + 15,
                (cellX, cellZ) -> factory.at(cellX, 1, cellZ).nextLong()));
        nearby.addAll(CloudLayout.skirtCloudsNear(minX, minZ, minX + 15, minZ + 15, layout,
                (cellX, cellZ) -> islandFactory.at(cellX, 0, cellZ).nextLong(),
                (cellX, cellZ) -> factory.at(cellX, 2, cellZ).nextLong()));
        // Keep the central island, its fragments and the rift free of clouds.
        double clear = layout.centralReach() + CENTRAL_CLOUD_MARGIN;
        nearby.removeIf(c -> CloudLayout.within(c, clear));
        if (nearby.isEmpty()) {
            return;
        }

        BlockState[] cloudStates = new BlockState[CloudBlock.MAX_DENSITY + 1];
        for (int d = 0; d <= CloudBlock.MAX_DENSITY; d++) {
            cloudStates[d] = ModBlocks.CLOUD.get().defaultBlockState().setValue(CloudBlock.DENSITY, d);
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<int[]> runs = new java.util.ArrayList<>();
        List<CloudLayout.Cloud> owners = new java.util.ArrayList<>();
        int lowest = chunk.getMinBuildHeight();
        int highest = chunk.getMaxBuildHeight() - 1;
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                runs.clear();
                owners.clear();
                for (CloudLayout.Cloud c : nearby) {
                    int before = runs.size();
                    CloudLayout.runsAt(c, minX + localX, minZ + localZ, runs);
                    for (int i = before; i < runs.size(); i++) {
                        owners.add(c);
                    }
                }
                for (int i = 0; i < runs.size(); i++) {
                    int[] run = runs.get(i);
                    int base = owners.get(i).density();
                    for (int y = Math.max(run[0], lowest); y <= Math.min(run[1], highest); y++) {
                        pos.set(minX + localX, y, minZ + localZ);
                        if (chunk.getBlockState(pos).isAir()) {
                            BlockState cloud = cloudStates[cloudDensity(base, minX + localX, y, minZ + localZ)];
                            chunk.setBlockState(pos, cloud, false);
                            surface.update(localX, y, localZ, cloud);
                        }
                    }
                }
            }
        }
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState randomState) {
        List<IslandLayout.Column> columns = columns(x, z, randomState);
        return columns.isEmpty() ? level.getMinBuildHeight() : columns.get(columns.size() - 1).top() + 1;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
        BlockState[] states = new BlockState[level.getHeight()];
        Arrays.fill(states, Blocks.AIR.defaultBlockState());
        for (IslandLayout.Column column : columns(x, z, randomState)) {
            for (int y = column.bottom(); y <= column.top(); y++) {
                states[y - level.getMinBuildHeight()] = blockAt(x, y, z, column.top());
            }
        }
        return new NoiseColumn(level.getMinBuildHeight(), states);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
        ChunkPos chunkPos = region.getCenter();
        Holder<Biome> biome = region.getBiome(chunkPos.getWorldPosition().atY(region.getMaxBuildHeight() - 1));
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(RandomSupport.generateUniqueSeed()));
        random.setDecorationSeed(region.getSeed(), chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());
        NaturalSpawner.spawnMobsForChunkGeneration(region, biome, chunkPos, random);
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState randomState, BiomeManager biomes,
                             StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {
        // No caves.
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState randomState,
                             ChunkAccess chunk) {
        // Grass and dirt are placed in fillFromNoise.
    }

    @Override
    public int getGenDepth() {
        return 384;
    }

    @Override
    public int getSeaLevel() {
        return 63;
    }

    @Override
    public int getMinY() {
        return 0;
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState randomState, BlockPos pos) {
    }
}
