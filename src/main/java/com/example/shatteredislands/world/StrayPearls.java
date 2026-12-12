package com.example.shatteredislands.world;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.rift.RiftMessagePayload;
import com.example.shatteredislands.rift.RiftTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * An ender pearl that flies more than {@link #REACH} blocks out from the end of the islands (no land within
 * that distance, at any height) is caught in the air, and one that still falls to the bottom of the fog
 * (see FogFloor) is caught there: either way it is not lost to the void. A strange force casts its thrower
 * back onto the closest land to where it was caught, on top of it, and says so in a rift message (like the
 * one for elytra, see NoElytra). Islands lie at least twice min_gap apart, more than a pearl flies, so no
 * fair throw from one to another is stopped; one thrown from a ship far from land is caught at once. The
 * thrower is moved straight there, not the pearl, since the spot may lie in a chunk nobody has loaded;
 * the landing hurts as a pearl's always does. A pearl whose thrower is gone or in another world just
 * vanishes.
 */
public final class StrayPearls {
    private static final int MESSAGE_TICKS = 110;
    /** A pearl is caught once no land lies within this many blocks of it, measured flat. */
    private static final int REACH = 10;
    /** Searched block by block first: land within this many blocks of where the pearl fell. */
    private static final int NEAR_SEARCH = 48;
    /** Then the islands of the cells this far round the pearl's own, each walked towards along a line. */
    private static final int CELL_REACH = 2;
    /** How many blocks in from the land's edge the thrower is put, where the land is that wide. */
    private static final int INSET = 2;
    /** What a pearl's landing costs, as in vanilla. */
    private static final float PEARL_DAMAGE = 5;

    private StrayPearls() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(StrayPearls::onEntityTick);
    }

    private static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ThrownEnderpearl pearl) || pearl.isRemoved()
                || !(pearl.level() instanceof ServerLevel level) || !level.dimension().equals(ShatteredIslands.DIMENSION)
                || !(level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return;
        }
        if (com.example.shatteredislands.world.depths.Descent.inDepths(level, pearl.getY())) {
            return;  // thrown in the Depths, which have ground of their own
        }
        if (pearl.getY() > FogFloor.BOTTOM && nearLand(generator, level.getChunkSource().randomState(),
                Mth.floor(pearl.getX()), Mth.floor(pearl.getZ()))) {
            return;
        }
        pearl.discard();
        if (!(pearl.getOwner() instanceof ServerPlayer player) || !player.isAlive() || player.connection == null
                || player.level() != level || player.isSleeping()) {
            return;
        }
        BlockPos spot = closestLand(level, Mth.floor(pearl.getX()), Mth.floor(pearl.getZ()));
        if (spot == null) {
            return;  // no islands generator, or no land anywhere near: the pearl is simply gone
        }
        player.stopRiding();
        player.teleportTo(level, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        player.hurt(level.damageSources().fall(), PEARL_DAMAGE);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.6, 0.8, 0.6, 0.05);
        // Only for the thrower, once there.
        player.playNotifySound(SoundEvents.PLAYER_TELEPORT, SoundSource.PLAYERS, RiftTravel.TRAVEL_VOLUME, 1);
        player.playNotifySound(ModSounds.RIFT_STATIC.get(), SoundSource.PLAYERS, RiftTravel.TRAVEL_VOLUME, 0.6f);
        PacketDistributor.sendToPlayer(player, new RiftMessagePayload(
                Component.translatable("shatteredislands.pearl.returned"), 1, MESSAGE_TICKS));
    }

    /** True if some land, at any height, lies within {@link #REACH} blocks of x/z; nearest rings looked at first. */
    private static boolean nearLand(IslandChunkGenerator generator, RandomState random, int x, int z) {
        for (int r = 0; r <= REACH; r++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if ((Math.abs(dx) == r || Math.abs(dz) == r) && dx * dx + dz * dz <= REACH * REACH
                            && !generator.columns(x + dx, z + dz, random).isEmpty()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** @return where to stand on top of the land closest to x/z, or null if none was found */
    private static BlockPos closestLand(ServerLevel level, int x, int z) {
        if (!(level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return null;
        }
        RandomState random = level.getChunkSource().randomState();
        int[] best = null;
        double bestDistance = Double.MAX_VALUE;
        // Close by, every column: this finds land straight above, or round the central island's hole.
        for (int dz = -NEAR_SEARCH; dz <= NEAR_SEARCH; dz++) {
            for (int dx = -NEAR_SEARCH; dx <= NEAR_SEARCH; dx++) {
                double distance = dx * dx + dz * dz;
                if (distance < bestDistance && distance <= NEAR_SEARCH * NEAR_SEARCH
                        && !generator.columns(x + dx, z + dz, random).isEmpty()) {
                    best = new int[]{x + dx, z + dz};
                    bestDistance = distance;
                }
            }
        }
        if (best == null) {
            // Farther: walk from the pearl towards each island round about, to where its land begins.
            int spacing = generator.spacing();
            int cellX = IslandLayout.cell(x, spacing), cellZ = IslandLayout.cell(z, spacing);
            for (int cz = cellZ - CELL_REACH; cz <= cellZ + CELL_REACH; cz++) {
                for (int cx = cellX - CELL_REACH; cx <= cellX + CELL_REACH; cx++) {
                    IslandLayout.IslandInfo island = generator.islandInfo(cx, cz, random);
                    if (island == null) {
                        continue;
                    }
                    int[] edge = walk(generator, random, x, z, island.x(), island.z());
                    if (edge != null) {
                        double distance = (double) (edge[0] - x) * (edge[0] - x) + (double) (edge[1] - z) * (edge[1] - z);
                        if (distance < bestDistance) {
                            best = edge;
                            bestDistance = distance;
                        }
                    }
                }
            }
            if (best == null) {
                return null;
            }
        }
        // A little way in from the edge, so the thrower does not land on the very lip.
        double length = Math.sqrt(bestDistance);
        if (length > 0) {
            double tx = best[0] + (best[0] - x) / length * INSET, tz = best[1] + (best[1] - z) / length * INSET;
            if (!generator.columns(Mth.floor(tx), Mth.floor(tz), random).isEmpty()) {
                best = new int[]{Mth.floor(tx), Mth.floor(tz)};
            }
        }
        // On top of whatever is there now: trees, ponds' banks, what players have built.
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, best[0], best[1]);
        return new BlockPos(best[0], Math.max(surface, (int) FogFloor.TOP + 1), best[1]);
    }

    /** @return the first column with land on the way from x/z to tx/tz, or null if there is none */
    private static int[] walk(IslandChunkGenerator generator, RandomState random, int x, int z, double tx, double tz) {
        double length = Math.sqrt((tx - x) * (tx - x) + (tz - z) * (tz - z));
        int steps = (int) Math.ceil(length);
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            int px = Mth.floor(x + (tx - x) * t), pz = Mth.floor(z + (tz - z) * t);
            List<IslandLayout.Column> columns = generator.columns(px, pz, random);
            if (!columns.isEmpty()) {
                return new int[]{px, pz};
            }
        }
        return null;
    }
}
