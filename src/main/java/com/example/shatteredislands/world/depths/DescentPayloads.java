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
     * none. With {@code landing}, they have just been moved over it: play the landing. {@code island} is how
     * high over an arena the small island floats, and {@code quarters} how it is turned (see DepthsBlocks).
     */
    public record Arena(Optional<BlockPos> middle, boolean landing, int island, int quarters) implements CustomPacketPayload {
        public static final Type<Arena> TYPE = DescentPayloads.type("descent_arena");
        public static final StreamCodec<ByteBuf, Arena> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Arena::middle, ByteBufCodecs.BOOL, Arena::landing,
                ByteBufCodecs.VAR_INT, Arena::island, ByteBufCodecs.VAR_INT, Arena::quarters, Arena::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * To the client: the fight with the colossus begins, or its first phase has been survived, or the colossus comes out
     * of its cave, or the second phase begins, or the colossus lies in the ruins at the end of it (see ColossusFight,
     * ColossusRise); or only how many ticks are left of the first ({@code left}), or how many times its cooling module
     * has been hit ({@code left} too).
     */
    public record Fight(int state, int left) implements CustomPacketPayload {
        public static final int ON = 1, OVER = 2, TIME = 4, RISE = 8, SECOND = 16, MODULE = 32, DONE = 64;
        public static final Type<Fight> TYPE = DescentPayloads.type("colossus_fight");
        public static final StreamCodec<ByteBuf, Fight> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Fight::state, ByteBufCodecs.VAR_INT, Fight::left, Fight::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the client: the colossus strikes out, from now on. */
    public record Strike(ColossusStrike strike) implements CustomPacketPayload {
        public static final Type<Strike> TYPE = DescentPayloads.type("colossus_strike");
        public static final StreamCodec<ByteBuf, Strike> STREAM_CODEC = ColossusStrike.STREAM_CODEC.map(Strike::new, Strike::strike);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the client: the strike of this id has caught the player, {@code time} ticks after it began. */
    public record Caught(int id, int time) implements CustomPacketPayload {
        public static final Type<Caught> TYPE = DescentPayloads.type("colossus_caught");
        public static final StreamCodec<ByteBuf, Caught> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Caught::id, ByteBufCodecs.VAR_INT, Caught::time, Caught::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * To the client: the player has been dealt a deadly blow down there (see client/depths/DeathScene): they
     * go down, on their back or on one knee; then they are back up on the island, about to die; or it is off.
     */
    public record Dying(int part, boolean onBack) implements CustomPacketPayload {
        public static final int DOWN = 0, UP = 1, OVER = 2;
        public static final Type<Dying> TYPE = DescentPayloads.type("descent_dying");
        public static final StreamCodec<ByteBuf, Dying> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Dying::part, ByteBufCodecs.BOOL, Dying::onBack, Dying::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the client: whether this player has beaten the colossus (their compass then leads back to the rift, see client/world/RiftCompass). */
    public record Beaten(boolean beaten) implements CustomPacketPayload {
        public static final Type<Beaten> TYPE = DescentPayloads.type("colossus_beaten");
        public static final StreamCodec<ByteBuf, Beaten> STREAM_CODEC = ByteBufCodecs.BOOL.map(Beaten::new, Beaten::beaten);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the server: an answer to {@link Ask}, or how far the cutscene has come. */
    public record Tell(int what) implements CustomPacketPayload {
        /** Yes, jump; yes, leave; the fall has gone dark (move me); the cutscene is over; the dying one is through the rift (move me). */
        public static final int JUMP = 0, LEAVE = 1, DARK = 2, DONE = 3, GONE = 4;
        public static final Type<Tell> TYPE = DescentPayloads.type("descent_tell");
        public static final StreamCodec<ByteBuf, Tell> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Tell::new, Tell::what);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
