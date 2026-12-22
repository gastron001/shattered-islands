package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.world.depths.ColossusStrike.Stance;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Where the colossus is in the third phase, far out in the city in the fog: on its way round the arena of the second
 * phase from one place to another (or standing, with no {@code ticks} to go), in the open or hidden.
 *
 * @param angle,out     where it sets out from: the way from the arena's middle (as a Zone measures angles) and how far
 * @param toAngle,toOut where to
 * @param hidden        its lights are out: it neither strikes nor can be hit
 */
public record HuntPlace(float angle, float out, float toAngle, float toOut, int ticks, boolean hidden) {
    /** How far out it goes, and how far round to either side (radians): not into the cliff. */
    public static final float LEAST = 118, MOST = 134, ROUND = (float) Math.toRadians(88);
    /** How fast it walks (blocks a tick), how long its lights take to go out or come on, and how high its ball's middle is. */
    private static final double WALK = 0.95, STEP = 15;
    public static final int DIMS = 16;
    public static final double BALL = ColossusFight.BALL;
    /** How high over the ground it stands, on the rubble. */
    static final double LIFT = 4;
    /** Where it is first: seen through a gap in the ruins from where the manipulator lies. */
    public static final HuntPlace FIRST = stand((float) Math.toRadians(6), 120);

    public static final StreamCodec<ByteBuf, HuntPlace> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, HuntPlace::angle,
            ByteBufCodecs.FLOAT, HuntPlace::out, ByteBufCodecs.FLOAT, HuntPlace::toAngle, ByteBufCodecs.FLOAT, HuntPlace::toOut,
            ByteBufCodecs.VAR_INT, HuntPlace::ticks, ByteBufCodecs.BOOL, HuntPlace::hidden, HuntPlace::new);

    public static HuntPlace stand(float angle, float out) {
        return new HuntPlace(angle, out, angle, out, 0, false);
    }

    /** Walking there from here, as long as it takes. */
    HuntPlace walk(float angle, float out) {
        double way = Math.abs(angle - toAngle) * (out + toOut) / 2 + Math.abs(out - toOut);
        return new HuntPlace(toAngle, toOut, angle, out, (int) Math.max(30, way / WALK), false);
    }

    /** Gone into the fog from here, to come out of it there. */
    HuntPlace hide(float angle, float out, int ticks) {
        return new HuntPlace(toAngle, toOut, angle, out, ticks, true);
    }

    /** Standing where it was going. */
    public HuntPlace there() {
        return stand(toAngle, toOut);
    }

    private double gone(double t) {
        return ticks == 0 ? 1 : ColossusStrike.smooth(t / ticks);
    }

    private Stance on(double s) {
        double a = Mth.lerp(s, angle, toAngle), r = Mth.lerp(s, out, toOut);
        Vec3 middle = ColossusStrike.arenaMiddle(true);
        // Facing the arena's middle.
        return Stance.standing(middle.x + Math.sin(a) * r, middle.z + Math.cos(a) * r, Math.PI - a);
    }

    /** Where it stands after {@code t} ticks, facing the arena. */
    public Stance stance(double t) {
        return on(gone(t));
    }

    public Vec3 at(double t) {
        return stance(t).at().add(0, LIFT, 0);
    }

    /** The middle of its ball: what is aimed at. */
    public Vec3 ball(double t) {
        return at(t).add(0, BALL, 0);
    }

    private int steps() {
        double way = Math.abs(toAngle - angle) * (out + toOut) / 2 + Math.abs(out - toOut);
        return ticks == 0 || hidden ? 0 : Math.max(1, (int) Math.round(way / STEP));
    }

    /** Which step a leg is on, two legs moving at a time, crosswise. */
    private double step(int leg, double t) {
        int steps = steps();
        double on = gone(t) * (steps + 0.5) - (leg == 0 || leg == 3 ? 0 : 0.5), whole = Math.floor(on);
        return Mth.clamp(whole + ColossusStrike.smooth((on - whole) * 2), 0, steps);
    }

    /** Where a leg's foot is: standing still while it is on the ground, though the body goes on. */
    public Vec3 foot(int leg, double t) {
        int steps = steps();
        if (steps == 0) {
            return stance(t).foot(leg).add(0, LIFT, 0);
        }
        double step = step(leg, t), lifted = step - Math.floor(step);
        return on(step / steps).foot(leg).add(0, LIFT + 6 * Math.sin(lifted * Math.PI), 0);
    }

    /** Whether a foot comes down within the tick that ends at {@code t}. */
    public boolean treads(int leg, int t) {
        double now = step(leg, t);
        return steps() > 0 && now > 0 && now == Math.floor(now) && step(leg, t - 1) < now;
    }

    /** How bright its lights are, 0 out to 1. */
    public double lit(double t) {
        return !hidden ? 1 : Math.max(1 - ColossusStrike.smooth(t / DIMS), ColossusStrike.smooth((t - ticks + DIMS) / DIMS));
    }
}
