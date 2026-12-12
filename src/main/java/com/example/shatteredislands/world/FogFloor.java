package com.example.shatteredislands.world;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.rift.RiftTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Set;

/**
 * The bottom of the fog under the Shattered Islands catches players: whoever falls down to
 * {@link #BOTTOM} is put back on the central island near its hole, without fall damage, instead of
 * falling on into the void, together with whatever they ride; their screen goes black a moment and a message says what happened
 * (client/FogReturnOverlay). The fog itself is drawn by client/VoidFog; Aeronautics ships float on
 * the end sea in the middle of it (data/shatteredislands/end_sea).
 */
public final class FogFloor {
    /** Top and bottom of the fog layer (y). */
    public static final float TOP = 48, BOTTOM = 0;
    /**
     * A stream of water or lava falling off an island stops after this many blocks of fall, and
     * always at {@link #VANISH_Y} (a little above the fog) at the latest; the last
     * {@link #MIST_BLOCKS} blocks give off mist, so it seems to fade away.
     */
    public static final int MAX_FALL = 24, VANISH_Y = (int) TOP + 4, MIST_BLOCKS = 4;

    /** True if the fluid at pos is the end of a falling stream and should spread no further. */
    public static boolean streamEnds(net.minecraft.world.level.Level level, BlockPos pos,
                                     net.minecraft.world.level.material.FluidState state) {
        if (pos.getY() <= VANISH_Y) {
            return true;
        }
        if (state.isSource() || !state.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING)) {
            return false;
        }
        BlockPos.MutableBlockPos above = pos.mutable();
        for (int fallen = 1; fallen <= MAX_FALL; fallen++) {
            net.minecraft.world.level.material.FluidState up = level.getFluidState(above.move(0, 1, 0));
            if (up.isEmpty() || up.isSource() || !up.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING)) {
                return false;  // the fall started less than MAX_FALL blocks up
            }
        }
        return true;
    }

    private FogFloor() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(FogFloor::onPlayerTick);
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || player.getY() > BOTTOM || !player.level().dimension().equals(ShatteredIslands.DIMENSION)
                || com.example.shatteredislands.world.depths.Descent.has(player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        Entity vehicle = player.getRootVehicle();
        List<ServerPlayer> riders = vehicle.getPassengersAndSelf()
                .filter(e -> e instanceof ServerPlayer).map(e -> (ServerPlayer) e).toList();
        // Before the teleport, so the screen is already black when they land.
        riders.forEach(rider -> PacketDistributor.sendToPlayer(rider, FogReturnPayload.INSTANCE));
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (vehicle != player) {
            returnWithMount(player, vehicle, riders, level);
        } else if (!ArrivalSpot.placeOnCentralIsland(player, level)) {
            // No islands generator, or no free spot: on top of whatever is at the centre.
            player.teleportTo(level, 0.5, centreTop(level), 0.5, player.getYRot(), player.getXRot());
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.6, 0.8, 0.6, 0.05);
        // Only for the player who fell.
        player.playNotifySound(ModSounds.RIFT_STATIC.get(), SoundSource.PLAYERS, RiftTravel.TRAVEL_VOLUME, 0.6f);
    }

    /**
     * Brings back what the player rides (a horse, a boat...) with them and everyone on it, to the
     * same kind of spot, still riding.
     */
    private static void returnWithMount(ServerPlayer player, Entity vehicle, List<ServerPlayer> riders, ServerLevel level) {
        BlockPos spot = ArrivalSpot.centralSpot(level, player.getRandom());
        double x = 0.5, y, z = 0.5;
        float yaw = player.getYRot();
        if (spot != null) {
            x = spot.getX() + 0.5;
            y = spot.getY();
            z = spot.getZ() + 0.5;
            yaw = (float) (Mth.atan2(x, -z) * Mth.RAD_TO_DEG);  // facing the centre
        } else {
            y = centreTop(level);
        }
        // Moves the passengers along, still seated.
        vehicle.teleportTo(level, x, y, z, Set.of(), yaw, 0);
        vehicle.setDeltaMovement(Vec3.ZERO);
        vehicle.resetFallDistance();
        vehicle.hurtMarked = true;
        for (ServerPlayer rider : riders) {
            rider.resetFallDistance();
            // The rider's own game steers the mount and would not take the move from the server
            // otherwise: this is how the server corrects a mount's position.
            rider.connection.send(new ClientboundMoveVehiclePacket(vehicle));
        }
    }

    /** On top of whatever is at the centre, and never in the fog. */
    private static int centreTop(ServerLevel level) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.ZERO);
        return Math.max(top.getY(), (int) TOP + 1);
    }
}
