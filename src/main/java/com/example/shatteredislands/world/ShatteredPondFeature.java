package com.example.shatteredislands.world;

import com.example.shatteredislands.ModBlocks;
import com.example.shatteredislands.landmarks.Ruins;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * A pond sunk into the island surface: an irregular round outline, deepest in the middle,
 * lined with sky stone, sky andesite and sky cobblestone wherever the water touches the ground.
 * It is only placed where solid ground surrounds and underlies all of it, so no water can
 * spill over an island edge or out of the bottom.
 *
 * <p>A pond on the island's edge ends there, walled in with stone like the rest; no water pours
 * off the island.
 *
 * <p>When higher ground (a slope rising at least {@link #MIN_RISE} blocks) stands within
 * {@link #LIP_REACH} blocks of the pond, a small pond is made up there too, with a channel to the
 * edge of the rise, and its water falls over the edge into this pond, which reaches out to the foot
 * of the rise to catch it.
 */
public class ShatteredPondFeature extends Feature<ShatteredPondFeature.Config> {
    /** @param radius pond radius in blocks; the diameter is twice this */
    public record Config(IntProvider radius) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                IntProvider.codec(2, 14).fieldOf("radius").forGetter(Config::radius)
        ).apply(instance, Config::new));
    }

    /** Ground this wide must stand around the water. */
    private static final int RIM = 2;
    /** Waterfall: how much higher the ground must be, how far from the pond, and the upper pond radius. */
    private static final int MIN_RISE = 4, MAX_RISE = 40, LIP_REACH = 6, UPPER_RADIUS = 2;
    /** Where the rim has nothing within this many blocks below, it is the island's edge. */
    private static final int EDGE_DROP = 10;
    /** A pond on an edge is left out if more of its rim than this hangs over the edge. */
    private static final double MAX_OPEN_RIM = 0.4;
    /** A pond may sit this many blocks lower than the ground where it starts, on a slope. */
    private static final int MAX_SLOPE = 4;

    public ShatteredPondFeature() {
        super(Config.CODEC);
    }

    private record Cell(int dx, int dz, int depth) {}

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        BlockPos surface = context.origin().below();
        if (!level.getBlockState(surface).is(Blocks.GRASS_BLOCK)) {
            return false;
        }

        int radius = context.config().radius().sample(random);
        // Never where ruins stand, above or below: they were there first (see Ruins).
        int keepOff = (int) Math.ceil(radius * 1.3) + RIM + LIP_REACH + UPPER_RADIUS + 8;
        if (context.chunkGenerator() instanceof IslandChunkGenerator generator
                && Ruins.occupied(generator, level.getLevel().getChunkSource().randomState(),
                surface.getX() - keepOff, surface.getZ() - keepOff, surface.getX() + keepOff, surface.getZ() + keepOff)) {
            return false;
        }
        int maxDepth = Math.max(2, Math.min(5, radius / 2 + 1));
        double phaseA = random.nextDouble() * Math.PI * 2;
        double phaseB = random.nextDouble() * Math.PI * 2;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int reach = (int) Math.ceil(radius * 1.3) + RIM;

        // On a slope the water settles at the lowest point of the rim (the uphill side becomes a
        // bank); too steep and there is no pond.
        int waterY = surface.getY();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double angle = Math.atan2(dz, dx);
                double edge = radius * (1 + 0.2 * Math.sin(2 * angle + phaseA) + 0.1 * Math.sin(3 * angle + phaseB));
                if (Math.sqrt(dx * dx + dz * dz) < edge + RIM) {
                    int top = groundTop(level, surface.getX() + dx, surface.getZ() + dz,
                            surface.getY() - MAX_SLOPE, surface.getY());
                    if (top >= surface.getY() - MAX_SLOPE) {  // past the island's edge there is none
                        waterY = Math.min(waterY, top);
                    }
                }
            }
        }
        if (surface.getY() - waterY > MAX_SLOPE - 1) {
            return false;
        }

        // Work out the outline, then check the ground before touching anything.
        List<Cell> cells = new ArrayList<>();
        List<Cell> overEdge = new ArrayList<>();
        int rimCount = 0;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double angle = Math.atan2(dz, dx);
                double edge = radius * (1 + 0.2 * Math.sin(2 * angle + phaseA) + 0.1 * Math.sin(3 * angle + phaseB));
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (distance < edge) {
                    double t = distance / edge;
                    int depth = 1 + (int) Math.round((maxDepth - 1) * (1 - t * t));
                    // Shallower where the ground is thin (near an edge); none if not even one deep.
                    while (depth > 1 && !solid(level, pos.set(surface.getX() + dx, waterY - depth, surface.getZ() + dz))) {
                        depth--;
                    }
                    if (!solid(level, pos.set(surface.getX() + dx, waterY - depth, surface.getZ() + dz))) {
                        // Past the island's edge the pond simply ends; anything else: no pond.
                        if (solid(level, pos.set(surface.getX() + dx, waterY, surface.getZ() + dz))
                                || groundTop(level, surface.getX() + dx, surface.getZ() + dz, waterY - EDGE_DROP, waterY) >= waterY - EDGE_DROP) {
                            return false;
                        }
                        overEdge.add(new Cell(dx, dz, 0));
                        continue;
                    }
                    cells.add(new Cell(dx, dz, depth));
                } else if (distance < edge + RIM) {
                    rimCount++;
                    if (!solid(level, pos.set(surface.getX() + dx, waterY, surface.getZ() + dz))) {
                        // Nothing below for a good way: the island's edge. Anything else (a dip):
                        // no pond here.
                        if (groundTop(level, surface.getX() + dx, surface.getZ() + dz, waterY - EDGE_DROP, waterY) >= waterY - EDGE_DROP) {
                            return false;
                        }
                        overEdge.add(new Cell(dx, dz, 0));
                    }
                }
            }
        }

        // A pond on the island's edge simply ends there, walled in like the rest.
        if (!overEdge.isEmpty() && (overEdge.size() > (rimCount + cells.size()) * MAX_OPEN_RIM || cells.size() < 6)) {
            return false;  // mostly hanging over the edge
        }

        BlockState water = Blocks.WATER.defaultBlockState();
        for (Cell cell : cells) {
            int x = surface.getX() + cell.dx();
            int z = surface.getZ() + cell.dz();
            for (int y = waterY + 1; y <= waterY + 6 + MAX_SLOPE; y++) {
                if (!level.getBlockState(pos.set(x, y, z)).isAir()) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
            }
            for (int y = waterY - cell.depth() + 1; y <= waterY; y++) {
                level.setBlock(pos.set(x, y, z), water, 2);
            }
        }

        // Line every block the water touches (sides and floor) with sky stone or sky cobblestone.
        // This also closes any gap the bowl opened, such as an air pocket next to deeper water.
        for (Cell cell : cells) {
            int x = surface.getX() + cell.dx();
            int z = surface.getZ() + cell.dz();
            for (int y = waterY - cell.depth() + 1; y <= waterY; y++) {
                for (Direction direction : Direction.values()) {
                    if (direction == Direction.UP) {
                        continue;
                    }
                    pos.set(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ());
                    if (!level.getBlockState(pos).is(Blocks.WATER)) {
                        level.setBlock(pos, edgeBlock(random), 2);
                    }
                }
            }
        }
        tryWaterfall(level, random, context.origin(), surface, waterY, radius, phaseA, phaseB);
        return true;
    }

    private record Column(int x, int z) {}

    /** See the class description. Leaves everything as it was if the spot does not suit. */
    private static void tryWaterfall(WorldGenLevel level, RandomSource random, BlockPos origin, BlockPos surface,
                                     int waterY, int radius, double phaseA, double phaseB) {
        // Features may only change the chunk they start in and the ones around it.
        net.minecraft.world.level.ChunkPos chunk = new net.minecraft.world.level.ChunkPos(origin);
        int minX = chunk.getMinBlockX() - 15, maxX = chunk.getMaxBlockX() + 15;
        int minZ = chunk.getMinBlockZ() - 15, maxZ = chunk.getMaxBlockZ() + 15;

        // Find the nearest rise, looking out in 16 directions.
        int start = random.nextInt(16);
        double bestDistance = Double.MAX_VALUE, bestAngle = 0, bestEdge = 0;
        int bestLip = -1, bestTop = 0;
        for (int k = 0; k < 16; k++) {
            double angle = (start + k) * Math.PI * 2 / 16;
            double edge = radius * (1 + 0.2 * Math.sin(2 * angle + phaseA) + 0.1 * Math.sin(3 * angle + phaseB));
            for (int d = 1; d <= LIP_REACH; d++) {
                int x = surface.getX() + (int) Math.round(Math.cos(angle) * (edge + d));
                int z = surface.getZ() + (int) Math.round(Math.sin(angle) * (edge + d));
                int top = groundTop(level, x, z, waterY - 1, waterY + MAX_RISE);
                if (top < waterY) {
                    break;  // the ground falls away: no cliff this way
                }
                if (top >= waterY + MIN_RISE) {
                    if (d < bestDistance) {
                        bestDistance = d;
                        bestAngle = angle;
                        bestEdge = edge;
                        bestLip = d;
                        bestTop = top;
                    }
                    break;
                }
            }
        }
        if (bestLip < 0) {
            return;
        }
        double cos = Math.cos(bestAngle), sin = Math.sin(bestAngle);
        java.util.function.DoubleFunction<Column> at = distance -> new Column(
                surface.getX() + (int) Math.round(cos * distance), surface.getZ() + (int) Math.round(sin * distance));

        // One unbroken path of columns, each beside the last (water only flows sideways, never
        // diagonally): from inside the pond out to the lip, then on up to the farthest upper pond.
        List<Column> path = path(at, bestEdge - 1, bestEdge + bestLip + UPPER_RADIUS + 6);
        Column lip = at.apply(bestEdge + bestLip);
        int lipIndex = path.indexOf(lip);
        if (lipIndex < 1) {
            return;
        }
        // The pond reaches out to the foot of the rise; the water falls from the lip into it.
        java.util.LinkedHashSet<Column> gap = new java.util.LinkedHashSet<>(path.subList(0, lipIndex));
        // Up on the rise: a small pond, with a channel from it to the lip. Try a few spots further
        // up and keep the one that holds the highest water.
        int upY = Integer.MIN_VALUE;
        java.util.LinkedHashSet<Column> channel = null;
        List<Column> upper = null, upperRim = null;
        for (int extra = 0; extra <= 4; extra++) {
            int centreDistance = bestLip + UPPER_RADIUS + 2 + extra;
            Column centre = at.apply(bestEdge + centreDistance);
            int centreIndex = path.indexOf(centre);
            if (centreIndex <= lipIndex) {
                continue;
            }
            java.util.LinkedHashSet<Column> tryChannel = new java.util.LinkedHashSet<>(path.subList(lipIndex, centreIndex + 1));
            List<Column> tryUpper = new ArrayList<>(), tryRim = new ArrayList<>();
            for (int dx = -UPPER_RADIUS - 1; dx <= UPPER_RADIUS + 1; dx++) {
                for (int dz = -UPPER_RADIUS - 1; dz <= UPPER_RADIUS + 1; dz++) {
                    double distance = Math.sqrt(dx * dx + dz * dz);
                    Column column = new Column(centre.x() + dx, centre.z() + dz);
                    if (distance <= UPPER_RADIUS + 0.3) {
                        tryUpper.add(column);
                    } else if (distance <= UPPER_RADIUS + 1.3) {
                        tryRim.add(column);
                    }
                }
            }
            // As high as the lip at most, and no higher than the ground holding it.
            int level0 = bestTop;
            for (Column column : tryRim) {
                if (!tryChannel.contains(column)) {
                    level0 = Math.min(level0, groundTop(level, column.x(), column.z(), waterY, waterY + MAX_RISE));
                }
            }
            for (Column column : tryUpper) {
                level0 = Math.min(level0, groundTop(level, column.x(), column.z(), waterY, waterY + MAX_RISE));
            }
            if (level0 > upY) {
                upY = level0;
                channel = tryChannel;
                upper = tryUpper;
                upperRim = tryRim;
            }
        }
        if (upY < waterY + MIN_RISE - 1) {
            return;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // Everything must be inside the area this feature may change, on solid ground.
        List<Column> all = new ArrayList<>(gap);
        all.addAll(channel);
        all.addAll(upper);
        all.addAll(upperRim);
        for (Column column : all) {
            if (column.x() - 1 < minX || column.x() + 1 > maxX || column.z() - 1 < minZ || column.z() + 1 > maxZ) {
                return;
            }
        }
        for (Column column : gap) {
            if (!solid(level, pos.set(column.x(), waterY - 1, column.z()))) {
                return;
            }
        }
        for (Column column : upper) {
            if (!solid(level, pos.set(column.x(), upY - 2, column.z()))) {
                return;
            }
        }
        for (Column column : channel) {
            if (!upper.contains(column) && !solid(level, pos.set(column.x(), upY - 1, column.z()))) {
                return;
            }
        }
        // The column just off the lip must be open, so the water can fall.
        Column below = path.get(lipIndex - 1);
        if (!gap.contains(below)) {
            return;
        }

        BlockState water = Blocks.WATER.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        List<BlockPos> placed = new ArrayList<>();
        for (Column column : gap) {
            for (int y = waterY + 1; y <= upY + 3; y++) {
                level.setBlock(pos.set(column.x(), y, column.z()), air, 2);
            }
            level.setBlock(pos.set(column.x(), waterY, column.z()), water, 2);
            placed.add(pos.immutable());
        }
        for (Column column : channel) {
            if (upper.contains(column)) {
                continue;
            }
            for (int y = upY + 1; y <= upY + MAX_RISE && !level.getBlockState(pos.set(column.x(), y, column.z())).isAir(); y++) {
                level.setBlock(pos, air, 2);
            }
            level.setBlock(pos.set(column.x(), upY, column.z()), water, 2);
            placed.add(pos.immutable());
        }
        for (Column column : upper) {
            for (int y = upY + 1; y <= upY + 6; y++) {
                if (!level.getBlockState(pos.set(column.x(), y, column.z())).isAir()) {
                    level.setBlock(pos, air, 2);
                }
            }
            for (int y = upY - 1; y <= upY; y++) {
                level.setBlock(pos.set(column.x(), y, column.z()), water, 2);
                placed.add(pos.immutable());
            }
        }
        // Line the new water, leaving the fall open.
        for (BlockPos waterPos : placed) {
            for (Direction direction : Direction.values()) {
                if (direction == Direction.UP) {
                    continue;
                }
                BlockPos next = waterPos.relative(direction);
                if (gap.contains(new Column(next.getX(), next.getZ())) && next.getY() > waterY) {
                    continue;
                }
                if (!level.getBlockState(next).is(Blocks.WATER)) {
                    level.setBlock(next, edgeBlock(random), 2);
                }
            }
        }
        // Start the water at the lip flowing once the chunk runs.
        BlockPos lipPos = new BlockPos(lip.x(), upY, lip.z());
        level.scheduleTick(lipPos, net.minecraft.world.level.material.Fluids.WATER, 1);
    }

    /** Columns along a ray from {@code from} to {@code to} blocks out, each sharing a side with the last. */
    private static List<Column> path(java.util.function.DoubleFunction<Column> at, double from, double to) {
        List<Column> out = new ArrayList<>();
        for (double distance = from; distance <= to + 1e-6; distance += 0.25) {
            Column column = at.apply(distance);
            if (!out.isEmpty()) {
                Column last = out.get(out.size() - 1);
                if (last.equals(column)) {
                    continue;
                }
                if (last.x() != column.x() && last.z() != column.z()) {
                    out.add(new Column(column.x(), last.z()));
                }
            }
            out.add(column);
        }
        return out;
    }

    /** The highest island ground (not clouds or plants) at x, z between from and to, or from - 1. */
    private static int groundTop(WorldGenLevel level, int x, int z, int from, int to) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = to; y >= from; y--) {
            BlockState state = level.getBlockState(pos.set(x, y, z));
            if (!state.isAir() && !state.is(ModBlocks.CLOUD.get()) && state.isSolidRender(level, pos)) {
                return y;
            }
        }
        return from - 1;
    }

    private static BlockState edgeBlock(RandomSource random) {
        // Sky stone 55%, sky andesite 30%, sky cobblestone 15%.
        int roll = random.nextInt(20);
        // Whole, not cracked: ponds lie inland, away from the edges where the islands broke.
        if (roll < 11) {
            return Blocks.STONE.defaultBlockState();
        }
        return (roll < 17 ? Blocks.ANDESITE : Blocks.COBBLESTONE).defaultBlockState();
    }

    private static boolean solid(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).isSolidRender(level, pos);
    }
}
