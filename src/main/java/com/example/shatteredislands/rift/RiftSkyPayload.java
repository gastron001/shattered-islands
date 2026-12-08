package com.example.shatteredislands.rift;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server to client: every rift in the overworld that has opened, so the client can draw the rift
 * sky near them. Sent on login and to everyone whenever a rift opens.
 *
 * @param positions x, y, z of each rift, one after another
 */
public record RiftSkyPayload(List<Integer> positions) implements CustomPacketPayload {
    public static final Type<RiftSkyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift_sky"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiftSkyPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), RiftSkyPayload::positions,
            RiftSkyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
