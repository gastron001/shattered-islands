package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.ShatteredIslands;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/** What server and client tell each other about a descent (see Descent). */
public final class DescentPayloads {
    private DescentPayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, name));
    }

    /** To the client: ask whether to jump off the bridge ({@code leaving} false), or to go back up (true). */
    public record Ask(boolean leaving) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = DescentPayloads.type("descent_ask");
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = ByteBufCodecs.BOOL.map(Ask::new, Ask::leaving);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the client: play the jump, from the top of the bridge's last block, toward {@code yaw}. */
    public record Jump(BlockPos edge, float yaw) implements CustomPacketPayload {
        public static final Type<Jump> TYPE = DescentPayloads.type("descent_jump");
        public static final StreamCodec<ByteBuf, Jump> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Jump::edge, ByteBufCodecs.FLOAT, Jump::yaw, Jump::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * To the client: where the player's own arena is, the block their feet land in; none if they are in
     * none. With {@code landing}, they have just been moved over it: play the landing.
     */
    public record Arena(Optional<BlockPos> middle, boolean landing) implements CustomPacketPayload {
        public static final Type<Arena> TYPE = DescentPayloads.type("descent_arena");
        public static final StreamCodec<ByteBuf, Arena> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Arena::middle, ByteBufCodecs.BOOL, Arena::landing, Arena::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the server: an answer to {@link Ask}, or how far the cutscene has come. */
    public record Tell(int what) implements CustomPacketPayload {
        /** Yes, jump; yes, leave; the fall has gone dark (move me); the cutscene is over. */
        public static final int JUMP = 0, LEAVE = 1, DARK = 2, DONE = 3;
        public static final Type<Tell> TYPE = DescentPayloads.type("descent_tell");
        public static final StreamCodec<ByteBuf, Tell> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Tell::new, Tell::what);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
