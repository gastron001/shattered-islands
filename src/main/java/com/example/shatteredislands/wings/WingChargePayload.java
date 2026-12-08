package com.example.shatteredislands.wings;

import com.example.shatteredislands.ShatteredIslands;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the worn wings' charge and how much they hold (0, 0 when none are worn). */
public record WingChargePayload(int charge, int max) implements CustomPacketPayload {
    public static final Type<WingChargePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "wing_charge"));
    public static final StreamCodec<ByteBuf, WingChargePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WingChargePayload::charge, ByteBufCodecs.VAR_INT, WingChargePayload::max,
            WingChargePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
