package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the static spot (see StaticSpot), if it has appeared, and where. */
public record StaticSpotPayload(boolean present, int x, int z, float radius, long seed) implements CustomPacketPayload {
    public static final Type<StaticSpotPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "static_spot"));
    public static final StreamCodec<ByteBuf, StaticSpotPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, StaticSpotPayload::present,
            ByteBufCodecs.VAR_INT, StaticSpotPayload::x,
            ByteBufCodecs.VAR_INT, StaticSpotPayload::z,
            ByteBufCodecs.FLOAT, StaticSpotPayload::radius,
            ByteBufCodecs.VAR_LONG, StaticSpotPayload::seed,
            StaticSpotPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Server to client: how far open the static spot is, 0 to 1, the same for everyone (see StaticSpot#FADE_FROM). */
    public record Open(float open) implements CustomPacketPayload {
        public static final Type<Open> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "static_spot_open"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC =
                ByteBufCodecs.FLOAT.map(Open::new, Open::open);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
