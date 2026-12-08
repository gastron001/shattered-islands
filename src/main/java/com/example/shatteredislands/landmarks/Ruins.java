package com.example.shatteredislands.landmarks;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.world.IslandChunkGenerator;
import com.example.shatteredislands.world.IslandLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What is left of the people who lived on the islands before they broke apart. Nobody lives
 * there now: no villagers, no beds, only what they left behind.
 * <ul>
 *   <li>Houses, after the plains villagers' (a cobblestone footing, plank walls between log
 *       corners, glass windows, a door, a gabled roof of stairs), small or long, alone or a few
 *       together as a hamlet. Each is either worn down, as a zombie village is (mossy footing,
 *       cobwebs, windows and planks gone, the door fallen out), or destroyed (walls fallen in,
 *       the roof mostly gone, rubble all around). A chest or barrel of what was left.</li>
 *   <li>Shelters dug into the side of an island's mountain, under rock, a path leading up to
 *       them: a stone-walled room with a timber roof, an old campfire and a barrel.</li>
 *   <li>A stretch of castle wall: three thick and crenellated, with arrow slits and the stub of
 *       a tower at one end, broken off at the other, mossy and cracked, rubble at its foot.</li>
 * </ul>
 * Like the bridges (see Bridges), each island's ruins are planned once, the same whichever chunk
 * generates first, and each chunk places its own part. On the central island only the rift's
 * pillars (see Landmarks). Ponds keep off them (see #occupied).
 */
public final class Ruins {
    private static final ResourceLocation RANDOM_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "ruins");
    /** Chances per island: a hamlet of houses, else a lone house; a castle wall; a mountain shelter. */
    private static final double HAMLET = 0.35, LONE_HOUSE = 0.5, WALL = 0.25, GIANT_WALL = 0.5, SHELTER = 0.65;
    /** Ground at least this much above the island's rim counts as a mountain, for a shelter. */
    private static final int MOUNTAIN_FROM = 12;
    /** Keep this far in from the island's edge, and from each other. */
    private static final int EDGE_MARGIN = 5, SPACING = 3;
    /** Ground under a house may differ this much at most (a footing makes up the rest). */
    private static final int HOUSE_STEP = 3;

    /** A block to place, with its block entity's data if it has one. */
    record Placed(int x, int y, int z, BlockState state, CompoundTag entity) {}

    private record Key(int cellX, int cellZ, long seed) {}

    record Rect(int x0, int z0, int x1, int z1) {
        boolean overlaps(Rect o, int gap) {
            return x0 - gap <= o.x1 && o.x0 <= x1 + gap && z0 - gap <= o.z1 && o.z0 <= z1 + gap;
        }
    }

    enum Wood {
        OAK(Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_DOOR),
        SPRUCE(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_DOOR),
        BIRCH(Blocks.BIRCH_PLANKS, Blocks.BIRCH_LOG, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BIRCH_DOOR);

        final Block planks, log, stairs, slab, door;

        Wood(Block planks, Block log, Block stairs, Block slab, Block door) {
            this.planks = planks;
            this.log = log;
            this.stairs = stairs;
            this.slab = slab;
            this.door = door;
        }
    }

    /** One island's ruins: the blocks, and every column they touch (so ponds keep off them). */
    private record Plan(List<Placed> blocks, java.util.Set<Long> columns) {
        static Plan of(List<Placed> blocks) {
            java.util.Set<Long> columns = new java.util.HashSet<>();
            for (Placed placed : blocks) {
                columns.add(ChunkPos.asLong(placed.x(), placed.z()));
            }
            return new Plan(blocks, columns);
        }
    }

    private static final Map<Key, Plan> CACHE = new ConcurrentHashMap<>();
    /** With -Dshatteredislands.debugRuins=true, each ruin is logged where it is planned. */
    private static final boolean DEBUG = Boolean.getBoolean("shatteredislands.debugRuins");

    private Ruins() {}

    /** Places the parts of the ruins that fall in this chunk. */
    public static void place(ChunkAccess chunk, IslandChunkGenerator generator, RandomState randomState, Heightmap... heightmaps) {
        ChunkPos pos = chunk.getPos();
        int cx = IslandLayout.cell(pos.getMiddleBlockX(), generator.spacing());
        int cz = IslandLayout.cell(pos.getMiddleBlockZ(), generator.spacing());
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Placed placed : plan(generator, randomState, cx, cz).blocks()) {
            if (placed.x() >> 4 != pos.x || placed.z() >> 4 != pos.z
                    || placed.y() < chunk.getMinBuildHeight() || placed.y() >= chunk.getMaxBuildHeight()) {
                continue;
            }
            at.set(placed.x(), placed.y(), placed.z());
            if (placed.state().isAir() && chunk.getBlockState(at).isAir()) {
                continue;
            }
            chunk.setBlockState(at, placed.state(), false);
            if (placed.entity() != null) {
                CompoundTag tag = placed.entity().copy();
                tag.putInt("x", placed.x());
                tag.putInt("y", placed.y());
                tag.putInt("z", placed.z());
                chunk.setBlockEntityNbt(tag);
            } else if (placed.state().hasBlockEntity()) {
                // None is made for a block set in a chunk being generated; without one, what is drawn by
                // its renderer (the skeleton) is not there to see. "DUMMY": a new one, as vanilla does.
                CompoundTag tag = new CompoundTag();
                tag.putString("id", "DUMMY");
                tag.putInt("x", placed.x());
                tag.putInt("y", placed.y());
                tag.putInt("z", placed.z());
                chunk.setBlockEntityNbt(tag);
            }
            for (Heightmap heightmap : heightmaps) {
                heightmap.update(placed.x() & 15, placed.y(), placed.z() & 15, placed.state());
            }
        }
    }

    /**
     * Whether any ruin stands (or was cleared for one) on a column in this box, at any height: a
     * pond is not dug there, so ruins always win over ponds.
     */
    public static boolean occupied(IslandChunkGenerator generator, RandomState randomState, int x0, int z0, int x1, int z1) {
        java.util.Set<Long> cells = new java.util.HashSet<>();
        for (int x : new int[]{x0, x1}) {
            for (int z : new int[]{z0, z1}) {
                cells.add(ChunkPos.asLong(IslandLayout.cell(x, generator.spacing()), IslandLayout.cell(z, generator.spacing())));
            }
        }
        for (long cell : cells) {
            java.util.Set<Long> columns = plan(generator, randomState, ChunkPos.getX(cell), ChunkPos.getZ(cell)).columns();
            if (columns.isEmpty()) {
                continue;
            }
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    if (columns.contains(ChunkPos.asLong(x, z))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static Plan plan(IslandChunkGenerator generator, RandomState randomState, int cellX, int cellZ) {
        long seed = randomState.getOrCreateRandomFactory(RANDOM_ID).at(cellX, 0, cellZ).nextLong();
        Key key = new Key(cellX, cellZ, seed);
        Plan cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        List<Placed> built;
        try {
            built = new Planner(generator, randomState, cellX, cellZ, seed).build();
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Shattered Islands: could not lay out the ruins of cell {},{}", cellX, cellZ, e);
            built = List.of();
        }
        if (CACHE.size() > 1024) {
            CACHE.clear();
        }
        Plan plan = Plan.of(built);
        CACHE.put(key, plan);
        return plan;
    }

    /** Lays out the ruins of one island. */
    static final class Planner {
        final IslandChunkGenerator generator;
        final RandomState randomState;
        final IslandLayout.IslandInfo island;
        final RandomSource random;
        private final Map<Long, Placed> blocks = new LinkedHashMap<>();
        final List<Rect> taken = new ArrayList<>();
        private final Map<Long, Integer> groundCache = new java.util.HashMap<>();
        private final boolean central;
        final int cellX, cellZ;

        Planner(IslandChunkGenerator generator, RandomState randomState, int cellX, int cellZ, long seed) {
            this.cellX = cellX;
            this.cellZ = cellZ;
            this.generator = generator;
            this.randomState = randomState;
            this.island = generator.islandInfo(cellX, cellZ, randomState);
            this.random = RandomSource.create(seed);
            this.central = cellX == 0 && cellZ == 0;
        }

        List<Placed> build() {
            if (island == null) {
                return List.of();
            }
            if (central) {
                Landmarks.riftPillars(this);  // and nothing else there
                return List.copyOf(blocks.values());
            }
            // One of the three landmarks, on its own island: it comes first, and no other ruins but a shelter.
            Landmarks.Kind landmark = Landmarks.kindAt(generator, randomState, cellX, cellZ);
            if (landmark != null) {
                Landmarks.build(this, landmark);
            }
            boolean giant = !generator.fragments(cellX, cellZ, randomState).isEmpty();  // only giants have fragments
            if (random.nextDouble() < SHELTER) {
                shelter();
            }
            if (landmark != null) {
                return List.copyOf(blocks.values());
            }
            if (random.nextDouble() < (giant ? GIANT_WALL : WALL)) {
                castleWall();
            }
            if (island.radius() >= 30 && random.nextDouble() < HAMLET) {
                hamlet();
            } else if (random.nextDouble() < LONE_HOUSE) {
                house(island.x(), island.z(), island.radius() * 0.6);
            }
            return List.copyOf(blocks.values());
        }

        void debug(String what, int x, int y, int z) {
            if (DEBUG) {
                com.mojang.logging.LogUtils.getLogger().info("Shattered Islands ruins: {} at {} {} {}", what, x, y, z);
            }
        }

        // ---- The ground ----

        /** The top of this island's land at x, z (not a fragment's, nor other land), or null where there is none. */
        Integer ground(int x, int z) {
            long k = BlockPos.asLong(x, 0, z);
            if (groundCache.containsKey(k)) {
                return groundCache.get(k);
            }
            Integer best = null;
            for (IslandLayout.Column column : generator.columns(x, z, randomState)) {
                if (column.bottom() <= island.y() + 2 && column.top() >= island.y() - 15 && column.top() - column.bottom() >= 3) {
                    best = column.top();
                }
            }
            groundCache.put(k, best);
            return best;
        }

        /** Whether the rectangle, widened by the edge margin, is all land, and nothing else is built there. */
        boolean free(Rect rect) {
            for (Rect other : taken) {
                if (rect.overlaps(other, SPACING)) {
                    return false;
                }
            }
            int m = EDGE_MARGIN;
            for (int x = rect.x0() - m; x <= rect.x1() + m; x += 2) {
                for (int z = rect.z0() - m; z <= rect.z1() + m; z += 2) {
                    if (ground(x, z) == null) {
                        return false;
                    }
                }
            }
            return true;
        }

        /** The lowest and highest ground under the rectangle. */
        int[] range(Rect rect) {
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int x = rect.x0(); x <= rect.x1(); x++) {
                for (int z = rect.z0(); z <= rect.z1(); z++) {
                    Integer g = ground(x, z);
                    if (g == null) {
                        return null;
                    }
                    low = Math.min(low, g);
                    high = Math.max(high, g);
                }
            }
            return new int[]{low, high};
        }

        Wood woodAt(int x, int z) {
            var biome = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(island.y()),
                    QuartPos.fromBlock(z), randomState.sampler());
            String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
            if (path.contains("spruce")) {
                return Wood.SPRUCE;
            }
            return path.contains("oak_forest") && random.nextInt(3) == 0 ? Wood.BIRCH : Wood.OAK;
        }

        boolean spruceAt(int x, int z) {
            return woodAt(x, z) == Wood.SPRUCE;
        }

        // ---- Placing ----

        void set(int x, int y, int z, BlockState state) {
            blocks.put(BlockPos.asLong(x, y, z), new Placed(x, y, z, state, null));
        }

        void set(int x, int y, int z, Block block) {
            set(x, y, z, block.defaultBlockState());
        }

        BlockState at(int x, int y, int z) {
            Placed placed = blocks.get(BlockPos.asLong(x, y, z));
            return placed == null ? null : placed.state();
        }

        /** A block with its block entity's data. */
        void entity(int x, int y, int z, BlockState state, CompoundTag tag) {
            blocks.put(BlockPos.asLong(x, y, z), new Placed(x, y, z, state, tag));
        }

        /** Something left lying about (see PropBlock): an item, posed, facing what it leans or hangs on. */
        void prop(int x, int y, int z, PropBlock.Pose pose, Direction facing, PropBlock.Web web, String item, int count) {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", "shatteredislands:prop");
            CompoundTag stack = new CompoundTag();
            stack.putString("id", item);
            stack.putInt("count", count);
            prop(x, y, z, pose, facing, web, stack);
        }

        /** The same, with the item as saved ({id, count, components}), for one with components. */
        void prop(int x, int y, int z, PropBlock.Pose pose, Direction facing, PropBlock.Web web, CompoundTag stack) {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", "shatteredislands:prop");
            tag.put("item", stack);
            entity(x, y, z, LandmarkBlocks.PROP.get().defaultBlockState().setValue(PropBlock.POSE, pose)
                    .setValue(PropBlock.FACING, facing).setValue(PropBlock.WEB, web), tag);
        }

        void prop(int x, int y, int z, PropBlock.Pose pose, Direction facing, String item, int count) {
            prop(x, y, z, pose, facing, PropBlock.Web.NONE, item, count);
        }

        /** All the planned blocks, for a last pass over them (see Landmarks' chains). */
        java.util.Collection<Placed> planned() {
            return blocks.values();
        }

        boolean isContainer(int x, int y, int z) {
            Placed placed = blocks.get(BlockPos.asLong(x, y, z));
            return placed != null && placed.entity() != null;
        }

        void remove(int x, int y, int z) {
            set(x, y, z, Blocks.AIR.defaultBlockState());
        }

        /** A container with a vanilla loot table, its contents rolled when it is first opened. */
        void container(int x, int y, int z, BlockState state, String id, String lootTable) {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", id);
            tag.putString("LootTable", lootTable);
            tag.putLong("LootTableSeed", random.nextLong());
            blocks.put(BlockPos.asLong(x, y, z), new Placed(x, y, z, state, tag));
        }

        /**
         * A container holding these items ({id, count} pairs, in the middle slots and on), and no
         * loot table, so they stay as they are.
         */
        void filled(int x, int y, int z, BlockState state, String id, Object... items) {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", id);
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (int i = 0; i + 1 < items.length; i += 2) {
                CompoundTag item = new CompoundTag();
                item.putByte("Slot", (byte) ((9 + i / 2 * 2) % 27));
                item.putString("id", (String) items[i]);
                item.putInt("count", (Integer) items[i + 1]);
                list.add(item);
            }
            tag.put("Items", list);
            blocks.put(BlockPos.asLong(x, y, z), new Placed(x, y, z, state, tag));
        }

        /**
         * A place for a building of w by d near (cx, cz): all land, with room around it, the ground
         * as even as can be found; null if there is none at all.
         */
        Rect siteNear(double cx, double cz, int w, int d, double reach) {
            Rect best = null;
            int bestSpread = Integer.MAX_VALUE;
            for (int attempt = 0; attempt < 40; attempt++) {
                double a = random.nextDouble() * Math.PI * 2, r = reach * Math.sqrt(random.nextDouble());
                int x0 = (int) Math.round(cx + Math.cos(a) * r) - w / 2, z0 = (int) Math.round(cz + Math.sin(a) * r) - d / 2;
                Rect rect = new Rect(x0, z0, x0 + w - 1, z0 + d - 1);
                if (!free(rect)) {
                    continue;
                }
                int[] range = range(rect);
                if (range != null && range[1] - range[0] < bestSpread) {
                    best = rect;
                    bestSpread = range[1] - range[0];
                    if (bestSpread <= 2) {
                        break;
                    }
                }
            }
            return best;
        }

        /**
         * Levels the ground under the rectangle at about its middle height: higher ground cut
         * away, lower ground built up with footing. Returns the floor's height (left for the
         * building to set).
         */
        int level(Rect rect, Block footingBlock) {
            long sum = 0;
            int n = 0;
            for (int x = rect.x0(); x <= rect.x1(); x++) {
                for (int z = rect.z0(); z <= rect.z1(); z++) {
                    Integer g = ground(x, z);
                    if (g != null) {
                        sum += g;
                        n++;
                    }
                }
            }
            int floorY = n == 0 ? island.y() : (int) Math.round((double) sum / n);
            for (int x = rect.x0(); x <= rect.x1(); x++) {
                for (int z = rect.z0(); z <= rect.z1(); z++) {
                    Integer g = ground(x, z);
                    if (g == null) {
                        continue;
                    }
                    footing(x, z, floorY, footingBlock);
                    for (int y = floorY + 1; y <= g; y++) {
                        remove(x, y, z);
                    }
                }
            }
            return floorY;
        }

        /** Fills from the ground up to (not including) y, so nothing is left floating. */
        void footing(int x, int z, int y, Block block) {
            Integer g = ground(x, z);
            if (g == null) {
                return;
            }
            for (int fy = g + 1; fy < y; fy++) {
                set(x, fy, z, block);
            }
        }

        /** A loose block lying on the ground at x, z (rubble), if there is ground and room. */
        void rubble(int x, int z, BlockState state) {
            Integer g = ground(x, z);
            if (g == null) {
                return;
            }
            int y = g + 1;
            while (at(x, y, z) != null && !at(x, y, z).isAir() && y < g + 12) {
                y++;
            }
            set(x, y, z, state);
        }

        BlockState stairs(Block block, Direction facing, Half half) {
            return block.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, half);
        }

        // ---- Houses ----

        void hamlet() {
            double angle = random.nextDouble() * Math.PI * 2;
            double reach = island.radius() * 0.35 * random.nextDouble();
            double hx = island.x() + Math.cos(angle) * reach, hz = island.z() + Math.sin(angle) * reach;
            int houses = 2 + random.nextInt(3);
            for (int i = 0; i < houses; i++) {
                house(hx, hz, 16);
            }
        }

        /** One house somewhere within reach of (cx, cz), if a place for it is found. */
        void house(double cx, double cz, double reach) {
            boolean longHouse = random.nextInt(3) == 0;
            boolean alongX = random.nextBoolean();
            int w = longHouse ? (alongX ? 11 : 7) : 7, d = longHouse ? (alongX ? 7 : 11) : 7;
            for (int attempt = 0; attempt < 16; attempt++) {
                double a = random.nextDouble() * Math.PI * 2, r = reach * Math.sqrt(random.nextDouble());
                int x0 = (int) Math.round(cx + Math.cos(a) * r) - w / 2, z0 = (int) Math.round(cz + Math.sin(a) * r) - d / 2;
                Rect rect = new Rect(x0, z0, x0 + w - 1, z0 + d - 1);
                if (!free(rect)) {
                    continue;
                }
                int[] range = range(rect);
                if (range == null || range[1] - range[0] > HOUSE_STEP) {
                    continue;
                }
                taken.add(rect);
                boolean destroyed = random.nextBoolean();
                debug(destroyed ? "destroyed house" : "worn house", x0, range[1], z0);
                buildHouse(rect, range[1], woodAt(x0, z0), destroyed);
                return;
            }
        }

        /**
         * The house: footing and floor at floorY (the highest ground under it), walls 4 high, a
         * gabled roof along its longer side, then worn down or destroyed.
         */
        void buildHouse(Rect rect, int floorY, Wood wood, boolean destroyed) {
            int x0 = rect.x0(), z0 = rect.z0(), x1 = rect.x1(), z1 = rect.z1();
            int wallTop = floorY + 4;
            boolean ridgeAlongX = x1 - x0 > z1 - z0;
            Direction door = Direction.Plane.HORIZONTAL.getRandomDirection(random);

            // Footing and floor; air inside, up to the roof.
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                    footing(x, z, floorY, Blocks.COBBLESTONE);
                    set(x, floorY, z, edge ? Blocks.COBBLESTONE : wood.planks);
                    for (int y = floorY + 1; y <= wallTop + 5; y++) {
                        remove(x, y, z);
                    }
                }
            }
            // Walls: logs at the corners, planks between, windows in the middle of each wall.
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    boolean onX = x == x0 || x == x1, onZ = z == z0 || z == z1;
                    if (!onX && !onZ) {
                        continue;
                    }
                    for (int y = floorY + 1; y <= wallTop; y++) {
                        if (onX && onZ) {
                            set(x, y, z, wood.log.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
                        } else {
                            set(x, y, z, wood.planks);
                        }
                    }
                    // A log beam along the top of each wall.
                    if (!(onX && onZ)) {
                        set(x, wallTop, z, wood.log.defaultBlockState().setValue(RotatedPillarBlock.AXIS,
                                onZ ? Direction.Axis.X : Direction.Axis.Z));
                    }
                }
            }
            // Windows: glass panes, two high, every other block away from the corners.
            for (int x = x0 + 2; x <= x1 - 2; x += 2) {
                window(x, floorY, z0, Direction.Axis.X);
                window(x, floorY, z1, Direction.Axis.X);
            }
            for (int z = z0 + 2; z <= z1 - 2; z += 2) {
                window(x0, floorY, z, Direction.Axis.Z);
                window(x1, floorY, z, Direction.Axis.Z);
            }
            // The door, in the middle of its wall.
            int dx = door.getAxis() == Direction.Axis.X ? (door == Direction.EAST ? x1 : x0) : (x0 + x1) / 2;
            int dz = door.getAxis() == Direction.Axis.Z ? (door == Direction.SOUTH ? z1 : z0) : (z0 + z1) / 2;
            set(dx, floorY + 1, dz, wood.door.defaultBlockState().setValue(DoorBlock.FACING, door.getOpposite())
                    .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            set(dx, floorY + 2, dz, wood.door.defaultBlockState().setValue(DoorBlock.FACING, door.getOpposite())
                    .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            set(dx, floorY, dz, Blocks.COBBLESTONE);
            // A step outside the door.
            set(dx + door.getStepX(), floorY, dz + door.getStepZ(), stairs(Blocks.COBBLESTONE_STAIRS, door.getOpposite(), Half.BOTTOM));
            footing(dx + door.getStepX(), dz + door.getStepZ(), floorY, Blocks.COBBLESTONE);

            roof(rect, wallTop, wood, ridgeAlongX);
            furnish(rect, floorY, wood, door, dx, dz);
            if (destroyed) {
                destroy(rect, floorY, wallTop, wood);
            } else {
                wear(rect, floorY, wallTop, dx, dz);
            }
        }

        void window(int x, int floorY, int z, Direction.Axis along) {
            BlockState pane = Blocks.GLASS_PANE.defaultBlockState()
                    .setValue(along == Direction.Axis.X ? CrossCollisionBlock.EAST : CrossCollisionBlock.NORTH, true)
                    .setValue(along == Direction.Axis.X ? CrossCollisionBlock.WEST : CrossCollisionBlock.SOUTH, true);
            set(x, floorY + 2, z, pane);
            set(x, floorY + 3, z, pane);
        }

        /** Stairs rising from both long sides to a ridge, one block out past the walls; planks fill the gable ends. */
        void roof(Rect rect, int wallTop, Wood wood, boolean ridgeAlongX) {
            // Work in (across, along): across runs over the short side, along the ridge.
            int a0 = ridgeAlongX ? rect.z0() : rect.x0(), a1 = ridgeAlongX ? rect.z1() : rect.x1();
            int l0 = ridgeAlongX ? rect.x0() : rect.z0(), l1 = ridgeAlongX ? rect.x1() : rect.z1();
            Direction up0 = ridgeAlongX ? Direction.SOUTH : Direction.EAST;
            for (int k = 0; ; k++) {
                int left = a0 - 1 + k, right = a1 + 1 - k, y = wallTop + 1 + k;
                if (left > right) {
                    break;
                }
                for (int l = l0 - 1; l <= l1 + 1; l++) {
                    if (left == right) {
                        roofBlock(ridgeAlongX, l, left, y, wood.slab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
                        roofBlock(ridgeAlongX, l, left, y - 1, wood.planks.defaultBlockState());
                    } else {
                        roofBlock(ridgeAlongX, l, left, y, stairs(wood.stairs, up0, Half.BOTTOM));
                        roofBlock(ridgeAlongX, l, right, y, stairs(wood.stairs, up0.getOpposite(), Half.BOTTOM));
                    }
                }
                // The gable ends under this layer, within the walls.
                for (int c = Math.max(left + 1, a0); c <= Math.min(right - 1, a1); c++) {
                    roofBlock(ridgeAlongX, l0, c, y, wood.planks.defaultBlockState());
                    roofBlock(ridgeAlongX, l1, c, y, wood.planks.defaultBlockState());
                }
            }
        }

        void roofBlock(boolean ridgeAlongX, int along, int across, int y, BlockState state) {
            if (ridgeAlongX) {
                set(along, y, across, state);
            } else {
                set(across, y, along, state);
            }
        }

        /** What was left inside: a crafting table, a chest or barrel of loot, a pot with a dead bush. */
        void furnish(Rect rect, int floorY, Wood wood, Direction door, int dx, int dz) {
            int y = floorY + 1;
            int[][] corners = {{rect.x0() + 1, rect.z0() + 1}, {rect.x1() - 1, rect.z0() + 1},
                    {rect.x0() + 1, rect.z1() - 1}, {rect.x1() - 1, rect.z1() - 1}};
            String loot = wood == Wood.SPRUCE ? "minecraft:chests/village/village_taiga_house" : "minecraft:chests/village/village_plains_house";
            int first = random.nextInt(4);
            for (int i = 0; i < 4; i++) {
                int[] c = corners[(first + i) % 4];
                if (Math.abs(c[0] - dx) + Math.abs(c[1] - dz) <= 1) {
                    continue;  // keep the doorway clear
                }
                switch (i) {
                    case 0 -> {
                        if (random.nextBoolean()) {
                            container(c[0], y, c[1], Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, door),
                                    "minecraft:chest", loot);
                        } else {
                            container(c[0], y, c[1], Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP),
                                    "minecraft:barrel", loot);
                        }
                    }
                    case 1 -> set(c[0], y, c[1], Blocks.CRAFTING_TABLE);
                    case 2 -> set(c[0], y, c[1], random.nextBoolean() ? Blocks.POTTED_DEAD_BUSH : Blocks.COMPOSTER);
                    default -> {
                        if (random.nextBoolean()) {
                            set(c[0], y, c[1], Blocks.COBWEB);
                        }
                    }
                }
            }
        }

        /**
         * Worn down, as a zombie village: mossy footing, windows broken, planks rotted through, the
         * door fallen out, cobwebs in the corners, gaps in the roof.
         */
        void wear(Rect rect, int floorY, int wallTop, int dx, int dz) {
            for (Map.Entry<Long, Placed> entry : new ArrayList<>(blocks.entrySet())) {
                Placed p = entry.getValue();
                if (p.x() < rect.x0() - 1 || p.x() > rect.x1() + 1 || p.z() < rect.z0() - 1 || p.z() > rect.z1() + 1
                        || p.y() < floorY - 8 || p.entity() != null) {
                    continue;
                }
                BlockState s = p.state();
                if (s.is(Blocks.COBBLESTONE) && random.nextInt(5) < 2) {
                    set(p.x(), p.y(), p.z(), Blocks.MOSSY_COBBLESTONE);
                } else if (s.is(Blocks.GLASS_PANE) && random.nextInt(3) < 2) {
                    remove(p.x(), p.y(), p.z());
                } else if (s.getBlock() instanceof DoorBlock && random.nextInt(5) < 3) {
                    remove(p.x(), p.y(), p.z());
                } else if (s.getBlock() instanceof StairBlock && p.y() > wallTop && random.nextInt(9) == 0) {
                    remove(p.x(), p.y(), p.z());
                } else if (s.is(net.minecraft.tags.BlockTags.PLANKS) && p.y() > floorY && p.y() < wallTop && random.nextInt(9) == 0) {
                    remove(p.x(), p.y(), p.z());
                }
            }
            // Cobwebs under the roof, in the corners.
            for (int[] c : new int[][]{{rect.x0() + 1, rect.z0() + 1}, {rect.x1() - 1, rect.z0() + 1},
                    {rect.x0() + 1, rect.z1() - 1}, {rect.x1() - 1, rect.z1() - 1}}) {
                if (random.nextInt(3) < 2) {
                    set(c[0], wallTop - 1, c[1], Blocks.COBWEB);
                }
            }
        }

        /**
         * Destroyed: the walls broken down, lowest where it was hit hardest, the roof fallen in
         * but for a piece or two, and rubble inside and all around.
         */
        void destroy(Rect rect, int floorY, int wallTop, Wood wood) {
            double hitX = rect.x0() + random.nextDouble() * (rect.x1() - rect.x0());
            double hitZ = rect.z0() + random.nextDouble() * (rect.z1() - rect.z0());
            double size = Math.max(rect.x1() - rect.x0(), rect.z1() - rect.z0());
            boolean keepRoofPiece = random.nextBoolean();
            for (Map.Entry<Long, Placed> entry : new ArrayList<>(blocks.entrySet())) {
                Placed p = entry.getValue();
                if (p.x() < rect.x0() - 1 || p.x() > rect.x1() + 1 || p.z() < rect.z0() - 1 || p.z() > rect.z1() + 1
                        || p.y() <= floorY || p.state().isAir() || p.entity() != null) {
                    continue;
                }
                double near = Math.hypot(p.x() - hitX, p.z() - hitZ) / size;
                // Walls stand to a jagged height: from nothing where it was hit to nearly full away from it.
                int standing = floorY + (int) Math.round(clamp01(near * 1.6) * (wallTop - floorY)) + random.nextInt(2) - 1;
                boolean roof = p.y() > wallTop;
                boolean keep = roof ? keepRoofPiece && near > 0.75 && random.nextInt(3) > 0 : p.y() <= standing;
                if (!keep) {
                    remove(p.x(), p.y(), p.z());
                } else if (p.state().is(Blocks.COBBLESTONE) && random.nextInt(3) == 0) {
                    set(p.x(), p.y(), p.z(), Blocks.MOSSY_COBBLESTONE);
                } else if (p.state().is(Blocks.GLASS_PANE) || p.state().getBlock() instanceof DoorBlock) {
                    remove(p.x(), p.y(), p.z());
                }
            }
            // Rubble: what fell, inside and around.
            BlockState[] debris = {Blocks.COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(),
                    wood.planks.defaultBlockState(), wood.slab.defaultBlockState(),
                    stairs(wood.stairs, Direction.Plane.HORIZONTAL.getRandomDirection(random), Half.BOTTOM),
                    wood.log.defaultBlockState().setValue(RotatedPillarBlock.AXIS, random.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z),
                    Blocks.COBWEB.defaultBlockState()};
            int pieces = 10 + random.nextInt(12);
            for (int i = 0; i < pieces; i++) {
                int x = (int) Math.round(hitX + random.nextGaussian() * size * 0.45);
                int z = (int) Math.round(hitZ + random.nextGaussian() * size * 0.45);
                boolean inside = x > rect.x0() && x < rect.x1() && z > rect.z0() && z < rect.z1();
                BlockState piece = debris[random.nextInt(debris.length)];
                if (inside) {
                    if (at(x, floorY + 1, z) == null || at(x, floorY + 1, z).isAir()) {
                        set(x, floorY + 1, z, piece);
                    }
                } else if (x < rect.x0() || x > rect.x1() || z < rect.z0() || z > rect.z1()) {
                    rubble(x, z, piece);
                }
            }
        }

        static double clamp01(double v) {
            return Math.max(0, Math.min(1, v));
        }

        // ---- Mountain shelters ----

        /** Rooms dug into a mountain: how deep (from the mouth inwards) and how much rock is wanted over them. */
        private static final int SHELTER_DEPTH = 6, SHELTER_COVER = 5, PATH_LENGTH = 48;

        /**
         * Dug into the side of the island's mountain, if it has one high enough: walking out from
         * the peak, the mouth is where the slope has dropped far enough that a room behind it lies
         * under rock all over. A path leads up to it from the lower ground.
         */
        void shelter() {
            int peakX = 0, peakZ = 0, peakY = Integer.MIN_VALUE;
            for (int i = 0; i < 80; i++) {
                double a = random.nextDouble() * Math.PI * 2, r = island.radius() * 0.8 * Math.sqrt(random.nextDouble());
                int x = (int) Math.round(island.x() + Math.cos(a) * r), z = (int) Math.round(island.z() + Math.sin(a) * r);
                Integer g = ground(x, z);
                if (g != null && g > peakY) {
                    peakX = x;
                    peakZ = z;
                    peakY = g;
                }
            }
            if (peakY < island.y() + MOUNTAIN_FROM) {
                return;
            }
            List<Direction> ways = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
            java.util.Collections.shuffle(ways, new java.util.Random(random.nextLong()));
            for (Direction out : ways) {
                for (int s = 2; s < 40; s++) {
                    int mx = peakX + out.getStepX() * s, mz = peakZ + out.getStepZ() * s;
                    Integer mouth = ground(mx, mz);
                    if (mouth == null) {
                        break;
                    }
                    if (mouth > peakY - SHELTER_COVER - 3 || !underRock(mx, mz, mouth, out.getOpposite())) {
                        continue;
                    }
                    Direction in = out.getOpposite(), side = out.getClockWise();
                    Rect rect = rectOf(mx, mz, in, side);
                    if (!overlapsTaken(rect)) {
                        taken.add(rect);
                        debug("mountain shelter", mx, mouth, mz);
                        buildShelter(mx, mouth, mz, in, side);
                        return;
                    }
                }
            }
        }

        /** Whether a room dug in from this mouth would lie under rock all over. */
        boolean underRock(int mx, int mz, int floorY, Direction in) {
            Direction side = in.getClockWise();
            for (int a = 2; a <= SHELTER_DEPTH; a++) {
                for (int c = -2; c <= 2; c++) {
                    Integer g = ground(mx + in.getStepX() * a + side.getStepX() * c, mz + in.getStepZ() * a + side.getStepZ() * c);
                    if (g == null || g < floorY + SHELTER_COVER) {
                        return false;
                    }
                }
            }
            return true;
        }

        Rect rectOf(int mx, int mz, Direction in, Direction side) {
            int ax = mx + in.getStepX() * SHELTER_DEPTH, az = mz + in.getStepZ() * SHELTER_DEPTH;
            int x0 = Math.min(mx, ax) - 2, x1 = Math.max(mx, ax) + 2, z0 = Math.min(mz, az) - 2, z1 = Math.max(mz, az) + 2;
            return new Rect(x0, z0, x1, z1);
        }

        boolean overlapsTaken(Rect rect) {
            for (Rect other : taken) {
                if (rect.overlaps(other, SPACING)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * The room: 3 wide inside, 5 deep, 3 high, walled with stone, roofed with planks on log
         * beams like a mine, framed in spruce at its mouth. An old campfire, a barrel, a crafting
         * table. Then the path down from the mouth.
         */
        void buildShelter(int mx, int floorY, int mz, Direction in, Direction side) {
            Block[] stones = {Blocks.COBBLESTONE, Blocks.STONE, Blocks.MOSSY_COBBLESTONE, Blocks.ANDESITE, Blocks.COBBLESTONE};
            BlockState log = Blocks.SPRUCE_LOG.defaultBlockState();
            BlockState beam = log.setValue(RotatedPillarBlock.AXIS, side.getAxis());
            for (int a = 0; a <= SHELTER_DEPTH; a++) {
                for (int c = -2; c <= 2; c++) {
                    int x = mx + in.getStepX() * a + side.getStepX() * c, z = mz + in.getStepZ() * a + side.getStepZ() * c;
                    boolean wall = c == -2 || c == 2 || a == SHELTER_DEPTH;
                    boolean frame = a == 2 || a == 4;
                    set(x, floorY, z, random.nextInt(4) == 0 ? Blocks.GRAVEL : Blocks.COBBLESTONE);
                    for (int y = floorY + 1; y <= floorY + 3; y++) {
                        if (a == 0) {
                            if (c == -2 || c == 2) {
                                set(x, y, z, log);  // the mouth's posts
                            } else {
                                remove(x, y, z);
                            }
                        } else if (wall) {
                            set(x, y, z, frame && c != 0 && a != SHELTER_DEPTH ? log : stones[random.nextInt(stones.length)].defaultBlockState());
                        } else {
                            remove(x, y, z);
                        }
                    }
                    // The roof: a lintel at the mouth, planks on beams inside.
                    set(x, floorY + 4, z, a == 0 || frame ? beam : Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
            }
            // The mouth's ground, so it is not left a step up from the path.
            footing(mx, mz, floorY, Blocks.COBBLESTONE);
            int[] campfire = cell(mx, mz, in, side, 4, 0);
            set(campfire[0], floorY + 1, campfire[1], Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
            int[] barrel = cell(mx, mz, in, side, SHELTER_DEPTH - 1, -1);
            container(barrel[0], floorY + 1, barrel[1], Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP),
                    "minecraft:barrel", "minecraft:chests/village/village_snowy_house");
            int[] table = cell(mx, mz, in, side, SHELTER_DEPTH - 1, 1);
            set(table[0], floorY + 1, table[1], Blocks.CRAFTING_TABLE);
            for (int c : new int[]{-1, 1}) {
                if (random.nextBoolean()) {
                    int[] web = cell(mx, mz, in, side, SHELTER_DEPTH - 1 - random.nextInt(2), c);
                    set(web[0], floorY + 3, web[1], Blocks.COBWEB);
                }
            }
            path(mx, mz, in.getOpposite(), side, floorY);
        }

        int[] cell(int mx, int mz, Direction in, Direction side, int a, int c) {
            return new int[]{mx + in.getStepX() * a + side.getStepX() * c, mz + in.getStepZ() * a + side.getStepZ() * c};
        }

        /**
         * The path down from the mouth, 3 wide, of trodden earth and gravel, following the ground
         * until it levels out at the island's lowland, or reaches its edge; a stair where the ground
         * drops two or more at once.
         */
        void path(int mx, int mz, Direction out, Direction side, int mouthY) {
            int previous = mouthY;
            for (int k = 1; k <= PATH_LENGTH; k++) {
                int px = mx + out.getStepX() * k, pz = mz + out.getStepZ() * k;
                Integer centre = ground(px, pz);
                if (centre == null || ground(px + out.getStepX() * 3, pz + out.getStepZ() * 3) == null) {
                    return;  // the island's edge
                }
                for (int c = -1; c <= 1; c++) {
                    int x = px + side.getStepX() * c, z = pz + side.getStepZ() * c;
                    Integer g = ground(x, z);
                    if (g == null) {
                        continue;
                    }
                    int roll = random.nextInt(10);
                    set(x, g, z, roll < 7 ? Blocks.DIRT_PATH : roll < 9 ? Blocks.COARSE_DIRT : Blocks.GRAVEL);
                    remove(x, g + 1, z);
                    remove(x, g + 2, z);
                    if (previous - g >= 2) {
                        set(x, g + 1, z, stairs(Blocks.COBBLESTONE_STAIRS, out.getOpposite(), Half.BOTTOM));
                    }
                }
                previous = centre;
                if (centre <= island.y() + 2 && k > 6) {
                    return;  // down on the lowland
                }
            }
        }

        // ---- Castle wall ----

        void castleWall() {
            for (int attempt = 0; attempt < 16; attempt++) {
                boolean alongX = random.nextBoolean();
                int length = 14 + random.nextInt(11);
                double a = random.nextDouble() * Math.PI * 2, r = island.radius() * 0.6 * Math.sqrt(random.nextDouble());
                int cx = (int) Math.round(island.x() + Math.cos(a) * r), cz = (int) Math.round(island.z() + Math.sin(a) * r);
                // The wall, plus the tower (5 by 5) at its far end.
                int a0 = (alongX ? cx : cz) - length / 2;
                Rect rect = alongX ? new Rect(a0, cz - 2, a0 + length + 4, cz + 2)
                        : new Rect(cx - 2, a0, cx + 2, a0 + length + 4);
                if (!free(rect)) {
                    continue;
                }
                int[] range = range(rect);
                if (range == null || range[1] - range[0] > 10) {
                    continue;
                }
                taken.add(rect);
                debug("castle wall", rect.x0(), range[1], rect.z0());
                buildWall(rect, alongX, length, range[1]);
                return;
            }
        }

        BlockState brick() {
            int roll = random.nextInt(10);
            return (roll < 6 ? Blocks.STONE_BRICKS : roll < 8 ? Blocks.MOSSY_STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS).defaultBlockState();
        }

        /**
         * Three thick, its walkway topY up from the highest ground, crenellated on both sides; the
         * tower at the far end rises three higher, hollow, opening onto the walkway. The near end is
         * broken off in steps, with rubble below, and holes here and there.
         */
        void buildWall(Rect rect, boolean alongX, int length, int ground) {
            int height = 7 + random.nextInt(4);
            int topY = ground + height;
            int a0 = alongX ? rect.x0() : rect.z0();
            int c0 = alongX ? rect.z0() + 1 : rect.x0() + 1;  // the wall's three rows across
            int towerStart = a0 + length;
            // How the near end is broken: the wall's top falls away towards it, in steps.
            int brokenFor = 4 + random.nextInt(5);
            for (int s = 0; s < length; s++) {
                int along = a0 + s;
                int top = topY;
                if (s < brokenFor) {
                    top = ground - 1 + (int) Math.round((double) (s + 1) / brokenFor * height) + random.nextInt(3) - 1;
                }
                for (int c = c0; c <= c0 + 2; c++) {
                    int x = alongX ? along : c, z = alongX ? c : along;
                    Integer g = ground(x, z);
                    int from = g == null ? ground : g + 1;  // down to the ground, wherever it is lower
                    for (int y = from; y <= Math.min(top, topY); y++) {
                        set(x, y, z, brick());
                    }
                    // Crenellations: merlons on the outer rows, every other block.
                    if (top >= topY && c != c0 + 1 && (along & 1) == 0) {
                        set(x, topY + 1, z, brick());
                    }
                }
                // Arrow slits on both faces, every fourth block, where the wall still stands.
                if (s % 4 == 2 && top >= topY - 1) {
                    for (int c : new int[]{c0, c0 + 2}) {
                        int x = alongX ? along : c, z = alongX ? c : along;
                        remove(x, ground + height / 2, z);
                        remove(x, ground + height / 2 + 1, z);
                    }
                }
            }
            // The tower: 5 by 5, hollow above the walkway, a doorway onto it.
            int towerTop = topY + 4;
            for (int s = 0; s < 5; s++) {
                for (int c = c0 - 1; c <= c0 + 3; c++) {
                    int along = towerStart + s;
                    int x = alongX ? along : c, z = alongX ? c : along;
                    footing(x, z, ground - 1, Blocks.STONE_BRICKS);
                    boolean shell = s == 0 || s == 4 || c == c0 - 1 || c == c0 + 3;
                    for (int y = ground - 1; y <= towerTop; y++) {
                        if (shell || y <= topY) {
                            set(x, y, z, brick());
                        } else {
                            remove(x, y, z);
                        }
                    }
                    if (shell && (s + c) % 2 == 0) {
                        set(x, towerTop + 1, z, brick());
                    }
                }
            }
            int doorAlong = towerStart, doorC = c0 + 1;
            int dx = alongX ? doorAlong : doorC, dz = alongX ? doorC : doorAlong;
            remove(dx, topY + 1, dz);
            remove(dx, topY + 2, dz);
            // Inside the tower, a chest of what was left.
            int chestAlong = towerStart + 3, chestC = c0 + 2;
            container(alongX ? chestAlong : chestC, topY + 1, alongX ? chestC : chestAlong,
                    Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, alongX ? Direction.WEST : Direction.NORTH),
                    "minecraft:chest", "minecraft:chests/village/village_weaponsmith");
            // Holes in the faces, and rubble below the broken end.
            for (Map.Entry<Long, Placed> entry : new ArrayList<>(blocks.entrySet())) {
                Placed p = entry.getValue();
                boolean inWall = p.x() >= rect.x0() && p.x() <= rect.x1() && p.z() >= rect.z0() && p.z() <= rect.z1();
                if (inWall && p.y() > ground + 1 && p.entity() == null && p.state().is(Blocks.STONE_BRICKS) && random.nextInt(14) == 0) {
                    remove(p.x(), p.y(), p.z());
                }
            }
            BlockState[] debris = {Blocks.STONE_BRICKS.defaultBlockState(), Blocks.CRACKED_STONE_BRICKS.defaultBlockState(),
                    Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(),
                    Blocks.STONE_BRICK_SLAB.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState()};
            int pieces = 12 + random.nextInt(10);
            for (int i = 0; i < pieces; i++) {
                int along = a0 - 1 + (int) Math.round(Math.abs(random.nextGaussian()) * (brokenFor + 2));
                int c = c0 + 1 + (int) Math.round(random.nextGaussian() * 2.5);
                if (c >= c0 && c <= c0 + 2 && along >= a0) {
                    continue;  // inside the wall
                }
                rubble(alongX ? along : c, alongX ? c : along, debris[random.nextInt(debris.length)]);
            }
        }
    }
}
