package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.ShatteredIslands;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import org.joml.Vector3f;

import java.util.List;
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
     *
     * <p>After the second phase it lies flung away, and one of its manipulators waits to be picked up ({@link #LEFT});
     * that begins the third ({@link #GRAB}, a cutscene, then {@link #HUNT}: see ColossusGrab, ColossusHunt), {@code left}
     * being the seed of where the manipulator lies; near its end a strike may come to nothing ({@link #FAILS}, for
     * {@code left} ticks); at its end the colossus goes down ({@link #FALLS}). Then comes the storm ({@link Storm}); then
     * all is done.
     */
    public record Fight(int state, int left) implements CustomPacketPayload {
        public static final int ON = 1, OVER = 2, TIME = 4, RISE = 8, SECOND = 16, MODULE = 32, DONE = 64, LEFT = 128, GRAB = 256, HUNT = 512,
                FALLS = 1024, FAILS = 2048;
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

    /** To the client: the colossus strikes in the third phase, from now on. */
    public record Hunt(HuntStrike strike) implements CustomPacketPayload {
        public static final Type<Hunt> TYPE = DescentPayloads.type("colossus_hunt");
        public static final StreamCodec<ByteBuf, Hunt> STREAM_CODEC = HuntStrike.STREAM_CODEC.map(Hunt::new, Hunt::strike);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the client: where the colossus goes in the third phase, from now on. */
    public record Moves(HuntPlace place) implements CustomPacketPayload {
        public static final Type<Moves> TYPE = DescentPayloads.type("colossus_moves");
        public static final StreamCodec<ByteBuf, Moves> STREAM_CODEC = HuntPlace.STREAM_CODEC.map(Moves::new, Moves::place);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * To the client: how the player's manipulator is (see Manipulator), and what it has just caught: pieces of
     * strikes, two numbers each (the strike's id, the piece's index).
     */
    public record Grip(boolean on, boolean spent, int charge, int waiting, List<Integer> caught) implements CustomPacketPayload {
        public static final Type<Grip> TYPE = DescentPayloads.type("manipulator_grip");
        public static final StreamCodec<ByteBuf, Grip> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Grip::on, ByteBufCodecs.BOOL, Grip::spent, ByteBufCodecs.VAR_INT, Grip::charge, ByteBufCodecs.VAR_INT, Grip::waiting,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Grip::caught, Grip::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * To the client: what the manipulator held flies off, from there (from the arena's middle) that way, falling
     * (Manipulator#flown), until it is told what came of it.
     */
    public record Volley(int id, Vector3f from, Vector3f look) implements CustomPacketPayload {
        public static final Type<Volley> TYPE = DescentPayloads.type("manipulator_volley");
        public static final StreamCodec<ByteBuf, Volley> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Volley::id, ByteBufCodecs.VECTOR3F, Volley::from, ByteBufCodecs.VECTOR3F, Volley::look, Volley::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * To the client: how the fourth phase stands (see ColossusStorm): the storm is on, {@code time} being its clock and
     * {@code nodes} a bit for each power node that is broken; or all are, and the core comes down; or the player has
     * taken that; or the time has run out, and it bursts; or, the core taken, all of it comes down with the player.
     * {@code x}, {@code z}: where it stands (StormShape).
     */
    public record Storm(int what, int time, int nodes, int x, int z) implements CustomPacketPayload {
        public static final int ON = 1, CORE = 2, TAKEN = 3, BURSTS = 4, FALLS = 5;
        public static final Type<Storm> TYPE = DescentPayloads.type("colossus_storm");
        public static final StreamCodec<ByteBuf, Storm> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Storm::what, ByteBufCodecs.VAR_INT, Storm::time, ByteBufCodecs.VAR_INT, Storm::nodes,
                ByteBufCodecs.VAR_INT, Storm::x, ByteBufCodecs.VAR_INT, Storm::z, Storm::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the client: the player has stepped on a piece of rubble in the storm that gives way (StormShape.Pad#falls), from now on. */
    public record Crumbles(int pad) implements CustomPacketPayload {
        public static final Type<Crumbles> TYPE = DescentPayloads.type("colossus_crumbles");
        public static final StreamCodec<ByteBuf, Crumbles> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Crumbles::new, Crumbles::pad);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * To the client: what is left of the colossus the player has beaten lies there in the arena they are in (StormShape).
     * After {@link Arena}, which takes it away. {@code core}: whether it has been given one again; {@code built}: how
     * far it has rebuilt itself since, 0 to 1.
     */
    public record Remains(int x, int z, boolean core, float built) implements CustomPacketPayload {
        public static final Type<Remains> TYPE = DescentPayloads.type("colossus_remains");
        public static final StreamCodec<ByteBuf, Remains> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Remains::x, ByteBufCodecs.VAR_INT, Remains::z, ByteBufCodecs.BOOL, Remains::core, ByteBufCodecs.FLOAT, Remains::built, Remains::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the client: what came of a volley, and how many hits the colossus has taken in all. */
    public record Arrived(int id, int what, int hits) implements CustomPacketPayload {
        /** It hit; the colossus caught it; it came down somewhere in the city. */
        public static final int HIT = 0, FENDED = 1, MISSED = 2;
        public static final Type<Arrived> TYPE = DescentPayloads.type("manipulator_arrived");
        public static final StreamCodec<ByteBuf, Arrived> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Arrived::id, ByteBufCodecs.VAR_INT, Arrived::what, ByteBufCodecs.VAR_INT, Arrived::hits, Arrived::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** To the server: an answer to {@link Ask}, or how far the cutscene has come. */
    public record Tell(int what) implements CustomPacketPayload {
        /** Yes, jump; yes, leave; the fall has gone dark (move me); the cutscene is over; the dying one is through the rift (move me). */
        public static final int JUMP = 0, LEAVE = 1, DARK = 2, DONE = 3, GONE = 4;
        /** The manipulator is held on; it is let go, sending what it holds where the player looks. */
        public static final int HOLD = 5, RELEASE = 6;
        public static final Type<Tell> TYPE = DescentPayloads.type("descent_tell");
        public static final StreamCodec<ByteBuf, Tell> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Tell::new, Tell::what);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
