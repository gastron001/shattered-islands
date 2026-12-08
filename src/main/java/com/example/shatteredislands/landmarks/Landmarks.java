package com.example.shatteredislands.landmarks;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.Sunstone;
import com.example.shatteredislands.world.IslandChunkGenerator;
import com.example.shatteredislands.world.IslandLayout;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The four landmarks of the Shattered Islands, each found once in a world:
 * <ul>
 *   <li>the broken tower of the mage, its top fallen and lying beside it, what is left of his
 *       library inside (and the Mage's Notes, book 2, fallen off the lectern);</li>
 *   <li>the miner's storehouse, heaped with sunstone, a little raw solarium about (and the
 *       Miner's Notebook, book 3, in a corner under the cobwebs);</li>
 *   <li>the scientist's laboratory, an old crowded workshop where something burst on the bench,
 *       the observatory on its roof half fallen in (the Research Log, book 1, on the desk);</li>
 *   <li>the four pillars close round the rift's hole, of different sizes, some weathered or
 *       broken, with the great chains that held the sword over it until it fell broken off and
 *       hanging from them, and the skeleton of a man sitting against one of them, the fourth
 *       book on his knees (see CorpseBlock).</li>
 * </ul>
 * There are no chests in them: what was left behind lies about as it was left (PropBlock).
 * The pillars are on the central island. The other three each get an island of their own, picked
 * from the world seed: a third of the way round from each other, 7 to 9 cells (some 2450 to 3150
 * blocks) out from the centre, and never closer than {@value #MIN_APART} cells (about 2100 blocks) to each
 * other or {@value #MIN_FROM_CENTRE} to the pillars, so they lie far apart. Built by Ruins, as part of their
 * island's ruins. Reaching each earns its own advancement (see {@link #visited}).
 */
public final class Landmarks {
    public enum Kind {
        TOWER, STOREHOUSE, LAB
    }

    public record Site(Kind kind, int cellX, int cellZ) {}

    private static final ResourceLocation RANDOM_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "landmarks");
    private static final double MIN_CELLS = 7, MAX_CELLS = 9;
    /** Cells the three keep from each other, and from the central island, at the least. */
    private static final int MIN_APART = 6, MIN_FROM_CENTRE = 6;
    /** Islands smaller than this are passed over for a landmark. */
    private static final double MIN_RADIUS = 30;
    private static final Map<Long, List<Site>> SITES = new ConcurrentHashMap<>();

    private Landmarks() {}

    /** Where the three are, in this world: worked out once from its seed. */
    public static List<Site> sites(IslandChunkGenerator generator, RandomState randomState) {
        RandomSource random = randomState.getOrCreateRandomFactory(RANDOM_ID).at(0, 0, 0);
        long seed = random.nextLong();
        return SITES.computeIfAbsent(seed, s -> {
            RandomSource r = RandomSource.create(s);
            double base = r.nextDouble() * Math.PI * 2;
            List<Site> sites = new ArrayList<>();
            for (Kind kind : Kind.values()) {
                double angle = base + kind.ordinal() * Math.PI * 2 / 3 + (r.nextDouble() - 0.5) * 0.5;
                double cells = MIN_CELLS + r.nextDouble() * (MAX_CELLS - MIN_CELLS);
                int cx = (int) Math.round(Math.cos(angle) * cells), cz = (int) Math.round(Math.sin(angle) * cells);
                sites.add(new Site(kind, cx, cz));
            }
            // Each on the nearest cell (from its own outward) whose island is big enough.
            List<Site> placed = new ArrayList<>();
            for (Site site : sites) {
                Site found = site;
                search:
                for (int ring = 0; ring <= 4; ring++) {
                    for (int dx = -ring; dx <= ring; dx++) {
                        for (int dz = -ring; dz <= ring; dz++) {
                            if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                                continue;
                            }
                            int cx = site.cellX() + dx, cz = site.cellZ() + dz;
                            IslandLayout.IslandInfo island = generator.islandInfo(cx, cz, randomState);
                            boolean crowded = placed.stream().anyMatch(p -> Math.hypot(p.cellX() - cx, p.cellZ() - cz) < MIN_APART)
                                    || Math.hypot(cx, cz) < MIN_FROM_CENTRE;
                            if (island != null && island.radius() >= MIN_RADIUS && !crowded) {
                                found = new Site(site.kind(), cx, cz);
                                break search;
                            }
                        }
                    }
                }
                placed.add(found);
            }
            return List.copyOf(placed);
        });
    }

    public static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Landmarks::visited);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent event) ->
                event.getDispatcher().register(net.minecraft.commands.Commands.literal(ShatteredIslands.MOD_ID)
                        .then(net.minecraft.commands.Commands.literal("landmarks")
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> list(context.getSource())))));
    }

    /** How close to the rift's centre counts as having reached the pillars. */
    private static final double PILLARS_REACH = 48;

    /**
     * Once a second, every player in the Shattered Islands who has reached one of the four landmarks earns its
     * advancement (visit_pillars, visit_tower, visit_storehouse, visit_lab, under the rift tree's root): the pillars
     * within {@link #PILLARS_REACH} of the rift, the others anywhere on their island, standing on it or about it.
     * Each player earns them for themselves; one reached too early in the tree waits (AdvancementOrder).
     */
    private static void visited(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        net.minecraft.server.MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        net.minecraft.server.level.ServerLevel level = server.getLevel(ShatteredIslands.DIMENSION);
        if (level == null || level.players().isEmpty()
                || !(level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return;
        }
        RandomState randomState = level.getChunkSource().randomState();
        List<Map.Entry<String, IslandLayout.IslandInfo>> islands = new ArrayList<>();
        for (Site site : sites(generator, randomState)) {
            IslandLayout.IslandInfo island = generator.islandInfo(site.cellX(), site.cellZ(), randomState);
            if (island != null) {
                islands.add(Map.entry("visit_" + site.kind().name().toLowerCase(java.util.Locale.ROOT), island));
            }
        }
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            if (player.isSpectator()) {
                continue;
            }
            double px = player.getX(), pz = player.getZ();
            if (Math.hypot(px - com.example.shatteredislands.rift.RiftTravel.CENTRAL_X,
                    pz - com.example.shatteredislands.rift.RiftTravel.CENTRAL_Z) <= PILLARS_REACH) {
                award(player, "visit_pillars");
            }
            for (Map.Entry<String, IslandLayout.IslandInfo> entry : islands) {
                IslandLayout.IslandInfo island = entry.getValue();
                if (Math.hypot(px - island.x(), pz - island.z()) <= island.radius() + 8
                        && player.getY() < island.y() + 48 && player.getY() > island.y() - island.depth() - 16) {
                    award(player, entry.getKey());
                }
            }
        }
    }

    private static void award(net.minecraft.server.level.ServerPlayer player, String id) {
        net.minecraft.advancements.AdvancementHolder holder = player.server.getAdvancements()
                .get(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, id));
        if (holder != null && !player.getAdvancements().getOrStartProgress(holder).isDone()) {
            player.getAdvancements().award(holder, "visited");
        }
    }

    /** Tells where the landmarks of this world are: the island each stands on, by its centre. */
    private static int list(net.minecraft.commands.CommandSourceStack source) {
        net.minecraft.server.level.ServerLevel level = source.getServer().getLevel(ShatteredIslands.DIMENSION);
        if (level == null || !(level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            source.sendFailure(net.minecraft.network.chat.Component.translatable("shatteredislands.landmarks.none"));
            return 0;
        }
        RandomState randomState = level.getChunkSource().randomState();
        source.sendSuccess(() -> net.minecraft.network.chat.Component.translatable("shatteredislands.landmarks.pillars"), false);
        for (Site site : sites(generator, randomState)) {
            IslandLayout.IslandInfo island = generator.islandInfo(site.cellX(), site.cellZ(), randomState);
            if (island == null) {
                continue;
            }
            int x = (int) Math.round(island.x()), z = (int) Math.round(island.z());
            source.sendSuccess(() -> net.minecraft.network.chat.Component.translatable("shatteredislands.landmarks."
                    + site.kind().name().toLowerCase(java.util.Locale.ROOT), x, z), false);
        }
        return 1;
    }

    /** The landmark on the island of this cell, if there is one. */
    static Kind kindAt(IslandChunkGenerator generator, RandomState randomState, int cellX, int cellZ) {
        for (Site site : sites(generator, randomState)) {
            if (site.cellX() == cellX && site.cellZ() == cellZ) {
                return site.kind();
            }
        }
        return null;
    }

    static void build(Ruins.Planner p, Kind kind) {
        switch (kind) {
            case TOWER -> tower(p);
            case STOREHOUSE -> storehouse(p);
            case LAB -> lab(p);
        }
    }

    private static BlockState pick(RandomSource random, Block... blocks) {
        return blocks[random.nextInt(blocks.length)].defaultBlockState();
    }

    private static CompoundTag tag(String id) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        return tag;
    }

    /** A fence or pane joined towards these sides. */
    private static BlockState joined(Block block, Direction... sides) {
        BlockState state = block.defaultBlockState();
        for (Direction side : sides) {
            state = state.setValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
        }
        return state;
    }

    private static boolean full(BlockState state) {
        return state != null && !state.isAir()
                && state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
    }

    /**
     * Local coordinates over a rectangle: a along one side (direction aDir), c along the other
     * (cDir), from its corner (x0, z0).
     */
    private record Frame(int x0, int z0, Direction aDir, Direction cDir) {
        static Frame of(Ruins.Rect rect, boolean alongX) {
            return new Frame(rect.x0(), rect.z0(), alongX ? Direction.EAST : Direction.SOUTH, alongX ? Direction.SOUTH : Direction.EAST);
        }

        int x(int a, int c) {
            return x0 + aDir.getStepX() * a + cDir.getStepX() * c;
        }

        int z(int a, int c) {
            return z0 + aDir.getStepZ() * a + cDir.getStepZ() * c;
        }
    }

    /**
     * Whether the ground carries a piece lying from (x, z) along angle for length, half as wide
     * as halfWidth: land all the way, not too steep.
     */
    private static boolean carries(Ruins.Planner p, double x, double z, double angle, int length, double halfWidth) {
        double c = Math.cos(angle), s = Math.sin(angle);
        Integer start = p.ground((int) Math.floor(x), (int) Math.floor(z));
        if (start == null) {
            return false;
        }
        for (int t = 0; t <= length; t++) {
            for (double w : new double[]{-halfWidth, 0, halfWidth}) {
                Integer g = p.ground((int) Math.floor(x + c * t - s * w), (int) Math.floor(z + s * t + c * w));
                if (g == null || Math.abs(g - start) > 6) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * A round piece lying on its side, sunk a little in the ground: from (x, z) along angle,
     * length long, then narrowing to a point over cone more (a roof). Hollow (a wall one thick,
     * with floors across it at the given distances along) or solid. Its near end is broken off
     * ragged. The materials by distance along: wall, and roof for the cone.
     */
    private static void lying(Ruins.Planner p, double x, double z, double angle, int length, int cone, double radius, boolean hollow,
                              int[] floors, java.util.function.IntFunction<BlockState> wall, Block roof) {
        RandomSource random = p.random;
        double c = Math.cos(angle), s = Math.sin(angle);
        int total = length + cone;
        int low = Integer.MAX_VALUE;
        for (int t = 0; t <= total; t++) {
            Integer g = p.ground((int) Math.floor(x + c * t), (int) Math.floor(z + s * t));
            if (g != null) {
                low = Math.min(low, g);
            }
        }
        if (low == Integer.MAX_VALUE) {
            return;
        }
        double axisY = low + radius - 0.5;
        int pad = (int) Math.ceil(radius) + 1;
        int bx0 = (int) Math.floor(Math.min(x, x + c * total)) - pad, bx1 = (int) Math.ceil(Math.max(x, x + c * total)) + pad;
        int bz0 = (int) Math.floor(Math.min(z, z + s * total)) - pad, bz1 = (int) Math.ceil(Math.max(z, z + s * total)) + pad;
        p.taken.add(new Ruins.Rect(bx0, bz0, bx1, bz1));
        for (int bx = bx0; bx <= bx1; bx++) {
            for (int bz = bz0; bz <= bz1; bz++) {
                double rx = bx + 0.5 - x, rz = bz + 0.5 - z;
                double along = rx * c + rz * s, across = -rx * s + rz * c;
                if (along < 0 || along > total) {
                    continue;
                }
                double rr = along <= length ? radius : radius * (1 - (along - length) / cone);
                Integer g = p.ground(bx, bz);
                for (int by = (int) Math.floor(axisY - radius) - 1; by <= (int) Math.ceil(axisY + radius) + 1; by++) {
                    double dist = Math.hypot(across, by + 0.5 - axisY);
                    if (dist > rr + 0.5) {
                        continue;
                    }
                    if (along < 2.5 && random.nextDouble() < (2.5 - along) / 2.5 * 0.85) {
                        continue;  // the broken end
                    }
                    boolean shell = dist >= rr - 0.5 || along > length;
                    boolean floor = false;
                    for (int f : floors) {
                        floor |= Math.abs(along - f) < 0.5;
                    }
                    if (shell || !hollow) {
                        if (random.nextInt(12) > 0) {
                            p.set(bx, by, bz, along > length ? roof.defaultBlockState() : wall.apply((int) along));
                        }
                    } else if (floor && random.nextInt(10) < 6) {
                        p.set(bx, by, bz, Blocks.DARK_OAK_PLANKS);
                    } else if (g == null || by > g) {
                        p.remove(bx, by, bz);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- the mage's tower

    /**
     * Round, 11 across, once four storeys and a pointed roof high; the top broke off and fell,
     * and lies beside it on the ground, broken open at the end it broke from, the roof still on
     * the other. The stump stands 13 high on that side and 26 on the other, floors ending where
     * they do. Inside, bookshelves all round (the chiseled ones facing in, a few books still in
     * them), a ladder up the wall, an enchanting table above. The Mage's Notes lie by the lectern
     * where they fell off it, face down, half on the floor and half on its foot, the cover torn
     * off them; quills, ink and books left lying about upstairs.
     */
    private static void tower(Ruins.Planner p) {
        RandomSource random = p.random;
        int r = 5, fallenLength = 9, roofLength = 5;
        Ruins.Rect rect = p.siteNear(p.island.x(), p.island.z(), 2 * r + 1, 2 * r + 1, p.island.radius() * 0.35);
        if (rect == null) {
            return;
        }
        p.taken.add(rect);
        int floorY = p.level(rect, Blocks.STONE_BRICKS);
        int cx = rect.x0() + r, cz = rect.z0() + r;
        p.debug("wizard tower", cx, floorY, cz);
        // Which way the top fell: where there is ground to lie on.
        double fall = random.nextDouble() * Math.PI * 2;
        boolean lies = false;
        for (int i = 0; i < 8 && !lies; i++) {
            double angle = fall + i * Math.PI / 4;
            double sx = cx + 0.5 + Math.cos(angle) * (r + 3), sz = cz + 0.5 + Math.sin(angle) * (r + 3);
            if (carries(p, sx, sz, angle, fallenLength + roofLength, r)) {
                fall = angle;
                lies = true;
            }
        }
        Direction door = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        int[] tops = new int[(2 * r + 1) * (2 * r + 1)];
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > r + 0.5) {
                    continue;
                }
                double angle = Math.atan2(dz, dx);
                int top = floorY + 13 + (int) Math.round(13 * (0.5 - 0.5 * Math.cos(angle - fall))) + random.nextInt(2);
                tops[(dx + r) * (2 * r + 1) + dz + r] = top;
                boolean wall = d >= r - 0.5;
                int x = cx + dx, z = cz + dz;
                p.set(x, floorY, z, Blocks.STONE_BRICKS);
                for (int y = floorY + 1; y <= floorY + 30; y++) {
                    if (y > top) {
                        p.remove(x, y, z);
                        continue;
                    }
                    int level = (y - floorY) % 7;
                    if (wall) {
                        boolean window = (dx == 0 || dz == 0) && (level == 3 || level == 4);
                        if (window) {
                            p.remove(x, y, z);
                        } else if (level == 0) {
                            p.set(x, y, z, Blocks.POLISHED_DEEPSLATE);
                        } else {
                            p.set(x, y, z, towerStone(random));
                        }
                    } else if (level == 0 && y < top - 1 && random.nextInt(10) > 0) {
                        p.set(x, y, z, Blocks.DARK_OAK_PLANKS);
                    } else {
                        p.remove(x, y, z);
                    }
                }
            }
        }
        // The doorway.
        for (int y = floorY + 1; y <= floorY + 3; y++) {
            for (int s = 0; s <= 1; s++) {
                p.remove(cx + door.getStepX() * (r - s), y, cz + door.getStepZ() * (r - s));
            }
        }
        // The ladder up the inside of the east wall, through holes in the floors.
        int lx = cx + r - 1, lz = cz + (door == Direction.EAST ? 2 : 0);
        int ladderTop = tops[(lx - cx + r) * (2 * r + 1) + lz - cz + r] - 2;
        for (int y = floorY + 1; y <= ladderTop; y++) {
            p.set(lx, y, lz, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        // The library: shelves all round just inside the wall, 3 high on each floor; the chiseled ones face in.
        for (int floor = 0; floor < 4; floor++) {
            int y0 = floorY + 7 * floor;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    double d = Math.hypot(dx, dz);
                    int x = cx + dx, z = cz + dz;
                    if (d < r - 1.5 || d >= r - 0.5 || (x == lx && z == lz)) {
                        continue;
                    }
                    if (floor == 0 && Math.abs(dx - door.getStepX() * r) + Math.abs(dz - door.getStepZ() * r) <= 2) {
                        continue;  // keep the way in clear
                    }
                    int top = tops[(dx + r) * (2 * r + 1) + dz + r];
                    for (int y = y0 + 1; y <= y0 + 3 && y < top - 1; y++) {
                        int roll = random.nextInt(20);
                        if (roll < 13) {
                            p.set(x, y, z, Blocks.BOOKSHELF);
                        } else if (roll < 16) {
                            chiseledShelf(p, x, y, z, inward(dx, dz));
                        } else if (roll == 16) {
                            p.set(x, y, z, Blocks.COBWEB);
                        }
                    }
                }
            }
        }
        // The lectern, and by it the Mage's Notes, fallen off it.
        p.set(cx, floorY + 1, cz, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, door));
        Direction side = door.getClockWise();
        p.prop(cx + side.getStepX(), floorY + 1, cz + side.getStepZ(), PropBlock.Pose.FALLEN_BOOK, side.getOpposite(),
                "shatteredislands:shattered_chronicle_2", 1);
        p.set(cx + 1, floorY + 1, cz - 1, Blocks.CANDLE);
        p.set(cx - 1, floorY + 1, cz + 1, Blocks.CANDLE);
        // Upstairs: the enchanting table, with what he wrote with and on left lying round it.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                p.set(cx + dx, floorY + 7, cz + dz, Blocks.DARK_OAK_PLANKS);
            }
        }
        p.set(cx, floorY + 8, cz, Blocks.ENCHANTING_TABLE);
        p.prop(cx - 1, floorY + 8, cz - 1, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:book", 2);
        p.prop(cx + 1, floorY + 8, cz, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:feather", 2);
        p.prop(cx, floorY + 8, cz + 1, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:ink_sac", 2);
        p.prop(cx - 1, floorY + 8, cz + 1, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:amethyst_shard", 5);
        library(p, cx, cz, floorY, r, tops, lx, lz, door);
        // What fell: the top, lying a little way off, and stones between.
        double fx = cx + 0.5 + Math.cos(fall) * (r + 3), fz = cz + 0.5 + Math.sin(fall) * (r + 3);
        if (lies) {
            lying(p, fx, fz, fall, fallenLength, roofLength, r, true, new int[]{4},
                    along -> along % 7 == 3 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : towerStone(random), Blocks.DEEPSLATE_TILES);
        }
        int pieces = lies ? 14 + random.nextInt(8) : 45 + random.nextInt(20);
        for (int i = 0; i < pieces; i++) {
            double along = r + 1 + random.nextDouble() * (lies ? 3 : 16), across = random.nextGaussian() * 2.5;
            int x = cx + (int) Math.round(Math.cos(fall) * along - Math.sin(fall) * across);
            int z = cz + (int) Math.round(Math.sin(fall) * along + Math.cos(fall) * across);
            p.rubble(x, z, pick(random, Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS,
                    Blocks.DEEPSLATE_BRICKS, Blocks.STONE_BRICK_SLAB, Blocks.DARK_OAK_PLANKS, Blocks.POLISHED_DEEPSLATE));
        }
    }

    /** Enchantments a library's books may hold, with their highest levels. */
    private static final String[] ENCHANTMENTS = {"protection", "sharpness", "efficiency", "unbreaking", "fortune", "power",
            "feather_falling", "respiration", "looting", "silk_touch", "smite", "projectile_protection", "knockback", "fire_aspect"};
    private static final int[] ENCHANTMENT_MAX = {4, 5, 5, 3, 3, 5, 4, 3, 3, 1, 5, 4, 2, 2};

    /**
     * What a library chest would have held (as a stronghold's), left about the floors instead:
     * books and enchanted books by the shelves, leaning on them or lying at their feet, a few
     * sheets of paper; and somewhere among them the Eye armor trim, leaning on a shelf.
     */
    private static void library(Ruins.Planner p, int cx, int cz, int floorY, int r, int[] tops, int lx, int lz, Direction door) {
        RandomSource random = p.random;
        List<int[]> spots = new ArrayList<>();  // {x, y, z, facing ordinal (towards the shelf) or -1}
        for (int floor = 0; floor < 4; floor++) {
            int y0 = floorY + 7 * floor;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    double d = Math.hypot(dx, dz);
                    int x = cx + dx, z = cz + dz;
                    if (d < 2.5 || d >= 3.5 || x == lx && z == lz || Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                        continue;
                    }
                    if (floor == 0 && Math.abs(dx - door.getStepX() * r) + Math.abs(dz - door.getStepZ() * r) <= 3) {
                        continue;  // not in the way in
                    }
                    BlockState under = p.at(x, y0, z), here = p.at(x, y0 + 1, z);
                    if (under == null || under.isAir() || here != null && !here.isAir() || tops[(dx + r) * (2 * r + 1) + dz + r] <= y0 + 3) {
                        continue;
                    }
                    Direction out = inward(dx, dz).getOpposite();
                    BlockState shelf = p.at(x + out.getStepX(), y0 + 1, z + out.getStepZ());
                    boolean onShelf = shelf != null && (shelf.is(Blocks.BOOKSHELF) || shelf.is(Blocks.CHISELED_BOOKSHELF));
                    spots.add(new int[]{x, y0 + 1, z, onShelf ? out.get2DDataValue() : -1});
                }
            }
        }
        java.util.Collections.shuffle(spots, new java.util.Random(random.nextLong()));
        // The trim first, so it has a shelf to lean on.
        List<CompoundTag> items = new ArrayList<>();
        items.add(stack("minecraft:eye_armor_trim_smithing_template", 1));
        for (int i = 0, n = 1 + random.nextInt(3); i < n; i++) {
            items.add(stack("minecraft:book", 1 + random.nextInt(2)));
        }
        for (int i = 0, n = 1 + random.nextInt(2); i < n; i++) {
            CompoundTag book = stack("minecraft:enchanted_book", 1);
            int e = random.nextInt(ENCHANTMENTS.length);
            CompoundTag levels = new CompoundTag();
            levels.putInt("minecraft:" + ENCHANTMENTS[e], Math.max(1, ENCHANTMENT_MAX[e] - random.nextInt(2)));
            CompoundTag stored = new CompoundTag();
            stored.put("levels", levels);
            CompoundTag components = new CompoundTag();
            components.put("minecraft:stored_enchantments", stored);
            book.put("components", components);
            items.add(book);
        }
        items.add(stack("minecraft:paper", 2 + random.nextInt(4)));
        for (CompoundTag item : items) {
            int[] spot = null;
            for (int[] candidate : spots) {
                if (candidate[3] >= 0 || !item.getString("id").contains("trim")) {
                    spot = candidate;
                    break;
                }
            }
            if (spot == null && item.getString("id").contains("trim") && !spots.isEmpty()) {
                spot = spots.get(0);  // no shelf free to lean on: it lies on the floor instead
            }
            if (spot == null) {
                break;
            }
            spots.remove(spot);
            boolean paper = item.getString("id").equals("minecraft:paper");
            boolean lean = spot[3] >= 0 && !paper && (item.getString("id").contains("trim") || random.nextBoolean());
            Direction facing = spot[3] >= 0 ? Direction.from2DDataValue(spot[3]) : Direction.NORTH;
            p.prop(spot[0], spot[1], spot[2], lean ? PropBlock.Pose.LEANING : PropBlock.Pose.LYING, facing, PropBlock.Web.NONE, item);
        }
    }

    private static CompoundTag stack(String id, int count) {
        CompoundTag stack = new CompoundTag();
        stack.putString("id", id);
        stack.putInt("count", count);
        return stack;
    }

    private static BlockState towerStone(RandomSource random) {
        int roll = random.nextInt(20);
        return (roll < 11 ? Blocks.STONE_BRICKS : roll < 14 ? Blocks.MOSSY_STONE_BRICKS
                : roll < 17 ? Blocks.CRACKED_STONE_BRICKS : Blocks.DEEPSLATE_BRICKS).defaultBlockState();
    }

    /** The side facing the middle of the tower from a shelf at (dx, dz) from it. */
    private static Direction inward(int dx, int dz) {
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx > 0 ? Direction.WEST : Direction.EAST;
        }
        return dz > 0 ? Direction.NORTH : Direction.SOUTH;
    }

    /** A chiseled bookshelf facing this way, a few books still in it. */
    private static void chiseledShelf(Ruins.Planner p, int x, int y, int z, Direction facing) {
        BlockState state = Blocks.CHISELED_BOOKSHELF.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, facing);
        CompoundTag tag = tag("minecraft:chiseled_bookshelf");
        ListTag items = new ListTag();
        for (int slot = 0; slot < 6; slot++) {
            if (p.random.nextInt(5) < 2) {
                state = state.setValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(slot), true);
                CompoundTag item = new CompoundTag();
                item.putByte("Slot", (byte) slot);
                item.putString("id", p.random.nextInt(8) == 0 ? "minecraft:writable_book" : "minecraft:book");
                item.putInt("count", 1);
                items.add(item);
            }
        }
        tag.put("Items", items);
        tag.putInt("last_interacted_slot", -1);
        p.entity(x, y, z, state, tag);
    }

    // ---------------------------------------------------------------- the miner's storehouse

    /**
     * A long spruce-and-stone shed, 11 by 9, its wide door on a long side with a track running
     * out of it. Inside, heaps of sunstone along the back (a solarium ore among them), stacks of
     * cut sunstone and barrels of it by the door, tools and food left lying about, a little raw
     * solarium on the floor. In the back corner the heaps leave free, under the cobwebs, the
     * Miner's Notebook: the web over it is pulled aside first, then it can be taken. Worn down
     * like the houses.
     */
    private static void storehouse(Ruins.Planner p) {
        RandomSource random = p.random;
        boolean alongX = random.nextBoolean();
        int length = 11, depth = 9;
        Ruins.Rect rect = p.siteNear(p.island.x(), p.island.z(), alongX ? length : depth, alongX ? depth : length, p.island.radius() * 0.35);
        if (rect == null) {
            return;
        }
        p.taken.add(rect);
        int floorY = p.level(rect, Blocks.COBBLESTONE);
        int wallTop = floorY + 5;
        p.debug("storehouse", rect.x0(), floorY, rect.z0());
        Frame f = Frame.of(rect, alongX);
        // k counts from the front wall (the door's) to the back one.
        boolean frontAtStart = random.nextBoolean();
        java.util.function.IntUnaryOperator cOf = k -> frontAtStart ? k : depth - 1 - k;
        Direction toBack = frontAtStart ? f.cDir() : f.cDir().getOpposite();
        for (int a = 0; a < length; a++) {
            for (int c = 0; c < depth; c++) {
                int x = f.x(a, c), z = f.z(a, c);
                boolean onA = a == 0 || a == length - 1, onC = c == 0 || c == depth - 1;
                p.set(x, floorY, z, onA || onC || random.nextInt(4) > 0 ? Blocks.COBBLESTONE : Blocks.GRAVEL);
                for (int y = floorY + 1; y <= wallTop + 6; y++) {
                    if (!onA && !onC || y > wallTop) {
                        p.remove(x, y, z);
                    } else if (onA && onC) {
                        p.set(x, y, z, Blocks.SPRUCE_LOG);
                    } else if (y == floorY + 1) {
                        p.set(x, y, z, random.nextInt(3) == 0 ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE);
                    } else if (y == wallTop) {
                        p.set(x, y, z, Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,
                                (onC ? f.aDir() : f.cDir()).getAxis()));
                    } else {
                        p.set(x, y, z, Blocks.SPRUCE_PLANKS);
                    }
                }
            }
        }
        p.roof(rect, wallTop, Ruins.Wood.SPRUCE, alongX);
        // The wide door, and the track out of it.
        int mid = length / 2;
        for (int a = mid - 1; a <= mid + 1; a++) {
            for (int y = floorY + 1; y <= floorY + 3; y++) {
                p.remove(f.x(a, cOf.applyAsInt(0)), y, f.z(a, cOf.applyAsInt(0)));
            }
        }
        RailShape shape = toBack.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        for (int k = -5; k <= 3; k++) {
            int x = f.x(mid, 0) + (frontAtStart ? 0 : f.cDir().getStepX() * (depth - 1)) + toBack.getStepX() * k;
            int z = f.z(mid, 0) + (frontAtStart ? 0 : f.cDir().getStepZ() * (depth - 1)) + toBack.getStepZ() * k;
            if (k < 0) {
                Integer g = p.ground(x, z);
                if (g != null && random.nextInt(5) > 0) {
                    p.set(x, g + 1, z, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape));
                }
            } else {
                p.set(x, floorY + 1, z, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape));
            }
        }
        // The heaps: two rows along the back wall, 1 to 3 high, one solarium ore among them; one
        // back corner left free.
        int corner = random.nextBoolean() ? 1 : length - 2;
        boolean oreDone = false;
        int[] firstHeap = null;
        for (int k = depth - 3; k <= depth - 2; k++) {
            boolean backRow = k == depth - 2;
            for (int a = 1; a <= length - 2; a++) {
                if (a == corner) {
                    continue;
                }
                int x = f.x(a, cOf.applyAsInt(k)), z = f.z(a, cOf.applyAsInt(k));
                int height = (backRow ? 2 : 1) + random.nextInt(2);
                if (firstHeap == null) {
                    firstHeap = new int[]{x, z};
                }
                for (int y = floorY + 1; y <= floorY + height; y++) {
                    if (!oreDone && backRow && y == floorY + 1 && random.nextInt(6) == 0) {
                        p.set(x, y, z, Solarium.SOLARIUM_ORE.get());
                        oreDone = true;
                    } else {
                        p.set(x, y, z, Sunstone.SUNSTONE.get());
                    }
                }
            }
        }
        if (!oreDone && firstHeap != null) {
            p.set(firstHeap[0], floorY + 1, firstHeap[1], Solarium.SOLARIUM_ORE.get());
        }
        // The Miner's Notebook in the free corner, under a cobweb, more webs over it.
        Direction sideWall = corner == 1 ? f.aDir().getOpposite() : f.aDir();
        int nx = f.x(corner, cOf.applyAsInt(depth - 2)), nz = f.z(corner, cOf.applyAsInt(depth - 2));
        p.prop(nx, floorY + 1, nz, PropBlock.Pose.LYING, sideWall, PropBlock.Web.COVERED, "shatteredislands:shattered_chronicle_3", 1);
        p.set(nx, floorY + 2, nz, Blocks.COBWEB);
        p.set(nx, floorY + 3, nz, Blocks.COBWEB);
        p.set(f.x(corner, cOf.applyAsInt(depth - 3)), floorY + 3, f.z(corner, cOf.applyAsInt(depth - 3)), Blocks.COBWEB);
        int nextA = corner == 1 ? 2 : length - 3;
        p.set(f.x(nextA, cOf.applyAsInt(depth - 2)), floorY + 4, f.z(nextA, cOf.applyAsInt(depth - 2)), Blocks.COBWEB);
        // By the door: stacks of cut sunstone in the corners, barrels of it beside them, with
        // torches and bread left on them; a pickaxe against the wall; a little raw solarium on the floor.
        BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        for (int end = 0; end < 2; end++) {
            int a = end == 0 ? 1 : length - 2;
            Block cut = end == 0 ? Sunstone.SUNSTONE_BRICKS.get() : Sunstone.POLISHED_SUNSTONE.get();
            for (int k = 1; k <= 2; k++) {
                for (int y = floorY + 1; y <= floorY + 2; y++) {
                    p.set(f.x(a, cOf.applyAsInt(k)), y, f.z(a, cOf.applyAsInt(k)), cut);
                }
            }
            int bx = f.x(a, cOf.applyAsInt(3)), bz = f.z(a, cOf.applyAsInt(3));
            if (end == 0) {
                p.filled(bx, floorY + 1, bz, barrel, "minecraft:barrel",
                        "shatteredislands:sunstone", 64, "shatteredislands:sunstone", 64, "shatteredislands:sunstone", 37);
                p.prop(bx, floorY + 2, bz, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:torch", 9);
            } else {
                p.filled(bx, floorY + 1, bz, barrel, "minecraft:barrel",
                        "shatteredislands:sunstone_bricks", 48, "shatteredislands:polished_sunstone", 32,
                        "shatteredislands:sunstone_tiles", 24, "shatteredislands:chiseled_sunstone", 8);
                p.prop(bx, floorY + 2, bz, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:bread", 3);
            }
        }
        int pickA = corner == 1 ? length - 2 : 1;
        p.prop(f.x(pickA, cOf.applyAsInt(4)), floorY + 1, f.z(pickA, cOf.applyAsInt(4)), PropBlock.Pose.LEANING,
                pickA == 1 ? f.aDir().getOpposite() : f.aDir(), "minecraft:iron_pickaxe", 1);
        p.prop(f.x(mid, cOf.applyAsInt(depth - 4)), floorY + 1, f.z(mid, cOf.applyAsInt(depth - 4)), PropBlock.Pose.LYING,
                Direction.NORTH, "shatteredislands:raw_solarium", 2 + random.nextInt(3));
        int doorX = f.x(mid, cOf.applyAsInt(0)), doorZ = f.z(mid, cOf.applyAsInt(0));
        p.wear(rect, floorY, wallTop, doorX, doorZ);
    }

    // ---------------------------------------------------------------- the scientist's laboratory

    /** The laboratory's size: long side, short side; storey heights. */
    private static final int LAB_LENGTH = 11, LAB_WIDTH = 8;

    /**
     * An old house of a workshop, 11 by 8: a stone ground floor, a timber-framed upper one, a
     * flat roof with a railing and the observatory on it. Crammed: shelves, barrels, furnaces
     * and cauldrons all along the walls, a long bench down the middle with brewing stands and
     * glassware on it; above, bookshelves and a desk with the Research Log on it, papers about,
     * a clock on the wall. Something on the bench went wrong at one end: it burst, scorched the
     * room black around it, blew out the end wall and brought the floor and roof above down
     * into the room. On the roof the dome of the observatory, half fallen in, the telescope
     * still in it, a spyglass, a compass and his star charts lying about under it.
     */
    private static void lab(Ruins.Planner p) {
        RandomSource random = p.random;
        boolean alongX = random.nextBoolean();
        int len = LAB_LENGTH, wid = LAB_WIDTH;
        Ruins.Rect rect = p.siteNear(p.island.x(), p.island.z(), alongX ? len : wid, alongX ? wid : len, p.island.radius() * 0.35);
        if (rect == null) {
            return;
        }
        p.taken.add(rect);
        int floorY = p.level(rect, Blocks.COBBLESTONE);
        int upper = floorY + 4, roofY = floorY + 8;
        p.debug("laboratory", rect.x0(), floorY, rect.z0());
        Frame f = Frame.of(rect, alongX);
        // k: from the door's wall (0) to the back wall (wid - 1).
        boolean doorAtStart = random.nextBoolean();
        java.util.function.IntUnaryOperator cOf = k -> doorAtStart ? k : wid - 1 - k;
        Direction toBack = doorAtStart ? f.cDir() : f.cDir().getOpposite();
        // Which end it went wrong at; the other is the quiet end (the ladder, the desk, the dome).
        boolean blastAtStart = random.nextBoolean();
        int quietA = blastAtStart ? len - 2 : 1, inward = blastAtStart ? -1 : 1;
        Direction toQuiet = blastAtStart ? f.aDir() : f.aDir().getOpposite();
        // The shell.
        for (int a = 0; a < len; a++) {
            for (int c = 0; c < wid; c++) {
                int x = f.x(a, c), z = f.z(a, c);
                boolean onA = a == 0 || a == len - 1, onC = c == 0 || c == wid - 1;
                boolean edge = onA || onC, corner = onA && onC;
                Direction along = onC ? f.aDir() : f.cDir();
                p.set(x, floorY, z, edge ? Blocks.COBBLESTONE : random.nextInt(3) == 0 ? Blocks.STONE : Blocks.STONE_BRICKS);
                for (int y = floorY + 1; y <= roofY + 6; y++) {
                    if (!edge) {
                        if (y == upper || y == roofY) {
                            p.set(x, y, z, Blocks.SPRUCE_PLANKS);
                        } else {
                            p.remove(x, y, z);
                        }
                        continue;
                    }
                    boolean post = corner || (onC && a % 5 == 0) || (onA && c % 4 == 0 && c != 0);
                    if (y < upper) {
                        boolean window = !corner && y == floorY + 2 && (onC ? a % 3 == 1 : c == wid / 2);
                        if (corner) {
                            p.set(x, y, z, Blocks.DARK_OAK_LOG);
                        } else if (window) {
                            p.set(x, y, z, joined(Blocks.GLASS_PANE, along, along.getOpposite()));
                        } else {
                            int roll = random.nextInt(10);
                            p.set(x, y, z, roll < 5 ? Blocks.COBBLESTONE : roll < 8 ? Blocks.STONE_BRICKS : Blocks.MOSSY_COBBLESTONE);
                        }
                    } else if (y == upper || y == roofY) {
                        p.set(x, y, z, corner ? Blocks.DARK_OAK_LOG.defaultBlockState()
                                : Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, along.getAxis()));
                    } else if (y < roofY) {
                        boolean window = !post && y == upper + 2 && (onC ? a % 3 == 1 : c == wid / 2);
                        if (post) {
                            p.set(x, y, z, Blocks.DARK_OAK_LOG);
                        } else if (window) {
                            p.set(x, y, z, joined(Blocks.GLASS_PANE, along, along.getOpposite()));
                        } else {
                            p.set(x, y, z, random.nextInt(8) == 0 ? Blocks.OAK_PLANKS : Blocks.SPRUCE_PLANKS);
                        }
                    } else if (y == roofY + 1) {
                        // The railing round the roof.
                        List<Direction> sides = new ArrayList<>();
                        if (onC && a < len - 1) sides.add(f.aDir());
                        if (onC && a > 0) sides.add(f.aDir().getOpposite());
                        if (onA && c < wid - 1) sides.add(f.cDir());
                        if (onA && c > 0) sides.add(f.cDir().getOpposite());
                        p.set(x, y, z, joined(Blocks.DARK_OAK_FENCE, sides.toArray(Direction[]::new)));
                    } else {
                        p.remove(x, y, z);
                    }
                }
            }
        }
        // The door, in the middle of the long side.
        int doorA = len / 2;
        for (int y = floorY + 1; y <= floorY + 2; y++) {
            p.remove(f.x(doorA, cOf.applyAsInt(0)), y, f.z(doorA, cOf.applyAsInt(0)));
        }
        // The ladder at the quiet end, against the back wall, up through a hatch to the roof.
        int lx = f.x(quietA, cOf.applyAsInt(wid - 2)), lz = f.z(quietA, cOf.applyAsInt(wid - 2));
        for (int y = floorY + 1; y <= roofY; y++) {
            p.set(lx, y, lz, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, toBack.getOpposite()));
        }
        // Downstairs: things all along both long walls, a long bench (two wide) down the middle.
        Block[] along = {Blocks.BARREL, Blocks.BOOKSHELF, Blocks.CAULDRON, Blocks.FURNACE, Blocks.BOOKSHELF,
                Blocks.BARREL, Blocks.CRAFTING_TABLE, Blocks.CAULDRON, Blocks.BLAST_FURNACE};
        for (int a = 1; a <= len - 2; a++) {
            for (int k : new int[]{1, wid - 2}) {
                int x = f.x(a, cOf.applyAsInt(k)), z = f.z(a, cOf.applyAsInt(k));
                if (k == 1 && a == doorA || x == lx && z == lz) {
                    continue;
                }
                Direction out = k == 1 ? toBack : toBack.getOpposite();
                Block block = along[random.nextInt(along.length)];
                BlockState state = block.defaultBlockState();
                if (block == Blocks.FURNACE || block == Blocks.BLAST_FURNACE) {
                    state = state.setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING, out);
                } else if (block == Blocks.BARREL) {
                    state = state.setValue(BarrelBlock.FACING, out);
                }
                p.set(x, floorY + 1, z, state);
                int roll = random.nextInt(6);
                if (roll == 0 && (block == Blocks.BOOKSHELF || block == Blocks.BARREL)) {
                    p.set(x, floorY + 2, z, block == Blocks.BARREL ? Blocks.BARREL.defaultBlockState() : state);
                } else if (roll == 1 && block != Blocks.CAULDRON) {
                    p.set(x, floorY + 2, z, Blocks.FLOWER_POT);
                } else if (roll == 2 && block != Blocks.CAULDRON) {
                    p.set(x, floorY + 2, z, Blocks.CANDLE);
                }
            }
        }
        BlockState benchTop = Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        int bench0 = 3, bench1 = len - 4;
        for (int a = bench0; a <= bench1; a++) {
            for (int k = 3; k <= 4; k++) {
                p.set(f.x(a, cOf.applyAsInt(k)), floorY + 1, f.z(a, cOf.applyAsInt(k)), benchTop);
            }
        }
        // On the bench: brewing stands, glassware, redstone dust.
        int[][] onBench = {{bench0 + 1, 3}, {bench0 + 2, 4}, {bench1 - 1, 3}, {doorA, 4}, {doorA + 1, 3}};
        p.set(f.x(onBench[0][0], cOf.applyAsInt(onBench[0][1])), floorY + 2, f.z(onBench[0][0], cOf.applyAsInt(onBench[0][1])), Blocks.BREWING_STAND);
        p.set(f.x(onBench[2][0], cOf.applyAsInt(onBench[2][1])), floorY + 2, f.z(onBench[2][0], cOf.applyAsInt(onBench[2][1])), Blocks.BREWING_STAND);
        p.prop(f.x(onBench[1][0], cOf.applyAsInt(onBench[1][1])), floorY + 2, f.z(onBench[1][0], cOf.applyAsInt(onBench[1][1])),
                PropBlock.Pose.STANDING, toBack, "minecraft:glass_bottle", 2);
        p.prop(f.x(onBench[3][0], cOf.applyAsInt(onBench[3][1])), floorY + 2, f.z(onBench[3][0], cOf.applyAsInt(onBench[3][1])),
                PropBlock.Pose.STANDING, toBack.getOpposite(), "minecraft:glass_bottle", 2);
        p.prop(f.x(onBench[4][0], cOf.applyAsInt(onBench[4][1])), floorY + 2, f.z(onBench[4][0], cOf.applyAsInt(onBench[4][1])),
                PropBlock.Pose.LYING, Direction.NORTH, "minecraft:redstone", 6);
        // Upstairs: bookshelves along the walls, the desk at the quiet end with the Research Log on it.
        for (int a = 1; a <= len - 2; a++) {
            for (int k : new int[]{1, wid - 2}) {
                int x = f.x(a, cOf.applyAsInt(k)), z = f.z(a, cOf.applyAsInt(k));
                if (x == lx && z == lz || random.nextInt(5) == 0) {
                    continue;
                }
                p.set(x, upper + 1, z, random.nextInt(4) == 0 ? Blocks.BARREL : Blocks.BOOKSHELF);
                if (random.nextBoolean()) {
                    p.set(x, upper + 2, z, Blocks.BOOKSHELF);
                }
            }
        }
        int deskA = quietA + inward * 2;
        for (int k = 3; k <= 4; k++) {
            p.set(f.x(deskA, cOf.applyAsInt(k)), upper + 1, f.z(deskA, cOf.applyAsInt(k)),
                    k == 3 ? Blocks.CARTOGRAPHY_TABLE : Blocks.FLETCHING_TABLE);
        }
        p.prop(f.x(deskA, cOf.applyAsInt(3)), upper + 2, f.z(deskA, cOf.applyAsInt(3)), PropBlock.Pose.LYING, Direction.NORTH,
                "shatteredislands:shattered_chronicle_1", 1);
        p.prop(f.x(deskA, cOf.applyAsInt(4)), upper + 2, f.z(deskA, cOf.applyAsInt(4)), PropBlock.Pose.LYING, Direction.NORTH,
                "minecraft:paper", 3);
        p.prop(f.x(deskA + inward, cOf.applyAsInt(2)), upper + 1, f.z(deskA + inward, cOf.applyAsInt(2)), PropBlock.Pose.LYING,
                Direction.NORTH, "minecraft:paper", 2);
        p.prop(f.x(doorA, cOf.applyAsInt(5)), upper + 1, f.z(doorA, cOf.applyAsInt(5)), PropBlock.Pose.LYING, Direction.NORTH,
                "minecraft:paper", 2);
        p.prop(f.x(quietA, cOf.applyAsInt(3)), upper + 2, f.z(quietA, cOf.applyAsInt(3)), PropBlock.Pose.HANGING, toQuiet,
                "minecraft:clock", 1);
        // The observatory on the roof, over the quiet half.
        int domeA = quietA + inward * 3, domeC = wid / 2;
        observatory(p, f.x(domeA, domeC), roofY, f.z(domeA, domeC), toQuiet.getOpposite());
        // What went wrong, at the bench's other end.
        int blastA = blastAtStart ? bench0 : bench1;
        accident(p, f, blastA, cOf.applyAsInt(3), floorY, upper, roofY, blastAtStart ? 0 : len - 1, blastAtStart ? f.aDir().getOpposite() : f.aDir());
    }

    /**
     * Something on the bench at (a, c) burst: whatever stood close is gone, the room round it
     * scorched black, the floor above and the roof over it fallen in (their timber lying in the
     * room), and the end wall nearest (endA, facing out) blown out, its stones thrown outside.
     * The ground is untouched. Containers and things lying about are spared.
     */
    private static void accident(Ruins.Planner p, Frame f, int a, int c, int floorY, int upper, int roofY, int endA, Direction out) {
        RandomSource random = p.random;
        int bx = f.x(a, c), by = floorY + 1, bz = f.z(a, c);
        // Gone: what stood close, and the floor and roof over it.
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                double flat = Math.hypot(dx, dz);
                for (int y = floorY + 1; y <= roofY + 1; y++) {
                    int x = bx + dx, z = bz + dz;
                    double d = Math.sqrt(flat * flat + (y - by) * (y - by) * 1.5);
                    BlockState planned = p.at(x, y, z);
                    if (planned == null || planned.isAir() || p.isContainer(x, y, z)) {
                        continue;
                    }
                    boolean overhead = y >= upper && flat < 2.2 + random.nextDouble();
                    if (d < 1.8 || overhead) {
                        p.remove(x, y, z);
                    } else if (d < 4.5 && full(planned) && random.nextInt(10) < 6) {
                        p.set(x, y, z, pick(random, Blocks.BLACKSTONE, Blocks.COAL_BLOCK, Blocks.COBBLED_DEEPSLATE, Blocks.BLACKSTONE));
                    }
                }
                // The floor scorched.
                if (flat < 3.5 && random.nextInt(3) < 2) {
                    p.set(bx + dx, floorY, bz + dz, random.nextBoolean() ? Blocks.BLACKSTONE : Blocks.COAL_BLOCK);
                }
            }
        }
        // The end wall blown out round the bench's line.
        for (int dc = -2; dc <= 2; dc++) {
            for (int y = floorY + 1; y <= upper + 1; y++) {
                int x = f.x(endA, c + dc), z = f.z(endA, c + dc);
                double chance = 0.9 - Math.abs(dc) * 0.2 - (y - floorY - 1) * 0.12;
                if (random.nextDouble() < chance && !p.isContainer(x, y, z)) {
                    p.remove(x, y, z);
                }
            }
        }
        // The timber that fell, lying in the room; stones thrown out through the hole.
        for (int i = 0; i < 10; i++) {
            int x = bx + random.nextInt(5) - 2, z = bz + random.nextInt(5) - 2;
            int y = floorY + 1;
            while (p.at(x, y, z) != null && !p.at(x, y, z).isAir() && y < upper) {
                y++;
            }
            if (y < upper && !p.isContainer(x, y, z)) {
                p.set(x, y, z, pick(random, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, Blocks.DARK_OAK_LOG, Blocks.SPRUCE_PLANKS,
                        Blocks.COBBLESTONE));
            }
        }
        int wx = f.x(endA, c), wz = f.z(endA, c);
        for (int i = 0; i < 9; i++) {
            double dist = 2 + random.nextDouble() * 4, spread = random.nextGaussian() * 1.8;
            Direction side = out.getClockWise();
            int x = wx + (int) Math.round(out.getStepX() * dist + side.getStepX() * spread);
            int z = wz + (int) Math.round(out.getStepZ() * dist + side.getStepZ() * spread);
            p.rubble(x, z, pick(random, Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.BLACKSTONE,
                    Blocks.SPRUCE_PLANKS, Blocks.COBBLESTONE_SLAB));
        }
    }

    /**
     * The dome on the roof: radius 3, ribs of weathered copper with glass between, on a ring of
     * timber; most of one side fallen in, glass broken out elsewhere, so that only its shape can
     * still be made out. The telescope under it, aimed out through the gap; a spyglass, a
     * compass and papers lying on the floor round it.
     */
    private static void observatory(Ruins.Planner p, int cx, int roofY, int cz, Direction away) {
        RandomSource random = p.random;
        int r = 3;
        double fallen = random.nextDouble() * Math.PI * 2;
        for (int dx = -r - 1; dx <= r + 1; dx++) {
            for (int dz = -r - 1; dz <= r + 1; dz++) {
                for (int dy = 0; dy <= r + 1; dy++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (Math.abs(d - r) > 0.5) {
                        continue;
                    }
                    int x = cx + dx, y = roofY + 1 + dy, z = cz + dz;
                    double angle = Math.atan2(dz, dx);
                    boolean rib = Math.abs(Math.sin(angle * 2)) < 0.25 || dy == r;
                    boolean onFallenSide = Math.cos(angle - fallen) > -0.1 && dy > 0;
                    if (dy == 0) {
                        p.set(x, y, z, Blocks.DARK_OAK_PLANKS);
                    } else if (onFallenSide && random.nextInt(10) < 8 || !rib && random.nextInt(10) < 4) {
                        p.remove(x, y, z);
                    } else {
                        p.set(x, y, z, rib ? Blocks.WEATHERED_CUT_COPPER : Blocks.GLASS);
                    }
                }
            }
        }
        // The telescope, aimed out through the gap and up.
        CompoundTag telescope = tag("shatteredislands:telescope");
        telescope.putFloat("yaw", (float) Math.toDegrees(fallen) - 90);
        telescope.putFloat("pitch", -30 - random.nextInt(25));
        p.entity(cx, roofY + 1, cz, LandmarkBlocks.TELESCOPE.get().defaultBlockState()
                .setValue(TelescopeBlock.FACING, Direction.fromYRot(Math.toDegrees(fallen) - 90)), telescope);
        // What he used up here, left lying about the floor under the dome.
        Direction cw = away.getClockWise(), ccw = away.getCounterClockWise();
        p.prop(cx + away.getStepX() * 2, roofY + 1, cz + away.getStepZ() * 2, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:spyglass", 1);
        p.prop(cx + cw.getStepX() * 2, roofY + 1, cz + cw.getStepZ() * 2, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:compass", 1);
        p.prop(cx + ccw.getStepX() * 2, roofY + 1, cz + ccw.getStepZ() * 2, PropBlock.Pose.LYING, Direction.NORTH, "minecraft:paper", 6);
        p.prop(cx + away.getStepX() + cw.getStepX(), roofY + 1, cz + away.getStepZ() + cw.getStepZ(), PropBlock.Pose.LYING,
                Direction.NORTH, "minecraft:paper", 6);
    }

    // ---------------------------------------------------------------- the rift's pillars

    /** How far out the pillars stand from the rift: just outside the hole. */
    private static final int PILLAR_MIN = 26, PILLAR_MAX = 31;

    private enum Condition {
        WHOLE, WEATHERED, BROKEN
    }

    /**
     * Four pillars round the rift, close by the hole, one each way, all different: 2 to 4 thick,
     * 16 to 34 high, of dark deepslate with a band of sunstone, on a wider foot and under a
     * wider head. Between them they held the sword up over the hole on great chains; it fell,
     * and cut the rift. From under each head a chain still hangs, slack, down the pillar's face,
     * snapped off (a broken link at its end), some down to the foot and lying on the ground.
     * Some pillars are weathered, chipped and cracked; one or two broke, their tops lying by
     * them, their chains fallen and lying on the ground. Against the side of a standing one sits
     * the dead man, a book on his knees.
     */
    static void riftPillars(Ruins.Planner p) {
        RandomSource random = p.random;
        List<Direction> ways = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        java.util.Collections.shuffle(ways, new java.util.Random(random.nextLong()));
        int[] radii = {2, 3, 3, 4};
        int[] heights = {16 + random.nextInt(5), 21 + random.nextInt(5), 26 + random.nextInt(5), 31 + random.nextInt(4)};
        Condition[] conditions = new Condition[4];
        int broken = 0;
        for (int i = 0; i < 4; i++) {
            int roll = random.nextInt(20);
            conditions[i] = roll < 7 ? Condition.WHOLE : roll < 14 || broken >= 2 ? Condition.WEATHERED : Condition.BROKEN;
            if (conditions[i] == Condition.BROKEN) {
                broken++;
            }
        }
        if (broken == 0) {
            conditions[1 + random.nextInt(3)] = Condition.BROKEN;
        }
        int corpseAt = random.nextInt(4);
        int[][] standingAt = new int[4][];  // x, z, radius of those that stand whole
        for (int i = 0; i < 4; i++) {
            Direction way = ways.get(i), in = way.getOpposite();
            int pr = radii[(i + 1) % 4], height = heights[i];
            // Just outside the hole; further out where its edge comes further.
            int dist = PILLAR_MIN + random.nextInt(PILLAR_MAX - PILLAR_MIN + 1);
            Integer baseY = null;
            for (; dist <= PILLAR_MAX + 10; dist++) {
                baseY = pillarBase(p, way.getStepX() * dist, way.getStepZ() * dist, pr + 1);
                if (baseY != null) {
                    break;
                }
            }
            if (baseY == null) {
                continue;
            }
            int px = way.getStepX() * dist, pz = way.getStepZ() * dist;
            p.debug("rift pillar (" + conditions[i].name().toLowerCase(java.util.Locale.ROOT) + ")", px, baseY, pz);
            int standing = conditions[i] == Condition.BROKEN ? (int) (height * (0.35 + random.nextDouble() * 0.25)) : height;
            pillar(p, px, baseY, pz, pr, height, standing, conditions[i]);
            int from = dist - pr - 1;
            if (conditions[i] == Condition.BROKEN) {
                // Its chain fell with it, and lies on the ground in towards the rift.
                fallenTop(p, px, baseY + standing, pz, pr, height - standing, way);
                groundChain(p, way, from - 1, null, 3 + random.nextInt(5));
            } else {
                // The chain: one link out from under the head, then hanging down the pillar's face by its
                // own weight, nothing pulling on it since the sword fell; the end snapped off. A long
                // one reaches down to the pillar's foot, and the rest of it lies on the ground.
                int chainY = baseY + height - 1;
                p.set(px + in.getStepX() * pr, chainY, pz + in.getStepZ() * pr, Blocks.CHISELED_POLISHED_BLACKSTONE);
                int ax = way.getStepX() * from, az = way.getStepZ() * from;
                chain(p, ax, chainY, az, way.getAxis());
                int bottom = Math.max(chainY - 3 - random.nextInt(Math.max(1, height - 4)), baseY + 3);  // the foot below
                for (int y = chainY - 1; y >= bottom; y--) {
                    chain(p, ax, y, az, Direction.Axis.Y);
                }
                if (bottom == baseY + 3) {
                    groundChain(p, way, from - 1, new int[]{ax, bottom, az}, 1 + random.nextInt(3));
                } else {
                    brokenLink(p, ax, bottom, az, Direction.DOWN);
                }
            }
            if (conditions[i] != Condition.BROKEN) {
                standingAt[i] = new int[]{px, pz, pr};
            }
        }
        deadMan(p, ways, standingAt, corpseAt);
        joinChains(p);
    }

    /**
     * Sits the dead man against a standing pillar (from the given one on, the first with room): one of
     * its sides, not facing into the rift, else its outer side. Last of all, so nothing is laid over him.
     */
    private static void deadMan(Ruins.Planner p, List<Direction> ways, int[][] standing, int first) {
        boolean clockwise = p.random.nextBoolean();
        // Where nothing else lies if there is such a place, else in place of what does.
        for (boolean clear : new boolean[]{true, false}) {
            for (int n = 0; n < 4; n++) {
                int i = (first + n) % 4;
                if (standing[i] == null) {
                    continue;
                }
                Direction way = ways.get(i), side = clockwise ? way.getClockWise() : way.getCounterClockWise();
                for (Direction against : new Direction[]{side, side.getOpposite(), way}) {
                    int x = standing[i][0] + against.getStepX() * (standing[i][2] + 2);
                    int z = standing[i][1] + against.getStepZ() * (standing[i][2] + 2);
                    Integer g = p.ground(x, z);
                    if (g == null || clear && (p.at(x, g + 1, z) != null || p.at(x, g + 2, z) != null)) {
                        continue;
                    }
                    p.set(x, g + 1, z, LandmarkBlocks.CORPSE.get().defaultBlockState().setValue(CorpseBlock.FACING, against));
                    p.remove(x, g + 2, z);
                    p.debug("corpse", x, g + 1, z);
                    return;
                }
            }
        }
    }

    /** A link, for now closed and on its own; joinChains joins it to the others once all are planned. */
    private static void chain(Ruins.Planner p, int x, int y, int z, Direction.Axis axis) {
        p.set(x, y, z, BigChainBlock.connect(LandmarkBlocks.BIG_CHAIN.get().defaultBlockState(), x, y, z, axis, d -> false, d -> false));
    }

    /** The link a chain ends in, snapped through on this side. */
    private static void brokenLink(Ruins.Planner p, int x, int y, int z, Direction broken) {
        p.set(x, y, z, LandmarkBlocks.BROKEN_BIG_CHAIN.get().defaultBlockState().setValue(BrokenBigChainBlock.FACING, broken));
    }

    /** Joins every planned link to the links (and the solid blocks it hangs from) next to it. */
    private static void joinChains(Ruins.Planner p) {
        List<Ruins.Placed> links = new ArrayList<>();
        for (Ruins.Placed placed : p.planned()) {
            if (placed.state().getBlock() instanceof BigChainBlock || placed.state().getBlock() instanceof BrokenBigChainBlock) {
                links.add(placed);
            }
        }
        for (Ruins.Placed link : links) {
            int x = link.x(), y = link.y(), z = link.z();
            java.util.function.Predicate<Direction> joined = d -> {
                BlockState next = p.at(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
                return next != null && BigChainBlock.joins(next, d.getOpposite());
            };
            java.util.function.Predicate<Direction> solid = d -> {
                int nx = x + d.getStepX(), ny = y + d.getStepY(), nz = z + d.getStepZ();
                BlockState next = p.at(nx, ny, nz);
                if (next != null) {
                    return full(next);
                }
                Integer g = p.ground(nx, nz);
                return g != null && ny <= g;
            };
            p.set(x, y, z, link.state().getBlock() instanceof BrokenBigChainBlock
                    ? BrokenBigChainBlock.connect(link.state(), x, y, z, joined, solid)
                    : BigChainBlock.connect(link.state(), x, y, z, BigChainBlock.axisOf(link.state()), joined, solid));
        }
    }

    /**
     * A chain lying on the ground in towards the rift from s = from, up and down with the ground,
     * links long, its last link broken; going on from the link at previous ({x, y, z}) if given.
     * It stops short at the hole's edge.
     */
    private static void groundChain(Ruins.Planner p, Direction way, int from, int[] previous, int links) {
        int prevX = previous == null ? 0 : previous[0], prevY = previous == null ? Integer.MIN_VALUE : previous[1];
        int prevZ = previous == null ? 0 : previous[2];
        int[] last = null;
        boolean steppedDown = false;   // the last link is the foot of a step down, joined from above
        for (int s = from; s >= from - links + 1 && s >= 0; s--) {
            int x = way.getStepX() * s, z = way.getStepZ() * s;
            Integer g = p.ground(x, z);
            if (g == null) {
                break;
            }
            int y = g + 1;
            if (prevY != Integer.MIN_VALUE && y != prevY) {
                // A step: links up or down to the new height, on the lower side.
                int colX = y < prevY ? x : prevX, colZ = y < prevY ? z : prevZ;
                for (int sy = Math.min(y, prevY); sy <= Math.max(y, prevY); sy++) {
                    chain(p, colX, sy, colZ, Direction.Axis.Y);
                }
            }
            chain(p, x, y, z, way.getAxis());
            last = new int[]{x, y, z};
            steppedDown = prevY != Integer.MIN_VALUE && y < prevY;
            prevX = x;
            prevZ = z;
            prevY = y;
        }
        if (last != null) {
            // A broken link joins only across from its break: at the foot of a step that is up, so it breaks into the ground.
            brokenLink(p, last[0], last[1], last[2], steppedDown ? Direction.DOWN : way.getOpposite());
        } else if (previous != null) {
            brokenLink(p, previous[0], previous[1], previous[2], Direction.DOWN);
        }
    }

    /** The highest ground under a pillar's foot here, or null if part of it would hang over the edge or the hole. */
    private static Integer pillarBase(Ruins.Planner p, int px, int pz, int r) {
        int high = Integer.MIN_VALUE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > (r + 0.5) * (r + 0.5)) {
                    continue;
                }
                Integer g = p.ground(px + dx, pz + dz);
                if (g == null) {
                    return null;
                }
                high = Math.max(high, g);
            }
        }
        return high;
    }

    private static BlockState shaftStone(RandomSource random, Condition condition) {
        int roll = random.nextInt(20) + (condition == Condition.WHOLE ? 0 : 4);
        return (roll < 11 ? Blocks.DEEPSLATE_BRICKS : roll < 15 ? Blocks.DEEPSLATE_TILES : roll < 19 ? Blocks.CRACKED_DEEPSLATE_BRICKS
                : roll < 21 ? Blocks.CRACKED_DEEPSLATE_TILES : Blocks.COBBLED_DEEPSLATE).defaultBlockState();
    }

    /**
     * A pillar, height high when whole; standing is how much of it stands (less if it broke,
     * its top ragged). Weathered ones have stones chipped out of the shaft and the head.
     */
    private static void pillar(Ruins.Planner p, int px, int baseY, int pz, int r, int height, int standing, Condition condition) {
        RandomSource random = p.random;
        int bandY = baseY + height / 2;
        int chips = condition == Condition.WHOLE ? 40 : 7;
        for (int dx = -r - 1; dx <= r + 1; dx++) {
            for (int dz = -r - 1; dz <= r + 1; dz++) {
                double d = Math.hypot(dx, dz);
                int x = px + dx, z = pz + dz;
                if (d > r + 1.5) {
                    continue;
                }
                p.footing(x, z, baseY + 1, Blocks.POLISHED_BLACKSTONE_BRICKS);
                boolean shaft = d <= r + 0.5, outer = d >= r - 0.5;
                int top = condition == Condition.BROKEN ? baseY + standing + random.nextInt(4) - 2 : baseY + height + 2;
                for (int y = baseY + 1; y <= top; y++) {
                    boolean footLevel = y <= baseY + 2, headLevel = y > baseY + height;
                    boolean chipped = (outer || headLevel || footLevel && !shaft) && random.nextInt(chips) == 0 && y > baseY + 1;
                    if (chipped) {
                        continue;
                    }
                    if (footLevel || headLevel) {
                        p.set(x, y, z, headLevel && y == baseY + height + 2 && d < 1
                                ? Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState()
                                : condition != Condition.WHOLE && random.nextInt(5) == 0
                                ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                                : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
                    } else if (shaft) {
                        if (outer && (y == bandY || y == bandY + 1)) {
                            p.set(x, y, z, Sunstone.CHISELED_SUNSTONE.get());
                        } else {
                            p.set(x, y, z, shaftStone(random, condition));
                        }
                    }
                }
            }
        }
        if (condition != Condition.WHOLE) {
            for (int i = 0; i < (condition == Condition.BROKEN ? 14 : 5); i++) {
                double a = random.nextDouble() * Math.PI * 2, dist = r + 2 + random.nextDouble() * 4;
                p.rubble(px + (int) Math.round(Math.cos(a) * dist), pz + (int) Math.round(Math.sin(a) * dist),
                        pick(random, Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS,
                                Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.DEEPSLATE_BRICK_SLAB));
            }
        }
    }

    /** The top of a pillar that broke, lying on the ground beside it, its head at the far end. */
    private static void fallenTop(Ruins.Planner p, int px, int breakY, int pz, int r, int length, Direction way) {
        RandomSource random = p.random;
        int fallen = Math.max(4, Math.min(length, 12));
        Direction side = random.nextBoolean() ? way.getClockWise() : way.getCounterClockWise();
        // Off to one side, a little outwards, away from the hole.
        double angle = Math.atan2(side.getStepZ() + way.getStepZ() * 0.3, side.getStepX() + way.getStepX() * 0.3)
                + (random.nextDouble() - 0.5) * 0.4;
        double sx = px + 0.5 + Math.cos(angle) * (r + 2), sz = pz + 0.5 + Math.sin(angle) * (r + 2);
        int total = fallen + 2;
        if (carries(p, sx, sz, angle, total, r)) {
            lying(p, sx, sz, angle, total, 0, r + 0.3, false, new int[0],
                    along -> along >= fallen ? (random.nextInt(4) == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS
                            : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState() : shaftStone(random, Condition.BROKEN),
                    Blocks.POLISHED_BLACKSTONE_BRICKS);
        } else {
            for (int i = 0; i < 20; i++) {
                double a = random.nextDouble() * Math.PI * 2, dist = r + 1 + random.nextDouble() * 6;
                p.rubble(px + (int) Math.round(Math.cos(a) * dist), pz + (int) Math.round(Math.sin(a) * dist),
                        shaftStone(random, Condition.BROKEN));
            }
        }
    }
}
