package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.world.depths.ColossusStrike.Row;
import com.example.shatteredislands.world.depths.ColossusStrike.Zone;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * One attack of the colossus in the third phase, from far out in the fog. As with a ColossusStrike, everything about it
 * follows from this and the ticks since it began, so that the server (ColossusHunt) and the client
 * (client/depths/HuntView) agree. Places are relative to the plaza's middle.
 *
 * <p>The hammer and the limb strike more than once: each blow is one of these, the next {@code part} of it, aimed anew.
 *
 * @param x,z         what it is aimed at; for the cut, x is the way it is cut off (as a Zone measures angles) and z how
 *                    far from the arena's middle
 * @param fromX,fromZ where the colossus stands; for later parts, where the hammer lies or the limb comes out of the ground
 */
public record HuntStrike(int id, Kind kind, int part, float x, float z, float fromX, float fromZ, int seed) {
    public enum Kind {
        /** A bunch of stones, small enough to be caught. */
        STONES,
        /** A few big pieces of buildings, one after another: they burst into small ones. */
        CHUNKS,
        /** A great hammer's head of debris, brought down three times, breaking more each time; at last it flies apart. */
        HAMMER,
        /** Debris in the shape of a drill, straight across the arena. */
        DRILL,
        /** One of its limbs, sent underground: it breaks out near the player and stomps after them, twice. */
        LIMB,
        /** A part of the arena is cut off for a while, by a wall of debris; whoever stays past it is torn at. */
        CUT
    }

    private static final Kind[] KINDS = Kind.values();

    public static final StreamCodec<ByteBuf, HuntStrike> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public HuntStrike decode(ByteBuf in) {
            return new HuntStrike(ByteBufCodecs.VAR_INT.decode(in), KINDS[Math.floorMod(in.readByte(), KINDS.length)], in.readByte(),
                    in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readInt());
        }

