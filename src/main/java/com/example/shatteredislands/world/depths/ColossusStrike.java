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
 * One attack of the Relic Colossus from its cave: what it is, with which limb, at what. Everything about
 * it follows from this and the ticks since it began, so that the server, which deals the blows
 * (ColossusFight), and the client, which shows them (client/depths/ColossusFightView), agree.
 *
 * <p>Places are relative to the arena's middle, where the player landed (see DepthsShape); a foot's
 * place is that of the ground it would stand on.
 *
 * @param limb the front limb that does it: 0 the left one (toward +x), 1 the right one; for what it does without, 0
 * @param x,y,z what it is aimed at; y is over 0 only for a catch in the air
 */
public record ColossusStrike(int id, Kind kind, int limb, float x, float y, float z, int seed) {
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
        /** The whole leg laid on the ground and dragged sideways: over everything from the cave out to the foot, the near third of the plaza. */
        REAP,
        /** The foot comes down before the cave, and rows of earth break out of the ground away from it, across the plaza. */
        QUAKE;

        /** Whether a limb does it. */
        public boolean limbed() {
            return this != DEBRIS;
        }

        /** Whether it goes on by itself once the limb has done its part. */
        public boolean lasting() {
            return this == DEBRIS || this == QUAKE;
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
            return !limbed() || !other.limbed() || sweeps() == other.sweeps() && this != REAP && other != REAP;
        }
    }

    private static final Kind[] KINDS = Kind.values();

    public static final StreamCodec<ByteBuf, ColossusStrike> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ColossusStrike decode(ByteBuf in) {
            return new ColossusStrike(ByteBufCodecs.VAR_INT.decode(in), KINDS[Math.floorMod(in.readByte(), KINDS.length)], in.readByte() & 1,
                    in.readFloat(), in.readFloat(), in.readFloat(), in.readInt());
        }

        @Override
        public void encode(ByteBuf out, ColossusStrike strike) {
            ByteBufCodecs.VAR_INT.encode(out, strike.id);
            out.writeByte(strike.kind.ordinal()).writeByte(strike.limb).writeFloat(strike.x).writeFloat(strike.y).writeFloat(strike.z)
                    .writeInt(strike.seed);
        }
    };

    /** While the fight goes on, the player is held within this far of the middle: the plaza, and the flat ground round it. */
    public static final double BOUND = 37;
    /** The cave's mouth, and how near it is too near. */
    public static final double MOUTH_Z = DepthsShape.MOUTH_Z, CLOSE = 24;

    /** The front limbs: the way they point, as built (degrees, see client/boss/RelicColossusModel). */
    public static final int[] LIMB_YAW = {119, -122};

    public static final float STOMP_RADIUS = 6, ROCK_RADIUS = 3.2f, SWEEP_HALF = 5;
    /** How many rocks, the ticks between them, and how long each flies. */
    private static final int ROCKS = 7, ROCK_EVERY = 3, ROCK_FLIGHT = 36;
    /** How long a rock takes to rise out of the ground to where it hangs before it is flung. */
    public static final int ROCK_RISE = 20;
    /** From how far to the side the claw darts in, how far past its target it still grabs, half the width it does, and how long it takes. */
    private static final double GRAB_FROM = 14, GRAB_PAST = 3.5;
    public static final double GRAB_HALF = 2.4;
    private static final int DART = 7;
    /** The leg on the ground, from where the colossus stands: where it begins to hit, the least and the most its foot reaches, and that of the swat. */
    private static final double LEG_FROM = 34, REAP_LEAST = 58, REAP_MOST = 70, SWAT_OUT = 57;
    /** The rows of earth: how many, the angle between them, how far from the foot they begin, blocks a tick, half their width. */
    private static final int ROWS = 7;
    private static final double ROW_ANGLE = 0.28, ROW_FROM = 4;
    public static final double ROW_SPEED = 1.6, ROW_HALF = 1.7;
    /** How long the swat takes to swing. */
    private static final int SWAT_SWING = 7;
    /** After a catch: the claw has risen, and it throws. */
    private static final int HELD_UP = 18, THROW = 36;

    // ---- When ----

    /** The tick it lands on (the sweep and the swat begin to swing, the rocks begin to fly): all before that is warning. */
    public int lands() {
        return switch (kind) {
            case STOMP -> 34;
            case SWEEP -> 38;
            case CATCH -> 30;
            case DEBRIS -> 28;
            case SWAT -> 9;
            case REAP -> 42;
            case QUAKE -> 32;
        };
    }

    /** The tick after which it hits nobody any more. */
    public int struck() {
        return switch (kind) {
            case STOMP, CATCH -> lands();
            case SWEEP, REAP, SWAT -> lands() + sweepTicks();
            case QUAKE -> lands() + (int) Math.ceil((rows().stream().mapToDouble(Row::length).max().orElse(0) - ROW_FROM) / ROW_SPEED) + 1;
            case DEBRIS -> lands() + (ROCKS - 1) * ROCK_EVERY + ROCK_FLIGHT;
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
        };
    }

    private static final int HOME = 24;

    /** The tick it is all over: the limb is home, the last rock down. */
    public int ends(boolean caught) {
        return Math.max(homeAt(caught) + HOME, struck() + (kind == Kind.QUAKE ? ROW_STANDS : 0));
    }

    /** How long the earth stands where it has risen, with its sinking back. */
    public static final int ROW_STANDS = 26;

    /** Whether the limb is back in the cave, done with this. */
    public boolean home(double t, boolean caught) {
        return t >= homeAt(caught) + HOME;
    }

    // ---- Where ----

    /** Where a limb's foot is when it rests: drawn in, at the back of the cave, where nothing is seen of it. */
    public static Vec3 rest(int limb) {
        return new Vec3(limb == 0 ? 13 : -13, 0, DepthsShape.LAIR_Z - 14);
    }

    /** The way the sole of the foot, or the palm of the claw, faces, having faced {@code from}: down, but when it grabs or lies on the ground. */
    public Vec3 palm(double t, Vec3 from, boolean caught) {
        Vec3 down = new Vec3(0, -1, 0), way = down;
        if (kind == Kind.CATCH) {
            way = new Vec3(limb == 0 ? -1 : 1, -0.1, 0);
        } else if (kind.lies()) {
            double angle = sweptTo(t);
            way = new Vec3(Math.sin(angle), -0.12, Math.cos(angle));
        }
        way = from.lerp(way, smooth(t / (lands() * 0.7))).lerp(down, smooth((t - homeAt(caught)) / HOME));
        return way.lengthSqr() < 1e-4 ? down : way.normalize();
    }

    /** How far the whole leg is laid down along the ground, 0 to 1. */
    public double laid(double t) {
        return !kind.lies() ? 0 : smooth((t / lands() - 0.2) / 0.6) * (1 - smooth((t - homeAt(false)) / HOME));
    }

    /** Where the foot is after {@code t} ticks, having begun at {@code from}. */
    public Vec3 foot(double t, Vec3 from, boolean caught) {
        int lands = lands(), home = homeAt(caught);
        if (t >= home) {
            return travel(foot(home - 0.001, from, caught), rest(limb), (t - home) / HOME, 9);
        }
        double side = limb == 0 ? 1 : -1;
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
                Vec3 start = onArc(sweepReach() * side);
                if (t < lands) {
                    return slam(from, start, t, lands - 12, lands - 3, 7);
                }
                return onArc(sweptTo(t));
            }
            case REAP, SWAT -> {
                // Its foot's middle so far in that the toes are where the sweep's are.
                Vec3 at = onArc(sweptTo(t)), lair = new Vec3(0, 0, DepthsShape.LAIR_Z);
                at = at.add(at.subtract(lair).normalize().scale(SWEEP_HALF - 2)).add(0, 2, 0);
                double there = lands * 0.93;
                return t < there ? travel(from, at, t / there, 4) : at;
            }
            case QUAKE -> {
                return slam(from, quakeAt(), t, lands - 8, lands, 18);
            }
            default -> {
                return rest(limb);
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
        return new Vec3(x * 0.65, Math.max(12, y), Mth.lerp(0.35, z, -16));
    }

    /** How fast it throws them, in blocks per tick: to come down beyond the middle, as far from the cave as it goes. */
    public Vec3 throwSpeed() {
        Vec3 way = new Vec3(x * 0.1, 0, 12).subtract(held());
        return new Vec3(way.x / 10, 0.3, way.z / 10);
    }

    // The sweep's arc, round where the colossus stands.

    private double arcRadius() {
        double out = Math.hypot(x, z - DepthsShape.LAIR_Z);
        return switch (kind) {
            case REAP -> Mth.clamp(out, REAP_LEAST - SWEEP_HALF, REAP_MOST - SWEEP_HALF);
            case SWAT -> SWAT_OUT - SWEEP_HALF;
            default -> out;
        };
    }

    /** How far to each side of straight ahead the arc goes (radians): to the plaza's edge. */
    private double sweepReach() {
        double r = arcRadius(), d = -DepthsShape.LAIR_Z, edge = BOUND + 1;
        if (kind.lies()) {
            r = Math.min(r, Math.sqrt(d * d - edge * edge));  // where the plaza is widest, seen from there, if the leg reaches as far
        }
        return Math.max(Math.acos(Mth.clamp((r * r + d * d - edge * edge) / (2 * r * d), -1, 1)), 9 / r);
    }

    /** Where on the arc the foot is: at its beginning until it lands, then on its way to the other end. */
    private double sweptTo(double t) {
        return sweepReach() * (limb == 0 ? 1 : -1) * (1 - 2 * Mth.clamp((t - lands()) / sweepTicks(), 0, 1));
    }

    /** Whether someone there can be reached with the leg on the ground. */
    public static boolean canReap(double x, double z) {
        return Math.hypot(x, z - DepthsShape.LAIR_Z) < REAP_MOST - 3;
    }

    private int sweepTicks() {
        return kind == Kind.SWAT ? SWAT_SWING : Mth.clamp((int) Math.round(2 * sweepReach() * arcRadius() / 3.2), 8, 26);
    }

    private Vec3 onArc(double angle) {
        double r = arcRadius();
        return new Vec3(Math.sin(angle) * r, 0, DepthsShape.LAIR_Z + Math.cos(angle) * r);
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
            return out >= inner && out <= outer && (round() || angle >= from && angle <= to);
        }
    }

    /** The ground it will hit (not the rocks', nor the rows of earth, nor the claw's line: see {@link #rocks}, {@link #rows} and {@link #grab}). */
    public Zone zone() {
        return switch (kind) {
            case STOMP -> Zone.circle(x, z, STOMP_RADIUS);
            case SWEEP -> new Zone(0, DepthsShape.LAIR_Z, arcRadius() - SWEEP_HALF, arcRadius() + SWEEP_HALF, -sweepReach(), sweepReach());
            case REAP, SWAT -> new Zone(0, DepthsShape.LAIR_Z, LEG_FROM, arcRadius() + SWEEP_HALF, -sweepReach(), sweepReach());
            case QUAKE -> Zone.circle(quakeAt().x, quakeAt().z, STOMP_RADIUS);
            case DEBRIS, CATCH -> null;
        };
    }

    /** Whether the swinging foot goes over someone there within the tick that ends at {@code t}. */
    public boolean swungOver(double t, double px, double pz) {
        Zone zone = zone();
        if (zone == null || !zone.has(px, pz) || t <= lands() || t > struck()) {
            return false;
        }
        double length = struck() - lands(), reach = zone.to * (limb == 0 ? 1 : -1), angle = Math.atan2(px - zone.x, pz - zone.z);
        // When the foot passes, from 0 to 1; the last tick takes the rest.
        double passes = Mth.clamp((1 - angle / reach) / 2, 0, 1) * length + lands();
        return passes <= t && (passes > t - 1 || t - 1 <= lands());
    }

    /** The line the claw darts along: from beside the target to a little past it. */
    public Row grab() {
        double side = limb == 0 ? 1 : -1;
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

    /** Where the foot comes down to raise the rows. */
    private Vec3 quakeAt() {
        return new Vec3(limb == 0 ? 7 : -7, 0, MOUTH_Z + 11);
    }

    /** The rows, the middle one toward the target, each as far as the player can go. */
    public List<Row> rows() {
        if (kind != Kind.QUAKE) {
            return List.of();
        }
        Vec3 from = quakeAt();
        double toward = Math.atan2(x - from.x, z - from.z), edge = BOUND + 2;
        List<Row> rows = new ArrayList<>(ROWS);
        for (int i = 0; i < ROWS; i++) {
            double angle = toward + (i - ROWS / 2) * ROW_ANGLE, dx = Math.sin(angle), dz = Math.cos(angle), b = from.x * dx + from.z * dz;
            double length = -b + Math.sqrt(Math.max(0, b * b - from.x * from.x - from.z * from.z + edge * edge));
            if (length > ROW_FROM + 4) {
                rows.add(new Row(from.x, from.z, dx, dz, length));
            }
        }
        return rows;
    }

    /** How far along the rows the earth is breaking out at {@code t}. */
    public double rowsAt(double t) {
        return ROW_FROM + Math.max(0, t - lands()) * ROW_SPEED;
    }

    /** Whether earth breaks out under someone there within the tick that ends at {@code t}, or has only just. */
    public boolean raised(double t, double px, double pz) {
        if (t <= lands()) {
            return false;
        }
        double now = rowsAt(t);
        for (Row row : rows()) {
            double along = row.along(px, pz);
            if (Math.abs(row.aside(px, pz)) < ROW_HALF && along > now - 2 * ROW_SPEED && along <= now && along >= ROW_FROM && along <= row.length) {
                return true;
            }
        }
        return false;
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
        for (int i = 0; i < ROCKS; i++) {
            // The first at the target, the others scattered round it.
            double angle = (i + random.nextDouble() * 0.7) / (ROCKS - 1) * 2 * Math.PI, out = i == 0 ? 0 : 5 + random.nextDouble() * 10;
            Vec3 end = new Vec3(x + Math.sin(angle) * out, 0, z + Math.cos(angle) * out);
            double far = Math.hypot(end.x, end.z);
            if (far > BOUND - 1) {
                end = end.scale((BOUND - 1) / far);
            }
            int leaves = lands() + i * ROCK_EVERY;
            // Out of the ground before the cave, into an arch before its mouth.
            double across = 2.0 * i / (ROCKS - 1) - 1;
            Vec3 ground = new Vec3(across * 19 + random.nextDouble() * 4 - 2, -1.5, MOUTH_Z + 15 + random.nextDouble() * 8);
            Vec3 start = new Vec3(across * 15, 18 - 8 * across * across, MOUTH_Z + 8);
            rocks.add(new Rock(ground, start, end, i, leaves, leaves + ROCK_FLIGHT));
        }
        return rocks;
    }
}
