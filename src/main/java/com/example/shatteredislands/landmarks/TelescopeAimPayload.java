package com.example.shatteredislands.landmarks;

import com.example.shatteredislands.ShatteredIslands;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Sent every tick while a player holds use after starting on a telescope (client/TelescopeAim):
 * where they look now. The telescope turns after it, a few degrees a tick.
 */
public record TelescopeAimPayload(BlockPos pos, float yaw, float pitch) implements CustomPacketPayload {
    public static final Type<TelescopeAimPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "telescope_aim"));
    public static final StreamCodec<ByteBuf, TelescopeAimPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TelescopeAimPayload::pos, ByteBufCodecs.FLOAT, TelescopeAimPayload::yaw,
            ByteBufCodecs.FLOAT, TelescopeAimPayload::pitch, TelescopeAimPayload::new);
    /** How far from it a player may turn it. */
    public static final double REACH = 8;
    /** How fast it turns after the look, in degrees a tick. */
    private static final float TURN = 9;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TelescopeAimPayload payload, ServerPlayer player) {
        if (player.distanceToSqr(payload.pos().getCenter()) > REACH * REACH || !player.level().isLoaded(payload.pos())
                || !(player.level().getBlockEntity(payload.pos()) instanceof TelescopeBlockEntity telescope)) {
            return;
        }
        telescope.aim(payload.yaw(), payload.pitch(), TURN);
    }
}
