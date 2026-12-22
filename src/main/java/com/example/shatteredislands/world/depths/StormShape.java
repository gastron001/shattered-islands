package com.example.shatteredislands.world.depths;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The magnetic storm of the fourth phase, as both sides know it (ColossusStorm, client/depths/StormView): a whirl of
 * rubble that stands where the colossus stood as it was beaten in the third, out in the city, and reaches up through
 * the fog. What is left of the colossus hangs in its eye, just over the fog, its ball opened into two halves: the lower
 * a bowl with a deck in it, the upper held over that, between them its core, and three power nodes round that.
 *
 * <p>Up to there lead the {@link #pads}, pieces of rubble that hang in the storm in a spiral, close enough to jump from
 * one to the next; from some of them the storm lifts whoever stands there on to the next stretch ({@link Pad#lift}).
 * Some are small, and some give way once stepped on, and are back a little later ({@link Pad#falls}). What carries the
 * player are barriers (always in the same places, so that they can always be taken away again); the rubble is only
 * drawn. All of it counts from the arena's middle, as in a ColossusFight.
 *
 * <p>Once the core is taken all of it comes down again, there, and stays lying: {@link #BOWL} and {@link #DOME}.
 */
public final class StormShape {
    /** How high the core hangs: a little over the fog. The deck's top. */
    public static final double CORE_Y = 174;
    public static final int DECK = 167;
    /** The radius of the shell (blocks), and how high the lower half of it reaches; how far the upper is lifted off that. */
    public static final double SHELL = 12, OPENED = 9;
    private static final int RIM = 171;

    // The storm's clock, in ticks: the wreck rises; the storm does; it tears the manipulator out of the player's hands; that opens it.
    public static final int COMES = 30, RISES = 70, PULLS = 210, OPENS = 250;
    /** How long the colossus takes to destroy itself, from when the storm is open. */
    public static final int LENGTH = 5 * 60 * 20;

    // What happens if it does, in ticks since: it bursts; time stands still; the server seems to break down; it runs back; the third phase again.
    public static final int BURSTS = 60, STOPS = 128, WORDS = 150, BACKWARD = 310, AGAIN = 350;
    public static final int VIEW_HALF = 2;
    /** And if it does not, in ticks since the core was taken: the storm lets go; since then: both halves are down; the player is back on their feet. */
    public static final int LETS_GO = 46, DOWN = 112, FALLEN = 268;

    public static final int NODES = 3;
    private static final double NODE_OUT = 7;
    /** How far round the storm's middle the city is torn away, and half as wide as the way there from the arena. */
    static final int TORN = 29, WAY = 8;

    /** A piece of rubble that gives way: how long it holds once stepped on, and when it is back. */
    public static final int SHAKES = 16, BACK = 76;

    /**
     * A piece of rubble, so many blocks wide: the block in its middle (or, two wide, the one before that); whether it
     * gives way; and how high over it the storm lifts whoever stands on it, or 0.
     */
    public record Pad(int x, int y, int z, int size, boolean falls, int lift) {
        /** The first and the last of its blocks from x, and from z. */
        public int from() {
            return size == 3 ? -1 : 0;
        }

        public int to() {
            return size == 1 ? 0 : 1;
        }

        /** Where one stands on it. */
        public Vec3 top() {
            double off = (from() + to()) / 2.0;
            return new Vec3(x + off, y + 1, z + off);
        }

        /** Whether someone there stands on it. */
        boolean under(Vec3 at) {
            Vec3 top = top();
            double half = size / 2.0 + 0.32;
            return Math.abs(at.y - top.y) < 0.3 && Math.abs(at.x - top.x) < half && Math.abs(at.z - top.z) < half;
        }

        /** How far it is from one's edge to the other's, along the ground. */
        double gap(Pad other) {
            Vec3 off = top().subtract(other.top());
            double wide = (size + other.size) / 2.0;
            return Math.hypot(Math.max(0, Math.abs(off.x) - wide), Math.max(0, Math.abs(off.z) - wide));
        }
    }

    /**
     * The stretches of the way up, each from where the storm sets one down to where it lifts one again: W a piece three
     * blocks wide, M two, S one; the small letters give way. How far apart they are, from edge to edge, in each.
     */
    private static final String[] STRETCHES = {"WWMWMMW", "MSMSMSW", "WwwmwmW", "MSSMSSW", "WmsmwsW", "MSsSmsW", "MsSmSsW"};
    private static final double[] GAPS = {1.6, 1.9, 1.9, 2.2, 2.0, 2.3, 2.3};
    /** How many there are in a stretch. */
    public static final int EACH = 7;

    /** The place on the ground under its middle: whole blocks. */
    public final int x, z;
    public final Vec3 core;
    /** The way from the storm to the middle of the arena, along the ground, 1 long; and as an angle (as a Zone measures them). */
    public final Vec3 inward;
    public final double toArena;
    /** Where the end is watched from, if it comes to that: the top of a piece of rubble far off from it. */
    public final Vec3 view;
    public final List<Pad> pads;
    /** The way round from the core to where the last of them is. */
    public final double comesIn;

    public StormShape(int x, int z) {
        this.x = x;
        this.z = z;
        core = new Vec3(x, CORE_Y, z);
        inward = new Vec3(-x, 0, DepthsShape.SECOND_Z - z).normalize();
        toArena = Math.atan2(inward.x, inward.z);
        Vec3 far = core.add(inward.scale(70));
        view = new Vec3(Math.round(far.x), 224, Math.round(far.z));
        pads = climb();
        Pad last = pads.getLast();
        comesIn = Math.atan2(last.top().x - x, last.top().z - z);
    }

    /** The storm over a colossus that stands there. */
    static StormShape at(HuntPlace place) {
        Vec3 at = place.at(0);
        return new StormShape((int) Math.round(at.x), (int) Math.round(at.z));
    }

    public boolean isAt(int x, int z) {
        return this.x == x && this.z == z;
    }

    private List<Pad> climb() {
        List<Pad> pads = new ArrayList<>();
        int y = 0;
        // They begin on the side of the arena.
        double angle = toArena;
        for (int stretch = 0; stretch < STRETCHES.length; stretch++) {
            for (int i = 0; i < EACH; i++) {
                char kind = STRETCHES[stretch].charAt(i);
                int size = switch (Character.toUpperCase(kind)) {
                    case 'W' -> 3;
                    case 'M' -> 2;
                    default -> 1;
                };
                int lift = i < EACH - 1 || stretch == STRETCHES.length - 1 ? 0 : stretch < 2 ? 22 : 21;
                double out = 10 + 5.5 * y / (RIM - 1);
                Pad before = pads.isEmpty() ? null : pads.getLast();
                // Just set down by the storm, never far.
                double gap = i == 0 ? 1.4 : GAPS[stretch];
                if (before != null) {
                    angle += (before.size + size) / 2.0 / out + gap / out;
                }
                Pad best = null;
                double least = 1e9;
                int cx = (int) Math.round(x + Math.sin(angle) * out), cz = (int) Math.round(z + Math.cos(angle) * out);
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        // Whole blocks: the one where the gap is nearest what it should be.
                        Pad pad = new Pad(cx + dx, y, cz + dz, size, Character.isLowerCase(kind), lift);
                        double off = before == null ? 0 : Math.abs(before.gap(pad) - gap), round = Math.hypot(pad.top().x - x, pad.top().z - z) - out;
                        double cost = 2 * off + 0.5 * Math.abs(round) + 0.4 * Math.hypot(dx, dz);
                        if (cost < least) {
                            least = cost;
                            best = pad;
                        }
                    }
                }
                pads.add(best);
                angle = Math.atan2(best.top().x - x, best.top().z - z);
                y += lift > 0 ? lift : 1;
            }
        }
        return List.copyOf(pads);
    }

    /** The places of a piece of rubble's barriers. */
    static List<BlockPos> blocks(BlockPos middle, Pad pad) {
        List<BlockPos> blocks = new ArrayList<>();
        for (int dx = pad.from(); dx <= pad.to(); dx++) {
            for (int dz = pad.from(); dz <= pad.to(); dz++) {
                blocks.add(middle.offset(pad.x() + dx, pad.y(), pad.z() + dz));
            }
        }
        return blocks;
    }

    /** Every place a barrier stands in while the storm does. */
    public List<BlockPos> blocks(BlockPos middle) {
        List<BlockPos> blocks = new ArrayList<>();
        pads.forEach(pad -> blocks.addAll(blocks(middle, pad)));
        int reach = (int) SHELL + 3;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double out = Math.hypot(dx, dz);
                if (out <= 11) {
                    blocks.add(middle.offset(x + dx, DECK - 1, z + dz));
                }
                for (int y = DECK; y < RIM; y++) {
                    double high = CORE_Y - y - 0.5, wall = Math.sqrt(SHELL * SHELL - high * high);
                    if (out >= wall && out < wall + 1.6) {
                        blocks.add(middle.offset(x + dx, y, z + dz));
                    }
                }
            }
        }
        for (int dx = -VIEW_HALF; dx <= VIEW_HALF; dx++) {
            for (int dz = -VIEW_HALF; dz <= VIEW_HALF; dz++) {
                blocks.add(middle.offset((int) view.x + dx, (int) view.y - 1, (int) view.z + dz));
            }
        }
        return blocks;
    }

    /** How far from its middle the storm's wall is, up there. */
    public static double wall(double y) {
        return 21 + 3 * Math.sin(y * 0.05) + 9 * ColossusStrike.smooth((y - 120) / 50);
    }

    /** The middle of a power node. */
    public Vec3 node(int node) {
        double angle = comesIn + Math.PI / NODES + node * 2 * Math.PI / NODES;
        return new Vec3(x + Math.sin(angle) * NODE_OUT, DECK + 1.3, z + Math.cos(angle) * NODE_OUT);
    }

    /** Where the core comes to lie once all nodes are broken, after that many ticks. */
    public static final int SINKS = 50;

    public Vec3 core(double sunk) {
        return core.add(0, (DECK + 1.2 - CORE_Y) * ColossusStrike.smooth(sunk / SINKS), 0);
    }

    // ---- Where one may go ----

    /**
     * How far past where anyone may go on the ground x, z is (below 0 inside): round the arena's middle, round the
     * storm's, and on the way torn through the city between them.
     */
    public double past(double x, double z) {
        return Math.min(Math.hypot(x, z - DepthsShape.SECOND_Z) - DepthsShape.SECOND_BOUND,
                Math.min(Math.hypot(x - this.x, z - this.z) - (TORN - 3), Math.hypot(x - onWay(x, z).x, z - onWay(x, z).z) - (WAY - 1)));
    }

    /** The place on the line from the arena's middle to the storm's nearest to there. */
    public Vec3 onWay(double x, double z) {
        double length = Math.hypot(this.x, this.z - DepthsShape.SECOND_Z);
        double on = Math.clamp((x - this.x) * inward.x + (z - this.z) * inward.z, 0, length);
        return new Vec3(this.x + inward.x * on, 0, this.z + inward.z * on);
    }

    /** Whether the storm has torn the city away there: DepthsShape#torn. */
    boolean tears(int x, int z) {
        if (Math.hypot(x, z - DepthsShape.SECOND_Z) < DepthsShape.SECOND_BOUND) {
            return false;
        }
        Vec3 way = onWay(x, z);
        return Math.hypot(x - this.x, z - this.z) <= TORN || Math.hypot(x - way.x, z - way.z) <= WAY;
    }

    // ---- What is left on the ground ----

    /** A half of the shell as it comes to lie: its ball's middle, from the place under the storm's; how it is turned, then leant (radians). */
    public record Half(Vec3 at, double yaw, double lean, boolean upper) {
        public Quaternionf turned() {
            return new Quaternionf().rotateY((float) yaw).rotateX((float) lean);
        }
    }

    /** The lower half, sunk in the ground, leant toward the arena so that one sees into it; and the upper, on its edge beside it. */
    public Half bowl() {
        return new Half(across(-10, 0).add(0, 7.5, 0), toArena, Math.toRadians(24), false);
    }

    public Half dome() {
        return new Half(across(13, -3).add(0, 7, 0), toArena + Math.PI - 0.35, Math.toRadians(62), true);
    }

    /** From the place under the storm: so far to the side as seen from the arena, and toward that. */
    private Vec3 across(double side, double toward) {
        return new Vec3(x + inward.z * side + inward.x * toward, 0, z - inward.x * side + inward.z * toward);
    }

    /** Where its core once sat, in the lower half as that lies there now. */
    public Vec3 socket() {
        Half bowl = bowl();
        Vector3f off = bowl.turned().transform(new Vector3f(0, (float) (DECK + 1.6 - CORE_Y), 0));
        return bowl.at.add(off.x, off.y, off.z);
    }

    /** Where the player gets back on their feet, before it. */
    public Vec3 stands() {
        return across(0, 21);
    }

    /** The places of the barriers in what lies there: those that are within the shell or the deck as they lie. */
    public List<BlockPos> remains(BlockPos middle) {
        List<BlockPos> blocks = new ArrayList<>();
        int reach = TORN + 2;
        for (Half half : List.of(bowl(), dome())) {
            Quaternionf back = half.turned().conjugate();
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    for (int y = 0; y < 22; y++) {
                        Vector3f off = back.transform(new Vector3f((float) (x + dx - half.at.x), (float) (y + 0.5 - half.at.y), (float) (z + dz - half.at.z)));
                        double out = off.length(), high = half.upper ? off.y : -off.y;
                        boolean shell = Math.abs(out - SHELL) < 0.75 && high > CORE_Y - RIM;
                        boolean deck = !half.upper && Math.abs(high - (CORE_Y - DECK) - 0.4) < 0.75 && Math.hypot(off.x, off.z) < 10;
                        if (shell || deck) {
                            blocks.add(middle.offset(x + dx, y, z + dz));
                        }
                    }
                }
            }
        }
        return blocks;
    }

    // ---- The beams out of the core ----

    /** How long a sweep of them takes; how long they only show where they will be; and when they go out. */
    private static final int SWEEP = 120, WARNS = 30, ENDS = 112;

    /** One of the beams, from the core to there: {@code strong} below 1 while it only shows. */
    public record Beam(Vec3 to, float strong) {
        public boolean burns() {
            return strong >= 1;
        }
    }

    /**
     * The beams onto the deck at that time of the storm's clock: more of them, and faster, the more nodes are broken.
     * They go round, one sweep the one way, the next the other: those that reach as far as the shell, and, against
     * them, those that fall short of the nodes. (Those that go up and out hurt nobody: {@link #rays}.)
     */
    public List<Beam> beams(double time, int broken) {
        double t = time - OPENS;
        if (t < 0) {
            return List.of();
        }
        int sweep = (int) (t / SWEEP);
        t -= sweep * SWEEP;
        if (t > ENDS) {
            return List.of();
        }
        List<Beam> beams = new ArrayList<>();
        float strong = t < WARNS ? (float) (0.1 + 0.25 * t / WARNS) : 1;
        double going = (sweep % 2 == 0 ? 1 : -1) * Math.max(0, t - WARNS);
        ring(beams, 4 + broken, 9.6, sweep * 1.7 + going * (0.017 + 0.003 * broken), strong);
        ring(beams, 3 + broken, 4.6, sweep * 2.3 + 0.5 - going * (0.026 + 0.004 * broken), strong);
        return beams;
    }

    private void ring(List<Beam> beams, int count, double out, double turned, float strong) {
        for (int i = 0; i < count; i++) {
            double angle = turned + i * 2 * Math.PI / count;
            beams.add(new Beam(new Vec3(x + Math.sin(angle) * out, DECK, z + Math.cos(angle) * out), strong));
        }
    }

    /** How many beams the core gives off up and out, between its two halves, into the storm. */
    public static final int RAYS = 26;

    /** Where the {@code i}th of those ends at that time, always higher than anyone stands, and how bright it is; it goes out and is back elsewhere. */
    public Beam ray(int i, double time) {
        double length = 34 + i * 7 % 23, on = (time + i * 37) / length;
        int turn = (int) Math.floor(on);
        double s = on - turn;
        int pick = Math.floorMod((turn * 31 + i * 101) * 7919, 1000);
        double angle = pick * 0.00628 + i * 2.4 + s * (i % 2 == 0 ? 0.5 : -0.5), up = Math.toRadians(2 + pick % 31);
        double far = 20 + pick % 17;
        Vec3 to = core.add(Math.sin(angle) * Math.cos(up) * far, Math.sin(up) * far, Math.cos(angle) * Math.cos(up) * far);
        return new Beam(to, (float) Math.sin(s * Math.PI));
    }

    /** How near a beam comes to someone standing there. */
    double off(Beam beam, Vec3 at) {
        Vec3 way = beam.to().subtract(core);
        double least = 100;
        for (double up = 0.3; up < 1.8; up += 0.6) {
            Vec3 to = at.add(0, up, 0).subtract(core);
            double on = Math.clamp(to.dot(way) / way.lengthSqr(), 0, 1);
            least = Math.min(least, to.subtract(way.scale(on)).length());
        }
        return least;
    }
}
