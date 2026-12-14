package com.example.shatteredislands.world.depths;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * One attack of the Relic Colossus: what it is, with which limb, at what, and from where it stands. Everything
 * about it follows from this and the ticks since it began, so that the server, which deals the blows
 * (ColossusFight), and the client, which shows them (client/depths/ColossusFightView), agree.
 *
 * <p>Places are relative to the arena's middle, where the player landed (see DepthsShape); a foot's
 * place is that of the ground it would stand on.
 *
 * <p>In the first phase the colossus is in its cave ({@link Stance#LAIR}) and reaches out of it with its front
 * limbs. In the second it stands in the flattened ruins it leapt into ({@link #OUT_Z}, an arena of its own, as far
 * as {@link #OUT_BOUND} round), wherever its {@link Stance} says and facing whichever way, on four
 * legs, any of which it strikes with, never more than two at a time; and it strikes with its whole body as well:
 * it slams its ball down ({@link Kind#SLAM}), turns ({@link Kind#TURN}), and spins as a disc of limbs
 * ({@link Kind#SPIN}).
 *
 * @param limb  the leg that does it: 0 the left front one (toward +x when it faces +z), 1 the right front one,
 *              2 the left back one, 3 the right back one; for what it does without, 0
 * @param x,y,z what it is aimed at; y is over 0 only for a catch in the air. For a turn x is how far it turns
 *              (radians, as its yaw); for a spin x is the way it sets off (as a Zone measures angles) and y 1 if
 *              it overheats past saving
 */
public record ColossusStrike(int id, Kind kind, int limb, float x, float y, float z, int seed, Stance stance) {
    public enum Kind {
        /** The foot comes down on a circle. */
        STOMP,
        /** The foot is dragged across the whole plaza, along an arc. */
        SWEEP,
        /** The claw darts in from the side along a line; whoever is on it is picked up, then thrown. */
        CATCH,
        /** It tears rocks out of the ground without touching them, as a magnet would, and flings them: they come down on circles. */
        DEBRIS,
        /** The quick one, for those who come too near: the whole leg on the ground, across what is before the cave. */
        SWAT,
        /**
         * The whole leg laid on the ground and dragged sideways: out of the cave, over everything from it out to the
         * foot, as far as a little past the plaza's middle; on the plaza, a third of the way round the colossus,
         * where that leg is.
         */
        REAP,
        /** The foot comes down near it, and rows of earth break out of the ground away from it, across the plaza. */
        QUAKE,
        /** The quake with its whole body: up on its legs, and the ball slammed down between them; what is under it is crushed, and rows of earth break out toward the target. */
        SLAM,
        /** It turns round on its legs, two at a time, to face the player. */
        TURN,
        /**
         * Its limbs bare in a square round it, the wreckage they wore spun round it as a disc, it goes over the arena,
         * bouncing off its edge, and grows hot.
         */
        SPIN,
        /** It crouches and leaps onto who is out of its limbs' reach, and comes down on a circle round them. */
        JUMP;

        /** Whether a limb does it. */
        public boolean limbed() {
            return this != DEBRIS && !body();
        }

        /** Whether the whole of it does it: then all four legs are its own. */
        public boolean body() {
            return this == SLAM || this == TURN || this == SPIN || this == JUMP;
        }

        /** Whether it goes on by itself once the limb has done its part. */
        public boolean lasting() {
            return this == DEBRIS || this == QUAKE;
        }

        /** Whether rows of earth break out of the ground. */
        public boolean quakes() {
            return this == QUAKE || this == SLAM;
        }

        /** Whether a limb swings over the ground. */
        public boolean sweeps() {
            return this == SWEEP || this == SWAT || this == REAP;
        }

        /** Whether it does so lying on the ground, the whole of it. */
        public boolean lies() {
            return this == SWAT || this == REAP;
        }

        /**
         * Whether the two may go on at the same time: nothing is stomped on or grabbed while something sweeps,
         * nor the other way round; and nothing else sweeps with the whole leg, as there would be no way past both.
         */
        public boolean goesWith(Kind other) {
            if (body() || other.body()) {
                return false;
            }
            return !limbed() || !other.limbed() || sweeps() == other.sweeps() && this != REAP && other != REAP;
        }
    }

    /**
     * Where the colossus stands and which way it faces ({@code yaw}, in radians, as an entity's: 0 toward +z, a
     * quarter toward -x); {@code out} once it is out of its cave.
     */
    public record Stance(float x, float z, float yaw, boolean out) {
        public static final Stance LAIR = new Stance(0, DepthsShape.LAIR_Z, 0, false);

        public static Stance standing(double x, double z, double yaw) {
            return new Stance((float) x, (float) z, (float) Mth.wrapDegrees(Math.toDegrees(yaw)) * Mth.DEG_TO_RAD, true);
        }

        public Vec3 at() {
            return new Vec3(x, 0, z);
        }

        /** From its own frame (+z ahead, +x to its left) to the arena. */
        public Vec3 world(double lx, double ly, double lz) {
            double c = Math.cos(yaw), s = Math.sin(yaw);
            return new Vec3(x + lx * c - lz * s, ly, z + lx * s + lz * c);
        }

        /** From the arena to its own frame. */
        public Vec3 local(Vec3 world) {
            double c = Math.cos(yaw), s = Math.sin(yaw), dx = world.x - x, dz = world.z - z;
            return new Vec3(dx * c + dz * s, world.y, -dx * s + dz * c);
        }

        /** Where a leg stands, as it was built. */
        public Vec3 foot(int limb) {
            Vec3 built = built(limb);
            return world(built.x, 0, built.z);
        }

        /** The way a leg goes out, as a Zone measures angles. */
        public double legAngle(int limb) {
            Vec3 foot = foot(limb);
            return Math.atan2(foot.x - x, foot.z - z);
        }

        /** The way it faces, as a Zone measures angles. */
        public double facing() {
            return Mth.wrapDegrees(Math.toDegrees(-yaw)) * Mth.DEG_TO_RAD;
        }

        static final StreamCodec<ByteBuf, Stance> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Stance::x, ByteBufCodecs.FLOAT, Stance::z,
                ByteBufCodecs.FLOAT, Stance::yaw, ByteBufCodecs.BOOL, Stance::out, Stance::new);
    }

    /** Where the colossus' middle is while the whole of it does something ({@code y} how far it is raised or lowered), and its yaw. */
    public record Body(Vec3 at, double yaw) {}

    private static final Kind[] KINDS = Kind.values();

    public static final StreamCodec<ByteBuf, ColossusStrike> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ColossusStrike decode(ByteBuf in) {
            return new ColossusStrike(ByteBufCodecs.VAR_INT.decode(in), KINDS[Math.floorMod(in.readByte(), KINDS.length)], in.readByte() & 3,
                    in.readFloat(), in.readFloat(), in.readFloat(), in.readInt(), Stance.STREAM_CODEC.decode(in));
        }

        @Override
        public void encode(ByteBuf out, ColossusStrike strike) {
            ByteBufCodecs.VAR_INT.encode(out, strike.id);
            out.writeByte(strike.kind.ordinal()).writeByte(strike.limb).writeFloat(strike.x).writeFloat(strike.y).writeFloat(strike.z)
                    .writeInt(strike.seed);
            Stance.STREAM_CODEC.encode(out, strike.stance);
        }
    };

    /** One from its cave. */
    public static ColossusStrike fromLair(int id, Kind kind, int limb, float x, float y, float z, int seed) {
        return new ColossusStrike(id, kind, limb, x, y, z, seed, Stance.LAIR);
    }

    /** While the fight goes on, the player is held within this far of the middle: the plaza, and the flat ground round it. */
    public static final double BOUND = 37;
    /** In the second phase, the middle of the arena (z, from the plaza's) and how far from it anyone can go. */
    public static final double OUT_Z = DepthsShape.SECOND_Z, OUT_BOUND = DepthsShape.SECOND_BOUND;

    /** The middle of the arena the fight is in, from the plaza's: the plaza's own, or the second phase's. */
    public static Vec3 arenaMiddle(boolean out) {
        return out ? new Vec3(0, 0, OUT_Z) : Vec3.ZERO;
    }

    /** How far from that anyone can go. */
    public static double arenaBound(boolean out) {
        return out ? OUT_BOUND : BOUND;
    }
    /** The cave's mouth, and how near it is too near. */
    public static final double MOUTH_Z = DepthsShape.MOUTH_Z, CLOSE = 24;

    /** The front limbs: the way they point, as built (degrees, see client/boss/RelicColossusModel). */
    public static final int[] LIMB_YAW = {119, -122};
    /** All four legs, front ones first: the way they point (degrees, 0 to the back, 90 to the left), and how far out their feet are (model pixels). */
    public static final int[] LEG_YAW = {119, -122, 44, -40};
    public static final float[] LEG_OUT = {292, 292, 270, 270};

    /** Where a leg stands as it was built, in the colossus' own frame (blocks; +z ahead). */
    public static Vec3 built(int limb) {
        double a = Math.toRadians(LEG_YAW[limb]), out = LEG_OUT[limb] / 16;
        return new Vec3(Math.sin(a) * out, 0, -Math.cos(a) * out);
    }

    public static final float STOMP_RADIUS = 6, ROCK_RADIUS = 3.2f, SWEEP_HALF = 5;
    /** How many rocks, the ticks between them, and how long each flies. */
    private static final int ROCKS = 7, ROCK_EVERY = 3, ROCK_FLIGHT = 36;
    /** How long a rock takes to rise out of the ground to where it hangs before it is flung. */
    public static final int ROCK_RISE = 20;
    /** From how far to the side the claw darts in, how far past its target it still grabs, half the width it does, and how long it takes. */
    private static final double GRAB_FROM = 14, GRAB_PAST = 3.5;
    public static final double GRAB_HALF = 2.4;
    private static final int DART = 7;
    /**
     * The leg on the ground, from where the colossus stands: where it begins to hit, the least and the most its foot
     * reaches (the plaza's middle and a little past it, see ColossusFight#sweepFor), and that of the swat.
     */
    private static final double LEG_FROM = 34, REAP_LEAST = 58, REAP_MOST = -DepthsShape.LAIR_Z + 10, SWAT_OUT = 57;
    /** On the plaza: where the leg on the ground begins to hit, how far it reaches, and how far round it goes (radians). */
    private static final double OUT_LEG_FROM = 6.5, OUT_REAP_ROUND = Math.PI / 3;
    public static final double OUT_REAP = 31;
    /** The rows of earth: how many, the angle between them, how far from the foot they begin, blocks a tick, half their width. */
    private static final int ROWS = 7, SLAM_ROWS = 24;
    private static final double ROW_ANGLE = 0.28, ROW_FROM = 4;
    public static final double ROW_SPEED = 1.6, ROW_HALF = 1.7;
    /** How long the swat takes to swing. */
    private static final int SWAT_SWING = 7;
    /** After a catch: the claw has risen, and it throws. */
    private static final int HELD_UP = 18, THROW = 36;

    // The slam: how high it rises, how low the ball comes (resting on the ground), and what is crushed under it.
    private static final double SLAM_UP = 6;
    /** How far its middle sinks to have the ball on the ground (the ball's middle is 226 model pixels up, its shell 112 out). */
    public static final double LOW = (226 - 118) / 16.0;
    public static final double SLAM_RADIUS = 11;
    private static final int SLAM_UP_AT = 26, SLAM_FALLS = 34, SLAM_LANDS = 40, SLAM_RISEN = 66;
    /** How long a turn takes. */
    private static final int TURN_TICKS = 26;
    /** The leap: it has crouched; it comes down; it stands again. How high it goes, and what it comes down on. */
    public static final int JUMP_CROUCH = 16, JUMP_LANDS = 48, JUMP_RISEN = 70;
    private static final double JUMP_UP = 18;
    public static final double JUMP_RADIUS = 11;
    /**
     * In the second phase, how far from where it stands its limbs reach to stomp or grab; from how far it leaps onto who
     * is further (between the two it flings rocks or slams: ColossusFight); and how far in from the edge of the arena it
     * comes down, at most.
     */
    public static final double ARM_REACH = 42, JUMP_FROM = 50, JUMP_KEEP_IN = 14;

    // The spin. It lowers itself, and the wreckage it wears on its limbs comes loose (by SHEDS); the bare limbs lay
    // themselves round it in a square, and the wreckage flies into a disc round it (by SQUARED); the disc spins and it
    // moves (from FOLD), growing hot; it slows until it is still; then it leans back, the cooling module comes out of
    // its back and it cools, as long as COOLING_TICKS (the module can be hit once meanwhile); the module goes back in;
    // its legs go back under it, one after another; the wreckage goes back onto them as it stands again.
    public static final int SHEDS = 14, SQUARED = 40, FOLD = 46, SPUN = 322, HEATS = 172, STILL = SPUN + 30;
    /** How far it leans back to cool, its back down, for its module to be in reach (radians). */
    public static final double RECLINE = 0.55;
    /** How far out the corners of the square its limbs make are (blocks), and the ways they are, a limb's (as LEG_YAW). */
    public static final double SQUARE = 13;
    public static final int[] CORNER = {135, -135, 45, -45};
    /** The lid over the module opens, and the module is all the way out: from then on it cools, and can be hit. */
    public static final int MODULE_OPENS = STILL + 4, MODULE_OUT = MODULE_OPENS + 22;
    /** How long it cools, the module out; then it is drawn back in, and in. */
    public static final int COOLING_TICKS = 160, MODULE_IN = MODULE_OUT + COOLING_TICKS, MODULE_SHUT = MODULE_IN + 20;
    public static final int COOLED = MODULE_SHUT + 2, LEGS_UNDER = COOLED + 36, STOOD = LEGS_UNDER + 30;
    /**
     * Past saving (its module is gone): it does not stop, but from {@link #DOOM_TURNS} on runs straight for the edge of
     * the arena nearest where it will lie, bursts against it (see {@link #burstsAt}), and is flung far over it, into the
     * ruins past the end of the city, where the fog hides it.
     */
    public static final int DOOM_TURNS = 300, FLIGHT = 64, LIES = 40;
    /** The disc's radius, how fast it moves (blocks a tick), and how far from the middle its own middle goes before it bounces. */
    public static final double DISC = 17, SPIN_SPEED = 0.9, BOUNCE = OUT_BOUND - DISC;
    /** How fast it turns spinning (radians a tick). */
    private static final double TURNING = 0.5;
    /** How high it is flung. */
    private static final double FLUNG_UP = 46;

    // ---- When ----

    /** The tick it lands on (the sweep and the swat begin to swing, the rocks begin to fly): all before that is warning. */
    public int lands() {
        return switch (kind) {
            case STOMP -> stance.out ? 30 : 34;
            case SWEEP -> 38;
            case CATCH -> 30;
            case DEBRIS -> 28;
            case SWAT -> 9;
            case REAP -> stance.out ? 36 : 42;
            case QUAKE -> 32;
            case SLAM -> SLAM_LANDS;
            case TURN -> TURN_TICKS;
            case SPIN -> FOLD;
            case JUMP -> JUMP_LANDS;
        };
    }

    /** The tick after which it hits nobody any more. */
    public int struck() {
        return switch (kind) {
            case STOMP, CATCH, TURN, JUMP -> lands();
            case SWEEP, REAP, SWAT -> lands() + sweepTicks();
            case QUAKE, SLAM -> lands() + (int) Math.ceil((rows().stream().mapToDouble(Row::length).max().orElse(0) - rowFrom()) / ROW_SPEED) + 1;
            case DEBRIS -> lands() + (ROCKS - 1) * ROCK_EVERY + ROCK_FLIGHT;
            case SPIN -> doomed() ? flungAt() : SPUN;
        };
    }

    /** The tick the claw lets go of who it caught. */
    public int throwsAt() {
        return lands() + THROW;
    }

    /** The tick the limb begins to go home. */
    private int homeAt(boolean caught) {
        return switch (kind) {
            case STOMP, QUAKE, DEBRIS -> lands() + 12;
            case SWEEP, SWAT, REAP -> struck() + 3;
            case CATCH -> caught ? throwsAt() + 5 : lands() + 10;
            case SLAM, TURN, SPIN, JUMP -> ends(caught) - HOME;
        };
    }

    private static final int HOME = 24;
    /** Of a leg laid along the ground drawn home, the share of it taken in lifting the knee. */
    private static final double KNEE_FIRST = 0.5;

    /** The tick it is all over: the limb is home, the last rock down. */
    public int ends(boolean caught) {
        return switch (kind) {
            case SLAM -> Math.max(SLAM_RISEN, struck() + ROW_STANDS);
            case TURN -> TURN_TICKS;
            case SPIN -> doomed() ? wreckedAt() : STOOD;
            case JUMP -> JUMP_RISEN;
            default -> Math.max(homeAt(caught) + HOME, struck() + (kind == Kind.QUAKE ? ROW_STANDS : 0));
        };
    }

    /** How long the earth stands where it has risen, with its sinking back. */
    public static final int ROW_STANDS = 26;

    /** Whether the limb is back where it rests, done with this. */
    public boolean home(double t, boolean caught) {
        return t >= homeAt(caught) + HOME;
    }

    /** Whether a spin ends with it overheated past saving, flung into the city. */
    public boolean doomed() {
        return kind == Kind.SPIN && y > 0.5f;
    }

    // ---- Where ----

    /** Where a limb's foot is when it rests in the cave: drawn in, at the back, where nothing is seen of it. */
    public static Vec3 rest(int limb) {
        return new Vec3(limb == 0 ? 13 : -13, 0, DepthsShape.LAIR_Z - 14);
    }

    /** Where this limb goes back to once it is done. */
    private Vec3 home() {
        return stance.out ? stance.foot(limb) : rest(limb);
    }

    /** Which side the limb is on, seen from the target: 1 toward +x. */
    private double side() {
        return stance.out ? stance.foot(limb).x >= x ? 1 : -1 : limb == 0 ? 1 : -1;
    }

    /** The way the sole of the foot, or the palm of the claw, faces, having faced {@code from}: down, but when it grabs or lies on the ground. */
    public Vec3 palm(double t, Vec3 from, boolean caught) {
        Vec3 down = new Vec3(0, -1, 0), way = down;
        if (kind == Kind.CATCH) {
            way = new Vec3(-side(), -0.1, 0);
        } else if (kind.lies()) {
            double angle = sweptTo(t);
            way = new Vec3(Math.sin(angle), -0.12, Math.cos(angle));
        }
        way = from.lerp(way, smooth(t / (lands() * 0.7))).lerp(down, smooth((t - homeAt(caught)) / HOME));
        return way.lengthSqr() < 1e-4 ? down : way.normalize();
    }

    /** How far the whole leg is laid down along the ground, 0 to 1. */
    public double laid(double t) {
        // Drawn in, the knee is up off the ground first (see #foot).
        return !kind.lies() ? 0 : smooth((t / lands() - 0.2) / 0.6) * (1 - smooth((t - homeAt(false)) / (HOME * KNEE_FIRST)));
    }

    /** Where the foot is after {@code t} ticks, having begun at {@code from}. */
    public Vec3 foot(double t, Vec3 from, boolean caught) {
        int lands = lands(), home = homeAt(caught);
        if (t >= home) {
            Vec3 left = foot(home - 0.001, from, caught);
            if (kind.lies()) {
                // The knee up first, the foot left on the ground till it is; then drawn in under it.
                double after = home + HOME * KNEE_FIRST * 0.8;
                return t < after ? left : travel(left, home(), (t - after) / (home + HOME - after), 9);
            }
            return travel(left, home(), (t - home) / HOME, 9);
        }
        double side = side();
        Vec3 aim = new Vec3(x, y, z);
        switch (kind) {
            case STOMP -> {
                return slam(from, aim, t, lands - 7, lands, 16);
            }
            case CATCH -> {
                // In from the side, low over the ground.
                aim = aim.add(0, 1.8, 0);
                Vec3 beside = aim.add(side * GRAB_FROM, 2, 0);
                if (t < lands - DART) {
                    return travel(from, beside, t / (lands - DART), 3);
                }
                if (!caught || t < lands + 3) {
                    return beside.lerp(aim, darted(t));
                }
                return aim.lerp(held(), smooth((t - lands - 3) / (HELD_UP - 3)));
            }
            case SWEEP -> {
                Vec3 start = onArc(sweptTo(0));
                if (t < lands) {
                    return slam(from, start, t, lands - 12, lands - 3, 7);
                }
                return onArc(sweptTo(t));
            }
            case REAP, SWAT -> {
                // Its foot's middle so far in that the toes are where the sweep's are.
                Vec3 at = onArc(sweptTo(t));
                at = at.add(at.subtract(arcCentre()).normalize().scale(SWEEP_HALF - 2)).add(0, 2, 0);
                double there = lands * 0.93;
                return t < there ? travel(from, at, t / there, 4) : at;
            }
            case QUAKE -> {
                return slam(from, quakeAt(), t, lands - 8, lands, 18);
            }
            default -> {
                return home();
            }
        }
    }

    /** Over to above a place until {@code over}, then down on it, ever faster, until {@code down}. */
    private static Vec3 slam(Vec3 from, Vec3 on, double t, double over, double down, double height) {
        if (t < over) {
            return travel(from, on.add(0, height, 0), t / over, 5);
        }
        double fall = Math.min(1, (t - over) / (down - over));
        return on.add(0, height * (1 - fall * fall), 0);
    }

    private static Vec3 travel(Vec3 from, Vec3 to, double s, double lift) {
        s = Mth.clamp(s, 0, 1);
        return from.lerp(to, smooth(s)).add(0, lift * Math.sin(s * Math.PI), 0);
    }

    static double smooth(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Where the claw holds up who it caught. */
    public Vec3 held() {
        if (stance.out) {
            Vec3 toward = new Vec3(x - stance.x, 0, z - stance.z);
            toward = toward.lengthSqr() < 0.01 ? Vec3.ZERO : toward.normalize();
            return stance.at().add(toward.scale(9)).add(0, Math.max(15, y), 0);
        }
        return new Vec3(x * 0.65, Math.max(12, y), Mth.lerp(0.35, z, -16));
    }

    /** How fast it throws them, in blocks per tick: to come down beyond the middle, as far from the cave as it goes; on the plaza, away from it. */
    public Vec3 throwSpeed() {
        if (stance.out) {
            Vec3 away = held().subtract(stance.at()).multiply(1, 0, 1);
            away = away.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : away.normalize();
            return new Vec3(away.x * 0.9, 0.4, away.z * 0.9);
        }
        Vec3 way = new Vec3(x * 0.1, 0, 12).subtract(held());
        return new Vec3(way.x / 10, 0.3, way.z / 10);
    }

    // The sweep's arc, round where the colossus stands.

    private Vec3 arcCentre() {
        return stance.out ? stance.at() : new Vec3(0, 0, DepthsShape.LAIR_Z);
    }

    /** The middle of the arc, as a Zone measures angles: straight out of the cave, or the way the leg goes. */
    private double arcMiddle() {
        return stance.out ? stance.legAngle(limb) : 0;
    }

    /** Which end of the arc it begins at: 1 the one further round toward +x. */
    public int startSide() {
        return stance.out ? (seed & 1) == 0 ? 1 : -1 : limb == 0 ? 1 : -1;
    }

    private double arcRadius() {
        double out = Math.hypot(x, z - DepthsShape.LAIR_Z);
        if (stance.out) {
            return OUT_REAP - SWEEP_HALF;
        }
        return switch (kind) {
            case REAP -> Mth.clamp(out, REAP_LEAST - SWEEP_HALF, REAP_MOST - SWEEP_HALF);
            case SWAT -> SWAT_OUT - SWEEP_HALF;
            default -> out;
        };
    }

    /** How far to each side of the arc's middle it goes (radians): to the plaza's edge; on the plaza, a sixth of the way round. */
    private double sweepReach() {
        if (stance.out) {
            return OUT_REAP_ROUND;
        }
        double r = arcRadius(), d = -DepthsShape.LAIR_Z, edge = BOUND + 1;
        if (kind.lies()) {
            r = Math.min(r, Math.sqrt(d * d - edge * edge));  // where the plaza is widest, seen from there, if the leg reaches as far
        }
        return Math.max(Math.acos(Mth.clamp((r * r + d * d - edge * edge) / (2 * r * d), -1, 1)), 9 / r);
    }

    /** Where on the arc the foot is: at its beginning until it lands, then on its way to the other end. */
    private double sweptTo(double t) {
        return arcMiddle() + sweepReach() * startSide() * (1 - 2 * Mth.clamp((t - lands()) / sweepTicks(), 0, 1));
    }

    private int sweepTicks() {
        return kind == Kind.SWAT ? SWAT_SWING : Mth.clamp((int) Math.round(2 * sweepReach() * arcRadius() / 3.2), 8, 26);
    }

    private Vec3 onArc(double angle) {
        double r = arcRadius();
        Vec3 centre = arcCentre();
        return new Vec3(centre.x + Math.sin(angle) * r, 0, centre.z + Math.cos(angle) * r);
    }

    // ---- The whole of it ----

    /** Where its middle is and how it is turned while it does this; null if it does not move for it. */
    public Body body(double t) {
        return switch (kind) {
            case SLAM -> new Body(stance.at().add(0, slamHeight(t), 0), stance.yaw);
            case TURN -> new Body(stance.at(), stance.yaw + x * smooth(t / TURN_TICKS));
            case SPIN -> new Body(spunTo(t).add(0, spinHeight(t), 0), stance.yaw);
            case JUMP -> new Body(jumpedTo(t), jumpYaw(t));
            default -> null;
        };
    }

    /** Where it stands once it is done. */
    public Stance endStance() {
        return switch (kind) {
            case TURN -> Stance.standing(stance.x, stance.z, stance.yaw + x);
            case SPIN -> {
                Vec3 at = spunTo(ends(false));
                yield Stance.standing(at.x, at.z, stance.yaw);
            }
            case JUMP -> Stance.standing(x, z, jumpYaw(JUMP_RISEN));
            default -> stance;
        };
    }

    /** Where a leg's foot is while the whole of it does this. */
    public Vec3 bodyFoot(int leg, double t) {
        return switch (kind) {
            case TURN -> {
                // Two at a time, crosswise: never fewer than two on the ground.
                boolean first = leg == 0 || leg == 3;
                double from = first ? 2 : TURN_TICKS / 2.0, to = first ? TURN_TICKS / 2.0 : TURN_TICKS - 2;
                yield travel(stance.foot(leg), endStance().foot(leg), (t - from) / (to - from), 3.5);
            }
            case SPIN -> spinFoot(leg, t);
            case JUMP -> {
                if (t < JUMP_CROUCH) {
                    yield stance.foot(leg);
                }
                if (t >= JUMP_LANDS) {
                    yield endStance().foot(leg);
                }
                // In the air, where they are as built round it, drawn up a little.
                Vec3 body = jumpedTo(t), built = built(leg);
                double s = (t - JUMP_CROUCH) / (JUMP_LANDS - JUMP_CROUCH);
                yield Stance.standing(body.x, body.z, jumpYaw(t)).world(built.x, Math.max(0, body.y) + 2.5 * Math.sin(s * Math.PI), built.z);
            }
            default -> stance.foot(leg);
        };
    }

    // The leap.

    /** Where its middle is: crouching, through the air in an arc, sinking into its legs where it comes down, and up again. */
    private Vec3 jumpedTo(double t) {
        if (t < JUMP_CROUCH) {
            return stance.at().add(0, -1.2 * smooth(t / JUMP_CROUCH), 0);
        }
        if (t < JUMP_LANDS) {
            double s = (t - JUMP_CROUCH) / (JUMP_LANDS - JUMP_CROUCH);
            return stance.at().lerp(new Vec3(x, 0, z), s).add(0, JUMP_UP * 4 * s * (1 - s) - 1.2 * (1 - smooth(s * 4)), 0);
        }
        double after = t - JUMP_LANDS;
        return new Vec3(x, after < 16 ? -1.4 * Math.sin(after / 16 * Math.PI) : 0, z);
    }

    /** Its yaw: turned in the air to face the way it leapt. */
    private double jumpYaw(double t) {
        double way = -Math.atan2(x - stance.x, z - stance.z), turn = Mth.wrapDegrees(Math.toDegrees(way - stance.yaw)) * Mth.DEG_TO_RAD;
        return stance.yaw + turn * smooth((t - JUMP_CROUCH) / (JUMP_LANDS - JUMP_CROUCH));
    }

    /** The way a leg's sole faces while the whole of it does this. */
    public Vec3 bodyPalm(int leg, double t) {
        double laid = bodyLaid(t);
        if (laid <= 0) {
            return new Vec3(0, -1, 0);
        }
        Body body = body(t);
        Vec3 out = spinFoot(leg, t).subtract(body.at()).multiply(1, 0, 1);
        out = out.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : out.normalize();
        return new Vec3(0, -1, 0).lerp(new Vec3(out.x, -0.12, out.z), laid).normalize();
    }

    /** How far its legs are laid along the ground while the whole of it does this. */
    public double bodyLaid(double t) {
        if (kind != Kind.SPIN) {
            return 0;
        }
        return 0;  // the spin's limbs lie in a square, drawn so by the client (#squared)
    }

    /** How far a leg has gone from standing to lying in the square round it, 0 to 1, while it spins. */
    public double squared(int leg, double t) {
        if (kind != Kind.SPIN) {
            return 0;
        }
        double in = smooth((t - SHEDS) / (SQUARED - SHEDS));
        return doomed() ? in : in * (1 - smooth((t - legsFrom(leg)) / LEG_BACK));
    }

    /** When a leg starts back under it, after the spin, and how long it takes. */
    private static double legsFrom(int leg) {
        return COOLED + leg * 5;
    }

    private static final double LEG_BACK = LEGS_UNDER - 15 - COOLED;

    /**
     * How far the wreckage on its limbs has gone from them into the disc, 0 to 1: the first {@link #LOOSE} of it coming
     * loose, the rest flying. Back onto them as it stands up.
     */
    public double shed(double t) {
        if (kind != Kind.SPIN) {
            return 0;
        }
        double out = LOOSE * smooth(t / SHEDS) + (1 - LOOSE) * smooth((t - SHEDS) / (SQUARED - SHEDS));
        return doomed() ? out : out * (1 - smooth((t - LEGS_UNDER + 2) / (STOOD - LEGS_UNDER - 4)));
    }

    public static final double LOOSE = 0.2;

    /** How far the disc has turned round it (radians). */
    public double discTurn(double t) {
        return kind != Kind.SPIN ? 0 : spinYaw(t) - stance.yaw;
    }

    /**
     * How far the disc sags toward its back, where the cooling module comes out (radians): overheated, as it stops; up
     * again as its legs go back under it.
     */
    public double droop(double t) {
        if (kind != Kind.SPIN || doomed()) {
            return 0;
        }
        return DROOP * smooth((t - SPUN - 10) / (STILL + 4 - SPUN - 10)) * (1 - smooth((t - COOLED) / (LEGS_UNDER - 10 - COOLED)));
    }

    private static final double DROOP = 0.14;

    /** How far it leans back, its back down (radians): cooling. */
    public double recline(double t) {
        if (kind != Kind.SPIN || doomed()) {
            return 0;
        }
        return RECLINE * smooth((t - STILL) / (MODULE_OPENS + 6 - STILL)) * (1 - smooth((t - MODULE_IN) / (COOLED + 6 - MODULE_IN)));
    }

    /**
     * Where the middle of the cooling module is, out of the vent in its back (from the arena's middle). In model
     * pixels: the ball's middle 226 up, the module's middle 138 out of it; and the ball's tilt (0.06) up at the back.
     */
    public Vec3 modulePoint(double t) {
        Body body = body(t);
        double down = recline(t) - 0.06, out = 138 / 16.0, back = backAngle(t);
        return body.at().add(Math.sin(back) * Math.cos(down) * out, 226 / 16.0 - Math.sin(down) * out, Math.cos(back) * Math.cos(down) * out);
    }

    // The slam.

    private double slamHeight(double t) {
        if (t < SLAM_UP_AT) {
            return SLAM_UP * smooth(t / SLAM_UP_AT);
        }
        if (t < SLAM_FALLS) {
            return SLAM_UP + 0.3 * Math.sin((t - SLAM_UP_AT) * 0.9);
        }
        if (t < SLAM_LANDS) {
            double fall = (t - SLAM_FALLS) / (SLAM_LANDS - SLAM_FALLS);
            return Mth.lerp(fall * fall, SLAM_UP, -LOW);
        }
        return Mth.lerp(smooth((t - SLAM_LANDS - 8) / (SLAM_RISEN - SLAM_LANDS - 8)), -LOW, 0);
    }

    // The spin.

    /** How fast it goes over the ground (blocks a tick). */
    private double spinSpeed(double t) {
        if (t < FOLD) {
            return 0;
        }
        if (t < FOLD + 20) {
            return SPIN_SPEED * (t - FOLD) / 20;
        }
        return t < SPUN || doomed() ? SPIN_SPEED : SPIN_SPEED * Math.max(0, 1 - (t - SPUN) / 12);
    }

    /** Where its middle is on the ground; bouncing off the edge of the arena, until it stops (or, doomed, runs for the edge and is flung). */
    public Vec3 spunTo(double t) {
        if (doomed() && t > DOOM_TURNS) {
            Vec3 from = bounced(DOOM_TURNS), edge = edge();
            double s = Mth.clamp((t - DOOM_TURNS) / (burstsAt() - DOOM_TURNS), 0, 1);
            Vec3 ground = from.lerp(edge, s);
            if (t <= burstsAt()) {
                return ground;
            }
            // Flung, from the edge, far into the ruins.
            double f = Mth.clamp((t - burstsAt()) / FLIGHT, 0, 1);
            return edge.lerp(new Vec3(0, 0, DepthsShape.THROWN_Z), f).add(0, FLUNG_UP * 4 * f * (1 - f), 0);
        }
        return bounced(t);
    }

    /** Where its middle is on the ground, bouncing off the edge of the arena, until it has stopped. */
    private Vec3 bounced(double t) {
        Vec3 middle = arenaMiddle(true);
        double px = stance.x - middle.x, pz = stance.z - middle.z, vx = Math.sin(x), vz = Math.cos(x);
        double until = Math.min(t, SPUN + 14);
        int whole = (int) Math.floor(until);
        for (int i = 0; i < whole; i++) {
            double speed = spinSpeed(i + 0.5);
            px += vx * speed;
            pz += vz * speed;
            double out = Math.hypot(px, pz);
            if (out > BOUNCE) {
                double nx = px / out, nz = pz / out, against = vx * nx + vz * nz;
                if (against > 0) {
                    vx -= 2 * against * nx;
                    vz -= 2 * against * nz;
                }
                px = nx * BOUNCE;
                pz = nz * BOUNCE;
            }
        }
        double speed = spinSpeed(whole + 0.5) * (until - whole);
        return new Vec3(middle.x + px + vx * speed, 0, middle.z + pz + vz * speed);
    }

    /** Where it runs to, doomed: as far as it goes toward where it will lie, its edge at the arena's. */
    private static Vec3 edge() {
        return arenaMiddle(true).add(0, 0, BOUNCE);
    }

    /** The tick it bursts against the edge of the arena, doomed. */
    public int burstsAt() {
        return DOOM_TURNS + (int) Math.ceil(bounced(DOOM_TURNS).distanceTo(edge()) / (SPIN_SPEED * 1.2)) + 1;
    }

    /** It comes down, far off; and lies still. */
    public int flungAt() {
        return burstsAt() + FLIGHT;
    }

    public int wreckedAt() {
        return flungAt() + LIES;
    }

    /** Where it struck the edge, before it was flung: where it leaves its magnetic manipulator behind. */
    public Vec3 stoppedAt() {
        return edge();
    }

    private double spinHeight(double t) {
        double low = -LOW * smooth(t / SHEDS);
        if (doomed()) {
            // Shuddering as it overheats; lying where it fell, half sunk in the rubble.
            if (t > DOOM_TURNS && t < burstsAt()) {
                low += 0.25 * Math.sin(t * 2.7) * smooth((t - DOOM_TURNS) / 20);
            }
            return t > flungAt() ? -LOW - 1.2 * smooth((t - flungAt()) / 6) : low;
        }
        // Its legs under it first (see #spinFoot), then up on them.
        return Mth.lerp(smooth((t - LEGS_UNDER + 4) / (STOOD - LEGS_UNDER + 4)), low, 0);
    }

    /** How fast it turns: up to speed as it folds out; slowing to a stop once it is done; tumbling as it is flung. */
    private double turning(double t) {
        if (t < FOLD + 10) {
            return TURNING * smooth((t - SQUARED) / (FOLD + 10 - SQUARED));
        }
        if (doomed()) {
            int bursts = burstsAt();
            return t < bursts ? TURNING : t < bursts + FLIGHT ? 0.16 : 0;
        }
        return TURNING * (1 - smooth((t - SPUN) / (STILL - SPUN)));
    }

    /** Its yaw while it spins (radians): the sum of how fast it has turned. */
    public double spinYaw(double t) {
        double yaw = stance.yaw, step = 0.5;
        // Each half tick the same way on the client and the server.
        int halves = (int) Math.floor(t / step);
        for (int i = 0; i < halves; i++) {
            yaw += turning((i + 0.5) * step) * step;
        }
        return yaw + turning(halves * step + 0.25) * (t - halves * step);
    }

    /** How hot it is: 0 cold, 1 overheated (more, past saving). Cooling, it goes down as the module's time runs out. */
    public double heat(double t) {
        if (kind != Kind.SPIN) {
            return 0;
        }
        if (doomed()) {
            int bursts = burstsAt();
            return smooth((t - 60) / (DOOM_TURNS - 60)) + 0.5 * smooth((t - DOOM_TURNS) / (bursts - DOOM_TURNS))
                    - 1.5 * smooth((t - bursts - FLIGHT) / 60);
        }
        return smooth((t - HEATS) / (SPUN - HEATS)) * (1 - 0.85 * Mth.clamp((t - MODULE_OUT) / COOLING_TICKS, 0, 1));
    }

    /** How many ticks it still has to cool, the module out; below 0 when it is not cooling. */
    public double coolingLeft(double t) {
        return doomed() || t < MODULE_OUT || t > MODULE_IN ? -1 : MODULE_IN - t;
    }

    /**
     * How far its cooling module is out of the back of the ball, 0 to 1: the first part of it the lid opening, then the
     * module sliding out, then its fins spreading (client/boss/RelicColossusModel#setModule). Doomed, its lid is open on
     * what is left of it.
     */
    public double moduleOut(double t) {
        if (kind != Kind.SPIN) {
            return 0;
        }
        if (doomed()) {
            return 0.35 * smooth((t - DOOM_TURNS) / 12);
        }
        return smooth((t - MODULE_OPENS) / (MODULE_OUT - MODULE_OPENS)) * (1 - smooth((t - MODULE_IN) / (MODULE_SHUT - MODULE_IN)));
    }

    /** The way its back faces (a Zone's angle): where the module is. The disc turns, not it. */
    public double backAngle(double t) {
        return Mth.wrapDegrees(Math.toDegrees(-stance.yaw + Math.PI)) * Mth.DEG_TO_RAD;
    }

    /** Where a leg's foot is in the square round it (in its own frame: blocks, +x left, +z ahead). */
    public static Vec3 squareFoot(int leg) {
        // Along a side of the square, from the leg's own corner most of the way to the next.
        double a = Math.toRadians(CORNER[leg]), b = Math.toRadians(CORNER[leg] + 90);
        Vec3 corner = new Vec3(Math.sin(a), 0, -Math.cos(a)).scale(SQUARE), next = new Vec3(Math.sin(b), 0, -Math.cos(b)).scale(SQUARE);
        return corner.lerp(next, 0.85);
    }

    /** Where a leg's foot is in the square, or going there, or back onto its feet. */
    private Vec3 spinFoot(int leg, double t) {
        Body body = body(t);
        Stance now = Stance.standing(body.at().x, body.at().z, body.yaw());
        Vec3 local = squareFoot(leg);
        Vec3 square = now.world(local.x, Math.max(0, body.at().y + LOW), local.z);
        if (t < SQUARED) {
            return travel(stance.foot(leg), square, (t - SHEDS) / (SQUARED - SHEDS), 3);
        }
        if (!doomed() && t > COOLED) {
            // One after another, back under it, before it rises.
            return travel(square, endStance().foot(leg), (t - legsFrom(leg)) / LEG_BACK, 3);
        }
        return square;
    }

    // ---- What it hits ----

    /** A piece of a ring on the ground: round x, z, between two radii and two angles (0 toward +z, growing toward +x). */
    public record Zone(double x, double z, double inner, double outer, double from, double to) {
        static Zone circle(double x, double z, double radius) {
            return new Zone(x, z, 0, radius, -Math.PI, Math.PI);
        }

        public boolean round() {
            return to - from > 6.28;
        }

        public boolean has(double px, double pz) {
            double out = Math.hypot(px - x, pz - z), angle = Math.atan2(px - x, pz - z);
            return out >= inner && out <= outer && (round() || Math.abs(Mth.wrapDegrees(Math.toDegrees(angle - (from + to) / 2))) * Mth.DEG_TO_RAD <= (to - from) / 2);
        }
    }

    /** The ground it will hit (not the rocks', nor the rows of earth, nor the claw's line: see {@link #rocks}, {@link #rows} and {@link #grab}). */
    public Zone zone() {
        Vec3 centre = arcCentre();
        return switch (kind) {
            case STOMP -> Zone.circle(x, z, STOMP_RADIUS);
            case SWEEP -> new Zone(centre.x, centre.z, arcRadius() - SWEEP_HALF, arcRadius() + SWEEP_HALF,
                    arcMiddle() - sweepReach(), arcMiddle() + sweepReach());
            case REAP, SWAT -> new Zone(centre.x, centre.z, stance.out ? OUT_LEG_FROM : LEG_FROM, arcRadius() + SWEEP_HALF,
                    arcMiddle() - sweepReach(), arcMiddle() + sweepReach());
            case QUAKE -> Zone.circle(quakeAt().x, quakeAt().z, STOMP_RADIUS);
            case SLAM -> Zone.circle(stance.x, stance.z, SLAM_RADIUS);
            case SPIN -> Zone.circle(stance.x, stance.z, DISC);
            case JUMP -> Zone.circle(x, z, JUMP_RADIUS);
            case DEBRIS, CATCH, TURN -> null;
        };
    }

    /** Whether the swinging foot goes over someone there within the tick that ends at {@code t}. */
    public boolean swungOver(double t, double px, double pz) {
        Zone zone = zone();
        if (zone == null || !zone.has(px, pz) || t <= lands() || t > struck()) {
            return false;
        }
        double length = struck() - lands(), reach = sweepReach() * startSide();
        double angle = Mth.wrapDegrees(Math.toDegrees(Math.atan2(px - zone.x, pz - zone.z) - arcMiddle())) * Mth.DEG_TO_RAD;
        // When the foot passes, from 0 to 1; the last tick takes the rest.
        double passes = Mth.clamp((1 - angle / reach) / 2, 0, 1) * length + lands();
        return passes <= t && (passes > t - 1 || t - 1 <= lands());
    }

    /** The line the claw darts along: from beside the target to a little past it. */
    public Row grab() {
        double side = side();
        return new Row(x + side * GRAB_FROM, z, -side, 0, GRAB_FROM + GRAB_PAST);
    }

    /** How far along it the claw is, 0 to 1 at the target. */
    private double darted(double t) {
        double in = Mth.clamp((t - lands() + DART) / DART, 0, 1);
        return in * in;
    }

    /** Whether the claw comes to someone there within the tick that ends at {@code t}. */
    public boolean grabs(double t, double px, double pz) {
        if (t <= lands() - DART || t > lands()) {
            return false;
        }
        Row line = grab();
        double along = line.along(px, pz);
        return Math.abs(line.aside(px, pz)) < GRAB_HALF && along > darted(t - 1) * GRAB_FROM - 1 && along < darted(t) * GRAB_FROM + GRAB_PAST;
    }

    /** A line on the ground, of earth rising one piece after another or of the claw: from x, z that way, {@code length} far. */
    public record Row(double x, double z, double dx, double dz, double length) {
        public Vec3 at(double along) {
            return new Vec3(x + dx * along, 0, z + dz * along);
        }

        double along(double px, double pz) {
            return (px - x) * dx + (pz - z) * dz;
        }

        double aside(double px, double pz) {
            return (px - x) * dz - (pz - z) * dx;
        }
    }

    /** Where the foot comes down to raise the rows: before the cave, or on the plaza a little out from where it stands, toward the target. */
    private Vec3 quakeAt() {
        if (stance.out) {
            Vec3 foot = stance.foot(limb), toward = new Vec3(x - foot.x, 0, z - foot.z);
            return toward.lengthSqr() < 1 ? foot : foot.add(toward.normalize().scale(3));
        }
        return new Vec3(limb == 0 ? 7 : -7, 0, MOUTH_Z + 11);
    }

    /** The rows, the middle one toward the target, each as far as the player can go. */
    public List<Row> rows() {
        if (!kind.quakes()) {
            return List.of();
        }
        Vec3 from = kind == Kind.SLAM ? stance.at() : quakeAt();
        // As far as the edge of the arena, measured from its middle.
        Vec3 middle = arenaMiddle(stance.out), on = from.subtract(middle);
        double toward = Math.atan2(x - from.x, z - from.z), edge = arenaBound(stance.out) + 2;
        // The slam's go out all round it; the foot's, toward the target.
        int count = kind == Kind.SLAM ? SLAM_ROWS : ROWS;
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double angle = kind == Kind.SLAM ? toward + i * 2 * Math.PI / count : toward + (i - ROWS / 2) * ROW_ANGLE, dx = Math.sin(angle), dz = Math.cos(angle), b = on.x * dx + on.z * dz;
            double length = -b + Math.sqrt(Math.max(0, b * b - on.x * on.x - on.z * on.z + edge * edge));
            if (length > rowFrom() + 4) {
                rows.add(new Row(from.x, from.z, dx, dz, length));
            }
        }
        return rows;
    }

    /** How far along the rows the earth is breaking out at {@code t}. */
    public double rowsAt(double t) {
        return rowFrom() + Math.max(0, t - lands()) * ROW_SPEED;
    }

    /** Where along them it begins: near the foot, or at the edge of what the ball crushes. */
    private double rowFrom() {
        return kind == Kind.SLAM ? SLAM_RADIUS - 2 : ROW_FROM;
    }

    /** Whether earth breaks out under someone there within the tick that ends at {@code t}, or has only just. */
    public boolean raised(double t, double px, double pz) {
        if (t <= lands()) {
            return false;
        }
        double now = rowsAt(t);
        for (Row row : rows()) {
            double along = row.along(px, pz);
            if (Math.abs(row.aside(px, pz)) < ROW_HALF && along > now - 2 * ROW_SPEED && along <= now && along >= rowFrom() && along <= row.length) {
                return true;
            }
        }
        return false;
    }

    /** Where the eye is that pulls at the rocks: in the dark of the cave, or on the ball, a little before it. */
    public Vec3 eye() {
        if (stance.out) {
            return stance.world(0, 13.5, 7.5);
        }
        return new Vec3(0, 14, MOUTH_Z - 2);
    }

    /**
     * A rock flung: it is torn out of the ground at {@code ground}, hangs at {@code start}, and flies from
     * there to {@code end} from tick {@code leaves} to {@code lands}.
     */
    public record Rock(Vec3 ground, Vec3 start, Vec3 end, int risesAt, int leaves, int lands) {
        public Vec3 at(double t) {
            if (t < leaves) {
                // Up with a jerk, then trembling where it hangs.
                double up = 1 - Math.pow(1 - Mth.clamp((t - risesAt) / ROCK_RISE, 0, 1), 3);
                return ground.lerp(start, up).add(0.12 * up * Math.sin(t * 2.1 + start.x), 0.3 * up * Math.sin(t * 0.5 + start.x), 0);
            }
            double s = Mth.clamp((t - leaves) / (lands - leaves), 0, 1);
            return start.lerp(end, s).add(0, 60 * s * (1 - s), 0);
        }
    }

    public List<Rock> rocks() {
        if (kind != Kind.DEBRIS) {
            return List.of();
        }
        Random random = new Random(seed);
        List<Rock> rocks = new ArrayList<>(ROCKS);
        double toward = Math.atan2(x - stance.x, z - stance.z);
        for (int i = 0; i < ROCKS; i++) {
            // The first at the target, the others scattered round it.
            double angle = (i + random.nextDouble() * 0.7) / (ROCKS - 1) * 2 * Math.PI, out = i == 0 ? 0 : 5 + random.nextDouble() * 10;
            Vec3 end = new Vec3(x + Math.sin(angle) * out, 0, z + Math.cos(angle) * out);
            Vec3 middle = arenaMiddle(stance.out), off = end.subtract(middle);
            double far = Math.hypot(off.x, off.z), bound = arenaBound(stance.out);
            if (far > bound - 1) {
                end = middle.add(off.scale((bound - 1) / far));
            }
            int leaves = lands() + i * ROCK_EVERY;
            double across = 2.0 * i / (ROCKS - 1) - 1;
            Vec3 ground, start;
            if (stance.out) {
                // Out of the ground round it, into an arch over it, toward the target.
                double way = toward + across * 1.3;
                double from = 11 + random.nextDouble() * 4;
                ground = stance.at().add(Math.sin(way) * from, -1.5, Math.cos(way) * from);
                Vec3 ahead = new Vec3(Math.sin(toward), 0, Math.cos(toward)), aside = new Vec3(ahead.z, 0, -ahead.x);
                start = stance.at().add(ahead.scale(8)).add(aside.scale(across * 13)).add(0, 22 - 8 * across * across, 0);
            } else {
                // Out of the ground before the cave, into an arch before its mouth.
                ground = new Vec3(across * 19 + random.nextDouble() * 4 - 2, -1.5, MOUTH_Z + 15 + random.nextDouble() * 8);
                start = new Vec3(across * 15, 18 - 8 * across * across, MOUTH_Z + 8);
            }
            rocks.add(new Rock(ground, start, end, i, leaves, leaves + ROCK_FLIGHT));
        }
        return rocks;
    }
}
