package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.sunstone.Sunstone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bridges and chains from a big island (a giant, or the central island) to the small fragments
 * floating around it. Every fragment is joined to it, measured between the nearest edges:
 * <ul>
 *   <li>If they are close in height (a slope of at most {@link #MAX_SLOPE}, {@link #MAX_BRIDGE_RISE}
 *       blocks at most), by a walkable bridge, 5 wide: of sunstone bricks with a parapet, or of
 *       planks with fences, posts and a log beam (oak, spruce or birch). It climbs with stairs and has
 *       lanterns at both ends.</li>
 *   <li>Otherwise (too far, too steep, or land in the way) by magic: a swaying stream of golden light hanging between the bottoms of the two,
 *       under their centres (drawn by the game, not made of blocks). Where it comes out of the
 *       stone is kept as coordinates, not marked by any block (see MagicLinks and MagicStream).</li>
 * </ul>
 * Separate islands are never joined. Nothing is built through other land (such as another
 * fragment). The links of one island are worked out once and each chunk places its own part, so
 * they are the same whichever chunk generates first.
 */
public final class Bridges {
    /** Fragments closer than this (they nearly touch) or farther than that are not joined. */
    private static final double MIN_SPAN = 3, MAX_SPAN = 80;
    private static final double MAX_SLOPE = 0.45;
    private static final int MAX_BRIDGE_RISE = 20;
    /** Bridges and chains start this far inside the island edges. */
    private static final int INLAND = 2;
    /** Wooden bridges get a post every this many blocks along each side. */
    private static final int POST_EVERY = 6;
    private static final ResourceLocation RANDOM_ID =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "bridges");

    /** A block to place, with its block entity's data if it has one. */
    private record Placed(int x, int y, int z, BlockState state, net.minecraft.nbt.CompoundTag entity) {
        Placed(int x, int y, int z, BlockState state) {
            this(x, y, z, state, null);
        }
    }

    private record Key(int cellX, int cellZ, long seed) {}

    /** One end: a piece of land, its centre and the height of its top. */
    private record Land(double x, double z, int y, double radius) {}

    /** What one island cell holds: the blocks of its bridges and its magic links. */
    private record Plan(List<Placed> blocks, List<MagicLinks.Link> magic) {}

    private static final Map<Key, Plan> CACHE = new ConcurrentHashMap<>();

    private enum Style {
        SUNSTONE, OAK, SPRUCE, BIRCH
    }

    private Bridges() {}

    /** Places the parts of bridges and chains that fall in this chunk. */
    static void place(ChunkAccess chunk, IslandChunkGenerator generator, RandomState randomState, Heightmap... heightmaps) {
        ChunkPos pos = chunk.getPos();
        int spacing = generator.spacing();
        // A chunk lies in one cell, and an island and its fragments stay inside their cell.
        int cx = IslandLayout.cell(pos.getMiddleBlockX(), spacing);
        int cz = IslandLayout.cell(pos.getMiddleBlockZ(), spacing);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Placed placed : links(generator, randomState, cx, cz).blocks()) {
            if (placed.x() >> 4 != pos.x || placed.z() >> 4 != pos.z
                    || placed.y() < chunk.getMinBuildHeight() || placed.y() >= chunk.getMaxBuildHeight()) {
                continue;
            }
            at.set(placed.x(), placed.y(), placed.z());
            BlockState state = placed.state();
            if (state.isAir() && chunk.getBlockState(at).isAir()) {
                continue;
            }
            chunk.setBlockState(at, state, false);
            for (Heightmap heightmap : heightmaps) {
                heightmap.update(placed.x() & 15, placed.y(), placed.z() & 15, state);
            }
        }
    }

    /** The magic links of the island in this cell (see MagicLinks). */
    static List<MagicLinks.Link> magicLinks(IslandChunkGenerator generator, RandomState randomState, int cellX, int cellZ) {
        return links(generator, randomState, cellX, cellZ).magic();
    }

    /** Every block of the bridges, and every magic link, of the island in this cell. */
    private static Plan links(IslandChunkGenerator generator, RandomState randomState, int cellX, int cellZ) {
        long seed = randomState.getOrCreateRandomFactory(RANDOM_ID).at(cellX, 0, cellZ).nextLong();
        Key key = new Key(cellX, cellZ, seed);
        Plan cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        List<Placed> built = new ArrayList<>();
        List<MagicLinks.Link> magic = new ArrayList<>();
        try {
            IslandLayout.IslandInfo body = generator.islandInfo(cellX, cellZ, randomState);
            if (body != null) {
                List<IslandLayout.Fragment> fragments = generator.fragments(cellX, cellZ, randomState);
                RandomSource random = randomState.getOrCreateRandomFactory(RANDOM_ID).at(cellX, 1, cellZ);
                Land island = new Land(body.x(), body.z(), body.y(), body.radius());
                for (IslandLayout.Fragment fragment : fragments) {
                    Style style = Style.values()[random.nextInt(10) < 4 ? 0 : 1 + random.nextInt(3)];
                    built.addAll(connect(generator, randomState, island,
                            new Land(fragment.x(), fragment.z(), fragment.y(), fragment.radius()), style, magic));
                }
            }
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Shattered Islands: could not lay out the bridges of cell {},{}",
                    cellX, cellZ, e);
            built = List.of();
            magic = List.of();
        }
        if (CACHE.size() > 1024) {
            CACHE.clear();
        }
        Plan plan = new Plan(List.copyOf(built), List.copyOf(magic));
        CACHE.put(key, plan);
        return plan;
    }

    /** A bridge from the island to one of its fragments, or else a magic link (added to magic). */
    private static List<Placed> connect(IslandChunkGenerator generator, RandomState randomState, Land a, Land b, Style style,
                                        List<MagicLinks.Link> magic) {
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double length = Math.hypot(dx, dz);
        if (length < 1) {
            return List.of();
        }
        double ux = dx / length, uz = dz / length;
        double edgeA = edge(generator, randomState, a, ux, uz, length);
        double edgeB = edge(generator, randomState, b, -ux, -uz, length);
        List<Placed> bridge = bridge(generator, randomState, a, b, style, ux, uz, length, edgeA, edgeB);
        if (bridge != null) {
            return bridge;
        }
        // Where no bridge fits, magic always does.
        MagicLinks.Link link = magicLink(generator, randomState, a, b, ux, uz,
                edgeA > 0 ? edgeA : a.radius(), edgeB > 0 ? edgeB : b.radius());
        if (link != null) {
            magic.add(link);
        }
        return List.of();
    }

    /** A walkable bridge between the two, or null where none fits (too far, too steep, land in the way). */
    private static List<Placed> bridge(IslandChunkGenerator generator, RandomState randomState, Land a, Land b, Style style,
                                       double ux, double uz, double length, double edgeA, double edgeB) {
        double span = length - edgeA - edgeB;
        if (edgeA <= INLAND || edgeB <= INLAND || span < MIN_SPAN || span > MAX_SPAN) {
            return null;
        }
        double startX = a.x() + ux * (edgeA - INLAND), startZ = a.z() + uz * (edgeA - INLAND);
        double endX = b.x() - ux * (edgeB - INLAND), endZ = b.z() - uz * (edgeB - INLAND);
        Integer topA = surface(generator, randomState, (int) Math.round(startX), (int) Math.round(startZ), a.y());
        Integer topB = surface(generator, randomState, (int) Math.round(endX), (int) Math.round(endZ), b.y());
        if (topA == null || topB == null) {
            return null;
        }
        int rise = topB - topA;
        double run = span + 2 * INLAND;
        if (Math.abs(rise) > Math.min(MAX_BRIDGE_RISE, Math.max(2, run * MAX_SLOPE))) {
            return null;
        }
        // Checked for other land in the way, leaving out the ends, which touch the edges.
        for (double s = edgeA + 2; s <= length - edgeB - 2; s += 1) {
            double t = (s - (edgeA - INLAND)) / run;
            int y = (int) Math.round(topA + rise * t);
            if (blocked(generator, randomState, a.x() + ux * s, a.z() + uz * s, y - 1, y + 3)) {
                return null;
            }
        }
        return deck(style, startX, startZ, topA, endX, endZ, topB);
    }

    /** How far from the land's centre, towards (ux, uz), it reaches. */
    private static double edge(IslandChunkGenerator generator, RandomState randomState, Land land,
                               double ux, double uz, double length) {
        double last = -1;
        int emptyRun = 0;
        for (double s = 0; s < length; s += 1) {
            int x = (int) Math.round(land.x() + ux * s), z = (int) Math.round(land.z() + uz * s);
            if (surface(generator, randomState, x, z, land.y()) != null) {
                last = s;
                emptyRun = 0;
            } else if (last >= 0 && ++emptyRun >= 2) {
                break;
            }
        }
        return last;
    }

    /** The column of the land near height baseY at x, z, or null. */
    private static IslandLayout.Column column(IslandChunkGenerator generator, RandomState randomState, int x, int z, int baseY) {
        IslandLayout.Column best = null;
        for (IslandLayout.Column column : generator.columns(x, z, randomState)) {
            if (column.bottom() <= baseY + 2 && column.top() >= baseY - 12
                    && (best == null || Math.abs(column.top() - baseY) < Math.abs(best.top() - baseY))) {
                best = column;
            }
        }
        return best;
    }

    /** The top of the land near height baseY at x, z (not other land above or below it), or null. */
    private static Integer surface(IslandChunkGenerator generator, RandomState randomState, int x, int z, int baseY) {
        Integer best = null;
        for (IslandLayout.Column column : generator.columns(x, z, randomState)) {
            if (column.bottom() <= baseY + 2 && column.top() >= baseY - 12
                    && (best == null || Math.abs(column.top() - baseY) < Math.abs(best - baseY))) {
                best = column.top();
            }
        }
        return best;
    }

    private static boolean blocked(IslandChunkGenerator generator, RandomState randomState, double x, double z, int low, int high) {
        for (IslandLayout.Column column : generator.columns((int) Math.round(x), (int) Math.round(z), randomState)) {
            if (column.top() >= low && column.bottom() <= high) {
                return true;
            }
        }
        return false;
    }

    // ---- Bridges ----

    private record Cell(int y, boolean deck, boolean centre, double along) {}

    private static List<Placed> deck(Style style, double x0, double z0, int y0, double x1, double z1, int y1) {
        double dx = x1 - x0, dz = z1 - z0;
        double length = Math.hypot(dx, dz);
        double px = -dz / length, pz = dx / length;
        int rise = y1 - y0;
        // The main direction, for stairs and log beams.
        boolean alongX = Math.abs(dx) >= Math.abs(dz);
        Direction uphill = alongX ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
        if (rise < 0) {
            uphill = uphill.getOpposite();
        }

        Map<Long, Cell> cells = new HashMap<>();
        int steps = (int) Math.ceil(length * 4);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double cx = x0 + dx * t, cz = z0 + dz * t;
            int y = (int) Math.round(y0 + rise * t);
            for (double w = -2; w <= 2; w += 0.5) {
                int x = (int) Math.round(cx + px * w), z = (int) Math.round(cz + pz * w);
                long key = BlockPos.asLong(x, 0, z);
                boolean deck = Math.abs(w) <= 1.5;
                Cell old = cells.get(key);
                if (old == null || deck && !old.deck() || Math.abs(w) <= 0.5 && !old.centre()) {
                    cells.put(key, new Cell(y, deck || old != null && old.deck(), Math.abs(w) <= 0.5, t * length));
                }
            }
        }

        BlockState floor, rail, beam, post, stairs, light = Blocks.LANTERN.defaultBlockState();
        switch (style) {
            case SUNSTONE -> {
                floor = Sunstone.SUNSTONE_BRICKS.get().defaultBlockState();
                rail = Sunstone.POLISHED_SUNSTONE.get().defaultBlockState();
                beam = Sunstone.SUNSTONE_TILES.get().defaultBlockState();
                post = Sunstone.SUNSTONE_PILLAR.get().defaultBlockState();
                stairs = Sunstone.SUNSTONE_BRICK_STAIRS.get().defaultBlockState();
            }
            case SPRUCE -> {
                floor = Blocks.SPRUCE_PLANKS.defaultBlockState();
                rail = Blocks.SPRUCE_FENCE.defaultBlockState();
                beam = Blocks.SPRUCE_LOG.defaultBlockState();
                post = beam;
                stairs = Blocks.SPRUCE_STAIRS.defaultBlockState();
            }
            case BIRCH -> {
                floor = Blocks.BIRCH_PLANKS.defaultBlockState();
                rail = Blocks.BIRCH_FENCE.defaultBlockState();
                beam = Blocks.BIRCH_LOG.defaultBlockState();
                post = beam;
                stairs = Blocks.BIRCH_STAIRS.defaultBlockState();
            }
            default -> {
                floor = Blocks.OAK_PLANKS.defaultBlockState();
                rail = Blocks.OAK_FENCE.defaultBlockState();
                beam = Blocks.OAK_LOG.defaultBlockState();
                post = beam;
                stairs = Blocks.OAK_STAIRS.defaultBlockState();
            }
        }
        if (beam.hasProperty(RotatedPillarBlock.AXIS)) {
            beam = beam.setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
        }
        boolean fences = rail.getBlock() instanceof CrossCollisionBlock;

        List<Placed> out = new ArrayList<>();
        for (Map.Entry<Long, Cell> entry : cells.entrySet()) {
            int x = BlockPos.getX(entry.getKey()), z = BlockPos.getZ(entry.getKey());
            Cell cell = entry.getValue();
            int y = cell.y();
            // Room to walk.
            for (int up = 1; up <= 3; up++) {
                if (cell.deck() || up >= 2) {
                    out.add(new Placed(x, y + up, z, Blocks.AIR.defaultBlockState()));
                }
            }
            Cell behind = cells.get(BlockPos.asLong(x - uphill.getStepX(), 0, z - uphill.getStepZ()));
            boolean step = cell.deck() && behind != null && behind.deck() && behind.y() == y - 1;
            out.add(new Placed(x, y, z, step ? stairs.setValue(StairBlock.FACING, uphill) : floor));
            if (cell.centre()) {
                out.add(new Placed(x, y - 1, z, beam));
            }
            if (!cell.deck()) {
                boolean isPost = fences && ((int) Math.round(cell.along())) % POST_EVERY == 0;
                boolean chiseled = !fences && ((int) Math.round(cell.along())) % 8 == 0;
                BlockState top = isPost ? post : chiseled ? Sunstone.CHISELED_SUNSTONE.get().defaultBlockState() : rail;
                out.add(new Placed(x, y + 1, z, top));
            }
        }
        // Fences placed by world generation do not join up by themselves.
        if (fences) {
            for (int i = 0; i < out.size(); i++) {
                Placed placed = out.get(i);
                if (placed.state().getBlock() != rail.getBlock()) {
                    continue;
                }
                BlockState joined = placed.state();
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    long next = BlockPos.asLong(placed.x() + direction.getStepX(), 0, placed.z() + direction.getStepZ());
                    Cell other = cells.get(next);
                    boolean join = other != null && !other.deck() && other.y() + 1 == placed.y();
                    joined = joined.setValue(property(direction), join);
                }
                out.set(i, new Placed(placed.x(), placed.y(), placed.z(), joined));
            }
        }
        // Lanterns on posts at both ends.
        for (double end : new double[]{0, 1}) {
            double cx = x0 + dx * end, cz = z0 + dz * end;
            int y = (int) Math.round(y0 + rise * end);
            for (int side = -1; side <= 1; side += 2) {
                int x = (int) Math.round(cx + px * 2 * side), z = (int) Math.round(cz + pz * 2 * side);
                out.add(new Placed(x, y + 1, z, post));
                out.add(new Placed(x, y + 2, z, post));
                out.add(new Placed(x, y + 3, z, light));
            }
        }
        return out;
    }

    private static BooleanProperty property(Direction direction) {
        return switch (direction) {
            case NORTH -> CrossCollisionBlock.NORTH;
            case SOUTH -> CrossCollisionBlock.SOUTH;
            case WEST -> CrossCollisionBlock.WEST;
            default -> CrossCollisionBlock.EAST;
        };
    }

    // ---- Magic links ----

    /**
     * The two ends, in the rock at the bottom of the island and of the fragment, under their
     * centres (or, where the centre is open, as in the central island's hole, the nearest rock
     * towards the other): coordinates only, nothing is placed there. Null if either has no rock.
     */
    private static MagicLinks.Link magicLink(IslandChunkGenerator generator, RandomState randomState, Land a, Land b,
                                             double ux, double uz, double edgeA, double edgeB) {
        int[] anchorA = bottomCentre(generator, randomState, a, ux, uz, edgeA);
        int[] anchorB = bottomCentre(generator, randomState, b, -ux, -uz, edgeB);
        if (anchorA == null || anchorB == null) {
            return null;
        }
        long seed = (long) anchorA[0] * 341873128712L ^ (long) anchorA[2] * 132897987541L ^ anchorA[1];
        return new MagicLinks.Link(new BlockPos(anchorA[0], anchorA[1], anchorA[2]), new BlockPos(anchorB[0], anchorB[1], anchorB[2]), seed);
    }

    /**
     * One block up inside the rock at the bottom of the land, under its centre: the first rock
     * thick enough going from the centre towards the other end, else the nearest such rock
     * around the centre; null if there is none.
     */
    private static int[] bottomCentre(IslandChunkGenerator generator, RandomState randomState, Land land,
                                      double ux, double uz, double edge) {
        for (double s = 0; s <= Math.max(edge, land.radius()); s += 1) {
            int[] anchor = anchorAt(generator, randomState, land, (int) Math.round(land.x() + ux * s), (int) Math.round(land.z() + uz * s));
            if (anchor != null) {
                return anchor;
            }
        }
        for (int r = 1; r <= land.radius(); r++) {
            for (int k = 0; k < 16; k++) {
                double angle = Math.PI * 2 * k / 16;
                int[] anchor = anchorAt(generator, randomState, land,
                        (int) Math.round(land.x() + Math.cos(angle) * r), (int) Math.round(land.z() + Math.sin(angle) * r));
                if (anchor != null) {
                    return anchor;
                }
            }
        }
        return null;
    }

    private static int[] anchorAt(IslandChunkGenerator generator, RandomState randomState, Land land, int x, int z) {
        IslandLayout.Column column = column(generator, randomState, x, z, land.y());
        return column != null && column.top() - column.bottom() >= 2 ? new int[]{x, column.bottom() + 1, z} : null;
    }
}
