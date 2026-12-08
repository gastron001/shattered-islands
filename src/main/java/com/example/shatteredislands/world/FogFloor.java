package com.example.shatteredislands.world;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The bottom of the fog under the Shattered Islands catches players: whoever falls down to
 * {@link #BOTTOM} is put back on the central island near its hole, without fall damage, instead of
 * falling on into the void; their screen goes black a moment and a message says what happened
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
                || player.getY() > BOTTOM || !player.level().dimension().equals(ShatteredIslands.DIMENSION)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        // Before the teleport, so the screen is already black when the player lands.
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, FogReturnPayload.INSTANCE);
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (!ArrivalSpot.placeOnCentralIsland(player, level)) {
            // No islands generator, or no free spot: on top of whatever is at the centre.
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.ZERO);
            int y = Math.max(top.getY(), (int) FogFloor.TOP + 1);
            player.teleportTo(level, 0.5, y, 0.5, player.getYRot(), player.getXRot());
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.6, 0.8, 0.6, 0.05);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                ModSounds.RIFT_STATIC.get(), SoundSource.PLAYERS, 0.8f, 0.6f);
    }
}
