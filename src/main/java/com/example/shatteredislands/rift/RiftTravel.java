package com.example.shatteredislands.rift;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.Heightmap;
import com.example.shatteredislands.world.ArrivalSpot;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

/**
 * Rifts lead to each other. A player who flies into the centre of an opened rift in the overworld
 * comes out by the central island's rift; one who touches the central island's rift comes out by
 * the overworld rift they came through (or, if they never came through one, the most recently
 * opened one). Either way they land on the closest platform to that rift: the safe spot to stand
 * nearest to its centre within a {@link #PLATFORM_RADIUS}-block cylinder around it, at any height.
 * With none, they land on the central island near its hole ({@link ArrivalSpot}), or on the
 * ground a few blocks from below the overworld rift. Sable ships go through too, see
 * compat/SableRiftShips.
 */
public final class RiftTravel {
    /** Centre of the central island's rift (drawn by client/rift/CentralRift.java). */
    public static final double CENTRAL_X = 0, CENTRAL_Y = 70, CENTRAL_Z = 0;
    /** How close to a rift's centre a player has to get, in blocks. Overworld rifts are 2.5 times as big. */
    private static final double CENTRAL_REACH = 4, OVERWORLD_REACH = 10;
    /** No second trip for this long after one, in ticks, so nobody bounces back and forth. */
    private static final int COOLDOWN = 200;
    /** Landing spots are searched within this many blocks (sideways) of the rift, at any height. */
    private static final int PLATFORM_RADIUS = 25;
    /** Without a platform, landing in the overworld: this many blocks (sideways) from straight below the rift. */
    private static final int LAND_MIN = 6, LAND_MAX = 14;
    /** How loud the sounds of a trip are; only the traveller hears them. */
    public static final float TRAVEL_VOLUME = 0.35f;
    /** Tells ArrivalSpot to leave a player where the rift put them. */
    public static final String PLACED_TAG = "shatteredislands_rift_placed";

    /** The overworld rift a player last came through, {x, y, z}. */
    public static final String ORIGIN_TAG = "shatteredislands_rift_origin";
    private static final String COOLDOWN_TAG = "shatteredislands_rift_cooldown";

    private RiftTravel() {}

