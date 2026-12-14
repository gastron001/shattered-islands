package com.example.shatteredislands.world.depths;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How the second phase of the fight begins: the colossus comes out of its cave. One front leg steps out of
 * the dark and its body follows a little, then the other leg, then most of its body, until it stands in the
 * cave's mouth; then it crouches and leaps out over the plaza, far into the ruins beyond, turning round in the air
 * to face the cave. Where it lands a cloud of dust and ash goes up that hides everything, and the city round it is
 * flattened (DepthsShape#flattened), the second phase's arena; as the dust settles it roars. Everything follows from
 * the ticks since it began, so the server (ColossusFight) and the client (client/depths/ColossusFightView, which
 * shows it as a cutscene) agree.
 *
 * <p>Places are relative to the arena's middle, as in ColossusStrike: the colossus' own (its feet's level,
 * under the middle of its ball) and the ground its front feet stand on.
 */
public final class ColossusRise {
    /** Ticks from the end of the first phase to the rise: the colossus has its say first (client/depths/ColossusHud#SPOKEN). */
    public static final int AFTER_OVER = 310;
    /** The left foot is out; the body has followed; the right foot is out; most of the body is out; it has crouched. */
    private static final int STIR = 30, STEP_ONE = 70, SHIFT_ONE = 96, STEP_TWO = 136, SHIFT_TWO = 186, CROUCH = 204;
    /** It comes down in the ruins; it roars, until; and it is all over, the player free again. */
    public static final int LANDS = 248, ROAR = 350, ROAR_ENDS = 412, LENGTH = 440;
    /**
     * The dust where it lands: it has hidden everything; the city under it is flattened (the server begins then, and
     * places blocks a few at a time); it begins to thin; it is gone.
     */
    public static final int DUST_FULL = LANDS + 10, FLATTENS = LANDS + 12, DUST_THINS = LANDS + 92, DUST_GONE = LANDS + 165;
    /** Where it lands (from the arena's middle). */
    public static final Vec3 LANDING = new Vec3(0, 0, DepthsShape.SECOND_Z);
    /** Where the player watches it from, facing the cave. */
    public static final Vec3 VIEW = new Vec3(0, 0, 6);
    /** Whoever is nearer where it lands than this, when it does, is thrown off. */
    public static final double CRUSH = 12;
    /** How far its body comes after the first step, and when it stands in the cave's mouth; how high it leaps. */
    private static final double FIRST_Z = -66, OUT_Z = -50, PEAK = 32, CROUCH_DEPTH = 0.9;
    /**
     * Where the front feet stand as the model was built (client/boss/RelicColossusModel: 292 model pixels out,
     * 119 and -122 degrees round), from the colossus: where they are when nothing else puts them.
     */
    public static final Vec3[] BUILT = {new Vec3(15.96, 0, 8.85), new Vec3(-15.48, 0, 9.67)};

    private ColossusRise() {}

    /** Ticks at which the feet come down, the body grinds forward, it leaps: for the sounds. */
    public static final int[] PLANTS = {STEP_ONE, STEP_TWO};
    public static final int[] GRINDS = {STEP_ONE + 2, STEP_TWO + 2};
    public static final int LEAPS = CROUCH;

    /** Where the colossus is after {@code t} ticks. */
    public static Vec3 body(double t) {
        double z, y = 0;
        if (t < STEP_ONE) {
            z = DepthsShape.LAIR_Z;
        } else if (t < SHIFT_ONE) {
            z = Mth.lerp(smooth((t - STEP_ONE) / (SHIFT_ONE - STEP_ONE)), DepthsShape.LAIR_Z, FIRST_Z);
        } else if (t < STEP_TWO) {
            z = FIRST_Z;
        } else if (t < SHIFT_TWO) {
            z = Mth.lerp(smooth((t - STEP_TWO) / (SHIFT_TWO - STEP_TWO)), FIRST_Z, OUT_Z);
        } else if (t < CROUCH) {
            z = OUT_Z;
            y = -CROUCH_DEPTH * smooth((t - SHIFT_TWO) / (CROUCH - SHIFT_TWO));
        } else if (t < LANDS) {
            double s = (t - CROUCH) / (LANDS - CROUCH);
            z = Mth.lerp(s, OUT_Z, LANDING.z);
            y = PEAK * 4 * s * (1 - s) - CROUCH_DEPTH * (1 - smooth(s * 4));
        } else {
            z = LANDING.z;
            // It sinks into its legs as it lands, and rises again.
            double after = t - LANDS;
            y = -1.4 * Math.sin(Math.min(1, after / 16) * Math.PI) * (after < 16 ? 1 : 0);
        }
        // Trembling as it roars.
        double x = t > ROAR && t < ROAR_ENDS ? 0.07 * Math.sin(t * 3.1) : 0;
        return new Vec3(x, y, z);
    }

    /** Its yaw (radians, as an entity's) after {@code t} ticks: it turns round in the air, to land facing the cave. */
    public static double yaw(double t) {
        return Math.PI * smooth((t - CROUCH - 6) / (LANDS - CROUCH - 12));
    }

    /** Where a front foot stands after {@code t} ticks (limb 0 the left one, toward +x). */
    public static Vec3 foot(int limb, double t) {
        Vec3 built = BUILT[limb], home = built.add(0, 0, DepthsShape.LAIR_Z), out = built.add(0, 0, OUT_Z);
        int from = limb == 0 ? STIR : SHIFT_ONE, to = limb == 0 ? STEP_ONE : STEP_TWO;
        if (t < from) {
            return home;
        }
        if (t < to) {
            // Lifted high out of the dark, and slammed down out of the cave.
            double s = (t - from) / (to - from), on = smooth(s * 1.15);
            return home.lerp(out, on).add(0, 9 * Math.sin(Math.min(1, s * 1.1) * Math.PI), 0);
        }
        if (t < CROUCH) {
            return out;
        }
        // In the air and from then on, where they are as built, drawn up a little in the leap.
        // (On the ground while it crouches, and while it sinks into its legs after landing.)
        double s = Mth.clamp((t - CROUCH) / (LANDS - CROUCH), 0, 1);
        Vec3 body = body(t);
        return ColossusStrike.Stance.standing(body.x, body.z, yaw(t)).world(built.x, Math.max(0, body.y) + 2.5 * Math.sin(s * Math.PI), built.z);
    }

    static double smooth(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
