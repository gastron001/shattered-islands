package com.example.shatteredislands.rift;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: show a rift message under the crosshair.
 *
 * @param stage how far the event has gone, 1 to 3; picks how cracked the font is
 * @param ticks how long the message stays, fades included
 */
public record RiftMessagePayload(Component message, int stage, int ticks) implements CustomPacketPayload {
    public static final Type<RiftMessagePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift_message"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RiftMessagePayload> STREAM_CODEC = StreamCodec.composite(
            ComponentSerialization.TRUSTED_STREAM_CODEC, RiftMessagePayload::message,
            ByteBufCodecs.VAR_INT, RiftMessagePayload::stage,
            ByteBufCodecs.VAR_INT, RiftMessagePayload::ticks,
            RiftMessagePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