    private static boolean SABLE;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RiftTravel::onPlayerTick);
        SABLE = ModList.get().isLoaded("sable");
        if (SABLE) {
            SableShips.register();
        }
    }

    /** Keeps the Sable code from loading when Sable is not installed. */
    private static final class SableShips {
        public static void register() {
            com.example.shatteredislands.compat.SableRiftShips.register();
        }

        static boolean isOnShip(ServerPlayer player) {
            return com.example.shatteredislands.compat.SableRiftShips.isOnShip(player);
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) {
            return;
        }
        MinecraftServer server = player.server;
        CompoundTag data = player.getPersistentData();
        // Kept against the world's clock, which carries on across restarts (the server's own tick
        // count starts again at 0, which left players unable to travel for as long as they had played).
        long now = server.overworld().getGameTime();
        long until = data.getLong(COOLDOWN_TAG);
        if (until > now + COOLDOWN) {
            data.remove(COOLDOWN_TAG);  // saved against the old clock
        } else if (now < until) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (level.dimension() == Level.OVERWORLD) {
            for (int[] rift : RiftEvents.openRifts(server)) {
                if (player.distanceToSqr(rift[0] + 0.5, rift[1] + 0.5, rift[2] + 0.5) <= OVERWORLD_REACH * OVERWORLD_REACH) {
                    if (SABLE && SableShips.isOnShip(player)) {
                        return;  // the ship takes them along
                    }
                    toShatteredIslands(player, rift);
                    return;
                }
            }
        } else if (level.dimension().equals(ShatteredIslands.DIMENSION)) {
            if (player.distanceToSqr(CENTRAL_X, CENTRAL_Y, CENTRAL_Z) <= CENTRAL_REACH * CENTRAL_REACH) {
                if (SABLE && SableShips.isOnShip(player)) {
                    return;  // the ship takes them along
                }
                toOverworld(player);
            }
        }
    }

    private static void toShatteredIslands(ServerPlayer player, int[] rift) {
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        if (sky == null) {
            return;
        }
        player.getPersistentData().putIntArray(ORIGIN_TAG, rift);
        leave(player);
        BlockPos platform = findPlatform(sky, CENTRAL_X, CENTRAL_Y, CENTRAL_Z, CENTRAL_REACH);
        if (platform == null && player.isPassenger()) {
            // ArrivalSpot cannot move a rider without dismounting them, so the spot is picked here.
            platform = ArrivalSpot.centralSpot(sky, player.getRandom());
        }
        if (platform != null) {
            travel(player, sky, platform.getX() + 0.5, platform.getY(), platform.getZ() + 0.5,
                    yawTowards(platform, CENTRAL_X, CENTRAL_Z), 0, true);
        } else {
            // Over the hole; ArrivalSpot then puts the player on the ground near it.
            travel(player, sky, CENTRAL_X + 0.5, 125, CENTRAL_Z + 0.5, player.getYRot(), 0, false);
        }
    }

    private static void toOverworld(ServerPlayer player) {
        MinecraftServer server = player.server;
        List<int[]> open = RiftEvents.openRifts(server);
        CompoundTag data = player.getPersistentData();
        int[] target = null;
        if (data.contains(ORIGIN_TAG)) {
            int[] origin = data.getIntArray(ORIGIN_TAG);
            target = open.stream().filter(r -> r[0] == origin[0] && r[2] == origin[2]).findFirst().orElse(null);
        }
        if (target == null && !open.isEmpty()) {
            target = open.get(open.size() - 1);
        }
        if (target == null) {
            // No rift has opened in the overworld yet.
            player.displayClientMessage(Component.translatable("shatteredislands.rift.leads_nowhere"), true);
            data.putLong(COOLDOWN_TAG, server.overworld().getGameTime() + 60);
            return;
        }
        ServerLevel overworld = server.overworld();
        BlockPos platform = findPlatform(overworld, target[0] + 0.5, target[1] + 0.5, target[2] + 0.5, OVERWORLD_REACH);
        if (platform != null) {
            leave(player);
            travel(player, overworld, platform.getX() + 0.5, platform.getY(), platform.getZ() + 0.5,
                    yawTowards(platform, target[0] + 0.5, target[2] + 0.5), 0, false);
            return;
        }
        RandomSource random = player.getRandom();
        double angle = random.nextDouble() * Math.PI * 2;
        double distance = LAND_MIN + random.nextDouble() * (LAND_MAX - LAND_MIN);
        int x = Mth.floor(target[0] + 0.5 + Math.cos(angle) * distance);
        int z = Mth.floor(target[2] + 0.5 + Math.sin(angle) * distance);
        // Loads (or generates) the chunk to find the ground.
        int y = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        double dx = target[0] + 0.5 - (x + 0.5);
        double dz = target[2] + 0.5 - (z + 0.5);
        double dy = target[1] - y;
        float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
        leave(player);
        travel(player, overworld, x + 0.5, y, z + 0.5, yaw, Math.max(-60, pitch), false);
    }

    /**
     * Moves the player to another world, together with whatever they ride (a horse, a boat, a
     * minecart...) and everyone else riding it, then lands them all with {@link #arrive}.
     *
     * @param placed true if the spot is final, so ArrivalSpot leaves the players there
     */
    private static void travel(ServerPlayer player, ServerLevel to, double x, double y, double z,
                               float yaw, float pitch, boolean placed) {
        Entity vehicle = player.getRootVehicle();
        if (vehicle != player) {
            List<ServerPlayer> riders = vehicle.getPassengersAndSelf()
                    .filter(e -> e instanceof ServerPlayer).map(e -> (ServerPlayer) e).toList();
            if (placed) {
                riders.forEach(rider -> rider.getPersistentData().putBoolean(PLACED_TAG, true));
            }
            // Takes its passengers along and seats them again on the other side.
            Entity moved = vehicle.changeDimension(new DimensionTransition(to, new Vec3(x, y, z), Vec3.ZERO,
                    yaw, pitch, DimensionTransition.DO_NOTHING));
            if (moved != null) {
                moved.setDeltaMovement(Vec3.ZERO);
                moved.resetFallDistance();
                riders.forEach(RiftTravel::arrive);
                return;
            }
            // Something refused the trip (another mod): the player goes alone.
            riders.forEach(rider -> rider.getPersistentData().remove(PLACED_TAG));
        }
        if (placed) {
            player.getPersistentData().putBoolean(PLACED_TAG, true);
        }
        player.teleportTo(to, x, y, z, yaw, pitch);
        arrive(player);
    }

    /**
     * The closest safe place to stand to a rift's centre, within {@link #PLATFORM_RADIUS} blocks
     * sideways and at any height, but not so close that the rift would take the player again.
     *
     * @return the block the player's feet go in, or null if there is none
     */
    static BlockPos findPlatform(ServerLevel level, double cx, double cy, double cz, double reach) {
        double keepAway = reach + 3;
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        // Not in the Depths, under the fog of the islands (world/depths/Descent).
        int lowest = level.dimension().equals(ShatteredIslands.DIMENSION) ? 0 : level.getMinBuildHeight();
        int baseX = Mth.floor(cx), baseZ = Mth.floor(cz);
        BlockPos.MutableBlockPos feet = new BlockPos.MutableBlockPos();
        for (int dx = -PLATFORM_RADIUS; dx <= PLATFORM_RADIUS; dx++) {
            for (int dz = -PLATFORM_RADIUS; dz <= PLATFORM_RADIUS; dz++) {
                if (dx * dx + dz * dz > PLATFORM_RADIUS * PLATFORM_RADIUS) {
                    continue;
                }
                int x = baseX + dx, z = baseZ + dz;
                // Loads (or generates) the chunk.
                LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
                int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
                for (int y = top; y > lowest; y--) {
                    feet.set(x, y, z);
                    double ddx = x + 0.5 - cx, ddy = y - cy, ddz = z + 0.5 - cz;
                    double distance = ddx * ddx + ddy * ddy + ddz * ddz;
                    if (distance >= bestDistance || distance < keepAway * keepAway) {
                        continue;
                    }
                    if (canStand(level, feet)) {
                        best = feet.immutable();
                        bestDistance = distance;
                    }
                }
            }
        }
        return best;
    }

    /** Solid ground below, room for a player, nothing harmful. */
    private static boolean canStand(ServerLevel level, BlockPos feet) {
        BlockPos below = feet.below();
        BlockState ground = level.getBlockState(below);
        if (ground.getCollisionShape(level, below).isEmpty() || !ground.getFluidState().isEmpty()
                || ground.is(Blocks.MAGMA_BLOCK) || ground.is(Blocks.CACTUS) || ground.is(BlockTags.CAMPFIRES)
                || ground.is(Blocks.POWDER_SNOW) || ground.is(Blocks.SWEET_BERRY_BUSH)) {
            return false;
        }
        return isRoom(level, feet) && isRoom(level, feet.above());
    }

    private static boolean isRoom(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty()
                && !state.is(BlockTags.FIRE) && !state.is(Blocks.POWDER_SNOW) && !state.is(Blocks.SWEET_BERRY_BUSH)
                && !state.is(Blocks.WITHER_ROSE) && !state.is(Blocks.CACTUS);
    }

    /** Yaw that faces the point x, z from a spot. */
    private static float yawTowards(BlockPos from, double x, double z) {
        return (float) (Mth.atan2(-(x - from.getX() - 0.5), z - from.getZ() - 0.5) * Mth.RAD_TO_DEG);
    }

    /** A burst where the player leaves. */
    private static void leave(ServerPlayer player) {
        player.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(),
                60, 0.6, 1, 0.6, 0.3);
    }

    /**
     * Same where the player comes out, a safe landing, and the cooldown. The shatter and static
     * sounds are played only for the traveller, once they are there (played before, they would be
     * cut off by the change of world).
     */
    private static void arrive(ServerPlayer player) {
        player.resetFallDistance();
        player.setDeltaMovement(0, 0, 0);
        player.getPersistentData().putLong(COOLDOWN_TAG, player.server.overworld().getGameTime() + COOLDOWN);
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(),
                60, 0.6, 1, 0.6, 0.3);
        player.playNotifySound(ModSounds.RIFT_SHATTER.get(), SoundSource.PLAYERS, TRAVEL_VOLUME, 1.2f);
        player.playNotifySound(ModSounds.RIFT_STATIC.get(), SoundSource.PLAYERS, TRAVEL_VOLUME, 0.8f);
    }
}