        @Override
        public void encode(ByteBuf out, HuntStrike strike) {
            ByteBufCodecs.VAR_INT.encode(out, strike.id);
            out.writeByte(strike.kind.ordinal()).writeByte(strike.part).writeFloat(strike.x).writeFloat(strike.z)
                    .writeFloat(strike.fromX).writeFloat(strike.fromZ).writeInt(strike.seed);
        }
    };

    /** How many parts the hammer and the limb have. */
    public static final int PARTS = 3;
    /** After its last blow has landed it goes on straining for this long: still at it, it cannot fend anything off. */
    public static final int STRAINS = 60;
    /** How long small debris lies about, to be caught, before it falls to dust; and how long before that it fades. */
    public static final int LIES = 80, FADES = 16;

    // The throws: when the first leaves, the ticks between them, how long each flies.
    private static final int STONES = 10, STONE_LEAVES = 30, STONE_EVERY = 3, STONE_FLIGHT = 36;
    private static final int CHUNKS = 3, CHUNK_LEAVES = 30, CHUNK_EVERY = 13, CHUNK_FLIGHT = 38;
    /** How far from where it comes down a stone, and a big piece, still hits. */
    public static final double STONE_RADIUS = 1.8, CHUNK_RADIUS = 4.2;
    /** How many small pieces a big one bursts into, and the hammer. */
    private static final int BURSTS = 4, SHATTERS = 16;
    // The hammer: how wide it hits; when it lands, coming from the colossus, and again.
    public static final double HAMMER_RADIUS = 6.5;
    private static final int HAMMER_FIRST = 66, HAMMER_AGAIN = 36, HAMMER_RESTS = 9;
    private static final double HAMMER_HIGH = 17;
    // The drill: half its width, how fast it goes (blocks a tick); when it is put together, there over the arena, and when it goes.
    public static final double DRILL_HALF = 3, DRILL_SPEED = 2.6;
    public static final int DRILL_FORMED = 66, DRILL_GOES = 88;
    /** How far inside the arena's edge it is put together; how far it must have to go to who it is aimed at; how far it draws back first. */
    private static final double DRILL_INSIDE = 14, DRILL_RUN = 34, DRILL_BACK = 4;
    // The limb: when it breaks out, is up, lands a stomp, is ready for the next.
    public static final double BREAK_RADIUS = 4.5, STOMP_RADIUS = 5.5;
    public static final int BREAKS = 46, LIMB_UP = 62;
    private static final int LIMB_LANDS = 28, LIMB_RESTS = 14, LIMB_SINKS = 52;
    /** How far down it goes, for nothing of it to be left over the ground. */
    private static final double LIMB_DEEP = 48;
    /** How far from where it broke out it stomps. */
    static final double LIMB_LEAST = 7, LIMB_MOST = 18;
    // The cut: the warning, and how long it stands.
    private static final int CUT_WARNS = 55, CUT_STANDS = 260;

    // ---- When ----

    /** The tick its blow lands (the first stone, the drill setting off, the limb breaking out, the wall standing). */
    public int lands() {
        return switch (kind) {
            case STONES -> STONE_LEAVES + STONE_FLIGHT;
            case CHUNKS -> CHUNK_LEAVES + CHUNK_FLIGHT;
            case HAMMER -> part == 0 ? HAMMER_FIRST : HAMMER_AGAIN;
            case DRILL -> DRILL_GOES;
            case LIMB -> part == 0 ? BREAKS : LIMB_LANDS;
            case CUT -> CUT_WARNS;
        };
    }

    /** The tick of the last blow of this part. */
    public int struck() {
        return switch (kind) {
            case STONES -> lands() + (STONES - 1) * STONE_EVERY;
            case CHUNKS -> lands() + (CHUNKS - 1) * CHUNK_EVERY;
            case DRILL -> lands() + (int) Math.ceil((line().length() + DRILL_BACK) / DRILL_SPEED);
            default -> lands();
        };
    }

    /** Until when the colossus is busy with it (then it can fend off what is flung at it again). */
    public int busy() {
        return struck() + STRAINS;
    }

    /** The tick its next part begins, or -1 if it is the last. */
    public int next() {
        return part >= PARTS - 1 ? -1 : switch (kind) {
            case HAMMER -> lands() + HAMMER_RESTS;
            case LIMB -> part == 0 ? LIMB_UP : lands() + LIMB_RESTS;
            default -> -1;
        };
    }

    /** From the beginning of the first part of one like this to its very last blow. */
    int whole() {
        return switch (kind) {
            case HAMMER -> HAMMER_FIRST + 2 * (HAMMER_RESTS + HAMMER_AGAIN);
            case LIMB -> LIMB_UP + LIMB_RESTS + 2 * LIMB_LANDS;
            default -> struck();
        };
    }

    /** The tick nothing is left of it. */
    public int ends() {
        return switch (kind) {
            case STONES, CHUNKS -> pieces().stream().mapToInt(Piece::gone).max().orElse(struck());
            case HAMMER -> next() >= 0 ? next() + 10 : lands() + 32 + LIES;
            case LIMB -> next() >= 0 ? next() + 10 : lands() + LIMB_RESTS + LIMB_SINKS;
            case DRILL -> struck() + 30;
            case CUT -> CUT_WARNS + CUT_STANDS;
        };
    }

    // ---- What flies ----

    /**
     * A stone, or a piece of a building, or of one of those: from {@code start}, where it hangs (having risen from
     * {@code ground}), to {@code end}, in an arc {@code high} over the straight line. The {@code small} ones can be
     * caught, once they fly and while they lie there.
     */
    public record Piece(int index, Vec3 ground, Vec3 start, Vec3 end, int rises, int leaves, int lands, double high, boolean small, boolean shard) {
        public Vec3 at(double t) {
            if (t < leaves) {
                double up = 1 - Math.pow(1 - Mth.clamp((t - rises) / 20, 0, 1), 3);
                return ground.lerp(start, up).add(0.2 * up * Math.sin(t * 2.1 + index), 0.5 * up * Math.sin(t * 0.5 + index), 0);
            }
            double s = Mth.clamp((t - leaves) / (lands - leaves), 0, 1);
            return start.lerp(end, s).add(0, high * 4 * s * (1 - s), 0);
        }

        /** The tick there is nothing left of it. */
        public int gone() {
            return small ? lands + LIES : lands;
        }

        public boolean catchable(double t) {
            return small && t > leaves && t < gone();
        }
    }

    /** Within the arena, on the ground. */
    private static Vec3 within(Vec3 at) {
        Vec3 middle = ColossusStrike.arenaMiddle(true), off = at.subtract(middle).multiply(1, 0, 1);
        double out = off.length(), most = ColossusStrike.OUT_BOUND - 1;
        return out > most ? middle.add(off.scale(most / out)) : new Vec3(at.x, 0, at.z);
    }

    /** Everything that flies, small and big; their index is their place in the list. */
    public List<Piece> pieces() {
        List<Piece> pieces = new ArrayList<>();
        Random random = new Random(seed);
        if (kind == Kind.STONES || kind == Kind.CHUNKS) {
            boolean stones = kind == Kind.STONES;
            int count = stones ? STONES : CHUNKS;
            Vec3 from = new Vec3(fromX, 0, fromZ), ahead = new Vec3(x - fromX, 0, z - fromZ).normalize(), aside = new Vec3(ahead.z, 0, -ahead.x);
            for (int i = 0; i < count; i++) {
                double across = 2.0 * i / (count - 1) - 1, angle = random.nextDouble() * 2 * Math.PI;
                double out = i == 0 ? 0 : stones ? 1.5 + random.nextDouble() * 6 : 4 + random.nextDouble() * 5;
                Vec3 start = from.add(ahead.scale(11)).add(aside.scale(across * 17)).add(0, HuntPlace.LIFT + 26 - 9 * across * across, 0);
                Vec3 ground = from.add(ahead.scale(9)).add(aside.scale(across * 21 + random.nextDouble() * 4)).add(0, HuntPlace.LIFT - 6, 0);
                Vec3 end = within(new Vec3(x + Math.sin(angle) * out, 0, z + Math.cos(angle) * out));
                int leaves = stones ? STONE_LEAVES + i * STONE_EVERY : CHUNK_LEAVES + i * CHUNK_EVERY;
                pieces.add(new Piece(i, ground, start, end, i, leaves, leaves + (stones ? STONE_FLIGHT : CHUNK_FLIGHT), 14, stones, false));
            }
            if (!stones) {
                for (int i = 0; i < CHUNKS; i++) {
                    Piece chunk = pieces.get(i);
                    shards(pieces, random, chunk.end, BURSTS, chunk.lands, 3, 5);
                }
            }
        } else if (kind == Kind.HAMMER && part == PARTS - 1) {
            shards(pieces, random, new Vec3(x, 0, z), SHATTERS, lands(), 5, 13);
        }
        return pieces;
    }

    /** Small pieces flying out from where something has burst, all round, {@code near} to {@code near + wide} blocks. */
    private static void shards(List<Piece> pieces, Random random, Vec3 from, int count, int at, double near, double wide) {
        double turn = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            double angle = turn + (i + random.nextDouble() * 0.6) / count * 2 * Math.PI, out = near + random.nextDouble() * wide;
            Vec3 start = from.add(0, 1.5, 0), end = within(from.add(Math.sin(angle) * out, 0, Math.cos(angle) * out));
            pieces.add(new Piece(pieces.size(), start, start, end, at, at, at + 12 + (int) (out * 0.8), 1.5 + out * 0.2, true, true));
        }
    }

    // ---- The hammer ----

    /** Where the middle of its face is (the lowest of it). */
    public Vec3 hammer(double t) {
        int lands = lands(), falls = lands - 6;
        Vec3 over = new Vec3(x, HAMMER_HIGH, z);
        if (t < falls) {
            // Put together over the colossus; or lifted from where it lies.
            Vec3 from = part == 0 ? new Vec3(fromX, HuntPlace.LIFT + 30, fromZ) : new Vec3(fromX, 0, fromZ);
            double begins = part == 0 ? 22 : 0, s = ColossusStrike.smooth((t - begins) / (falls - 6 - begins));
            return from.lerp(over, s).add(0, (part == 0 ? 10 : 5) * Math.sin(s * Math.PI), 0);
        }
        double s = Math.min(1, (t - falls) / (lands - falls));
        return over.multiply(1, 1 - s * s, 1);
    }

    // ---- The drill ----

    /**
     * The line it goes along: from where it is put together, a little inside the arena's edge, through what it is aimed
     * at, to the other edge. It comes from the colossus' side, or, if there it would be right on top of whom it is aimed
     * at, from the nearest side to that from where they can see it coming.
     */
    public Row line() {
        Vec3 middle = ColossusStrike.arenaMiddle(true);
        double base = Math.atan2(x - fromX, z - fromZ), px = x - middle.x, pz = z - middle.z, r = ColossusStrike.OUT_BOUND + 2;
        for (int i = 0; ; i++) {
            double angle = base + (i + 1) / 2 * Math.PI / 4 * ((i + (seed & 1)) % 2 == 0 ? 1 : -1), dx = Math.sin(angle), dz = Math.cos(angle);
            double b = px * dx + pz * dz, root = Math.sqrt(Math.max(1, b * b - px * px - pz * pz + r * r)), run = b + root - DRILL_INSIDE;
            if (run >= DRILL_RUN || i >= 7) {
                return new Row(x - dx * run, z - dz * run, dx, dz, run + root - b);
            }
        }
    }

    /** How far along it its tip is; before it goes, drawn back a little. */
    public double drilled(double t) {
        return -DRILL_BACK * ColossusStrike.smooth((t - DRILL_FORMED) / (DRILL_GOES - DRILL_FORMED - 4)) + Math.max(0, t - DRILL_GOES) * DRILL_SPEED;
    }

    /** Where its tip is: hanging over the arena while it is put together, for all to see; then down, and off. */
    public Vec3 drill(double t) {
        return line().at(drilled(t)).add(0, 2.3 + 5 * (1 - ColossusStrike.smooth((t - DRILL_FORMED + 4) / 20)), 0);
    }

    // ---- The limb ----

    /** Where it has broken out of the ground. */
    public Vec3 hole() {
        return part == 0 ? new Vec3(x, 0, z) : new Vec3(fromX, 0, fromZ);
    }

    /** Where the foot is, having been at {@code from} when this part began; null while it is all under the ground. */
    public Vec3 limb(double t, Vec3 from) {
        Vec3 hole = hole(), in = ColossusStrike.arenaMiddle(true).subtract(hole);
        Vec3 beside = hole.add((in.lengthSqr() < 1 ? new Vec3(0, 0, 1) : in.normalize()).scale(6));
        if (part == 0) {
            return t < BREAKS ? null : beside.add(0, Mth.lerp(1 - Math.pow(1 - Mth.clamp((t - BREAKS) / (LIMB_UP - BREAKS - 2), 0, 1), 3), -7, 13), 0);
        }
        Vec3 on = new Vec3(x, 0, z), over = on.add(0, 15, 0);
        int falls = LIMB_LANDS - 6;
        if (t < falls) {
            return from.lerp(over, ColossusStrike.smooth(t / (falls - 4)));
        }
        if (t < LIMB_LANDS + LIMB_RESTS || part < PARTS - 1) {
            double s = Math.min(1, (t - falls) / (LIMB_LANDS - falls));
            return over.multiply(1, 1 - s * s, 1);
        }
        // Going back it unfolds from how it stands here, sinking: see unfolds.
        return on.add(0, -dives(t), 0);
    }

    /** Going back: how far it has straightened, its claw swung out and up until all of it points at the sky, 0 to 1. */
    public double unfolds(double t) {
        return kind != Kind.LIMB || part < PARTS - 1 ? 0 : Mth.clamp((t - LIMB_LANDS - LIMB_RESTS) / (LIMB_SINKS * 0.6), 0, 1);
    }

    /** And how deep all of it has gone down meanwhile. */
    public double dives(double t) {
        double s = kind != Kind.LIMB || part < PARTS - 1 ? 0 : Mth.clamp((t - LIMB_LANDS - LIMB_RESTS - LIMB_SINKS * 0.08) / (LIMB_SINKS * 0.82), 0, 1);
        return LIMB_DEEP * s * s;
    }

    /** The way it comes, under the ground: from the arena's edge to where it breaks out; how far it has got, 0 to 1. */
    public Vec3 burrowed(double s) {
        Vec3 middle = ColossusStrike.arenaMiddle(true), way = new Vec3(fromX - middle.x, 0, fromZ - middle.z).normalize();
        return middle.add(way.scale(ColossusStrike.OUT_BOUND)).lerp(new Vec3(x, 0, z), s);
    }

    // ---- The cut ----

    /** How far past the wall someone is; 0 or less on this side of it. */
    public double past(double px, double pz) {
        Vec3 middle = ColossusStrike.arenaMiddle(true);
        return (px - middle.x) * Math.sin(x) + (pz - middle.z) * Math.cos(x) - z;
    }

    public boolean standing(double t) {
        return kind == Kind.CUT && t >= CUT_WARNS && t < CUT_WARNS + CUT_STANDS;
    }

    // ---- The ground ----

    /** The circle it will hit, if it is one. */
    public Zone zone() {
        return switch (kind) {
            case HAMMER -> Zone.circle(x, z, HAMMER_RADIUS);
            case LIMB -> Zone.circle(x, z, part == 0 ? BREAK_RADIUS : STOMP_RADIUS);
            default -> null;
        };
    }
}
