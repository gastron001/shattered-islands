package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the fog floor just caught this player (see FogFloor); black out the screen and say so. */
public record FogReturnPayload() implements CustomPacketPayload {
    public static final FogReturnPayload INSTANCE = new FogReturnPayload();
    public static final Type<FogReturnPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "fog_return"));
    public static final StreamCodec<ByteBuf, FogReturnPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
