package com.example.shatteredislands.rift;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: a rift event is under way at x, y, z, so the client can draw its cracks
 * forming. Sent to everyone when it starts, and on login for events already going.
 *
 * @param age        ticks since it started
 * @param breakTicks ticks from the start until it breaks open
 */
public record RiftEventPayload(int x, int y, int z, int age, int breakTicks) implements CustomPacketPayload {
    public static final Type<RiftEventPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift_event"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiftEventPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RiftEventPayload::x,
            ByteBufCodecs.VAR_INT, RiftEventPayload::y,
            ByteBufCodecs.VAR_INT, RiftEventPayload::z,
            ByteBufCodecs.VAR_INT, RiftEventPayload::age,
            ByteBufCodecs.VAR_INT, RiftEventPayload::breakTicks,
            RiftEventPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
