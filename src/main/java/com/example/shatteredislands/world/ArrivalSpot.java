package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.rift.RiftTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;

/**
 * A player who arrives in the Shattered Islands somewhere over the central island (by a command such
 * as {@code /execute in shatteredislands:shattered_islands run tp @s 0 120 0}) is moved to a random spot on
 * the island's ground near its centre, a few blocks out from the hole, facing the centre.
 * Arrivals through a Nether portal, and anywhere else in the dimension, are left alone.
 */
public final class ArrivalSpot {
    /** Closest to the centre: this many blocks out from the hole's edge. */
    private static final int MIN_FROM_HOLE = 4;
    /** Farthest from the centre: this many blocks out from the hole's edge. */
    private static final int MAX_FROM_HOLE = 20;
    private static final int ATTEMPTS = 40;

    private ArrivalSpot() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ArrivalSpot::onChangedDimension);
    }

    private static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!event.getTo().equals(ShatteredIslands.DIMENSION) || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (!(level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return;
        }
        if (player.getPersistentData().getBoolean(RiftTravel.PLACED_TAG)) {
            player.getPersistentData().remove(RiftTravel.PLACED_TAG);
            return;  // a rift already put the player on a platform
        }
        if (level.getBlockState(player.blockPosition()).is(Blocks.NETHER_PORTAL)) {
            return;  // came through a portal: stay at it
        }
        double radius = generator.centerRadius();
        if (player.getX() * player.getX() + player.getZ() * player.getZ() > radius * radius) {
            return;  // not aimed at the central island
        }
        placeOnCentralIsland(player, level);
    }

    /**
     * Puts the player on a random spot of the central island near its hole, facing the centre.
     *
     * @return false if the dimension does not use the islands generator or no spot was found
     */
    static boolean placeOnCentralIsland(ServerPlayer player, ServerLevel level) {
        if (!(level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return false;
        }
        BlockPos spot = findSpot(level, generator, player.getRandom());
        if (spot == null) {
            return false;
        }
        double x = spot.getX() + 0.5;
        double z = spot.getZ() + 0.5;
        float yaw = (float) (Mth.atan2(x, -z) * Mth.RAD_TO_DEG);
        player.teleportTo(level, x, spot.getY(), z, yaw, 0);
        player.resetFallDistance();
        return true;
    }

    /**
     * A random spot on the central island near its hole, as {@link #placeOnCentralIsland} picks.
     *
     * @return the block the feet go in, or null if the dimension does not use the islands generator or no spot was found
     */
    public static BlockPos centralSpot(ServerLevel level, RandomSource random) {
        return level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator
                ? findSpot(level, generator, random) : null;
    }

    /** @return the block above the ground at a random spot on the central island, or null if none was found */
    private static BlockPos findSpot(ServerLevel level, IslandChunkGenerator generator, RandomSource random) {
        double min = generator.centerHoleRadius() + MIN_FROM_HOLE;
        double max = Math.min(generator.centerHoleRadius() + MAX_FROM_HOLE, generator.centerRadius() * 0.85);
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = min + random.nextDouble() * (max - min);
            int x = Mth.floor(Math.cos(angle) * distance);
            int z = Mth.floor(Math.sin(angle) * distance);

            // Only the island's main body: one run of rock, no fragment floating above it.
            List<IslandLayout.Column> columns = generator.columns(x, z, level.getChunkSource().randomState());
            if (columns.size() != 1) {
                continue;
            }
            int ground = columns.get(0).top();

            // Loads (and if needed generates) the chunk, so trees and ponds are there to check.
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (surface != ground + 1) {
                continue;  // a tree trunk, or something else built on top
            }
            BlockPos feet = new BlockPos(x, surface, z);
            BlockState below = level.getBlockState(feet.below());
            if (!below.getFluidState().isEmpty() || !below.isFaceSturdy(level, feet.below(), Direction.UP)) {
                continue;  // a pond
            }
            if (!isFree(level, feet) || !isFree(level, feet.above())) {
                continue;
            }
            return feet;
        }
        return null;
    }

    private static boolean isFree(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }
}
