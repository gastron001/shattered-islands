package com.example.shatteredislands.world.depths;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The magnetic manipulator in the player's hands, in the third phase: held on, it catches the small debris in a ball
 * of space before them; let go, it sends that off in an arc, the way they look. It cannot hold for long: its charge runs out, and what
 * it held drops; and it needs time to charge again: sending takes all the charge that is left. Both the server (ColossusHunt),
 * which decides, and the client (client/depths/HuntView), which shows it, keep one.
 */
public final class Manipulator {
    /** For how long it holds, fully charged; what it must have to start; the wait after sending, and after anything else. */
    public static final int CHARGE = 60, LEAST = 18, WAIT_SENT = 10, WAIT = 6;
    /** How much it holds; the ball it catches in: how far before the eyes its middle is, and its radius. */
    public static final int HOLDS = 3;
    public static final double AHEAD = 4, FIELD = 6;

    /** How fast what it sends flies (blocks a tick), and how that falls: it goes in an arc. For how long at most. */
    public static final double SPEED = 5.5, FALL = 0.09;
    public static final int FLIES = 110;
    /** How near the middle of the colossus' ball it must come to reach it. */
    public static final double REACHES = ColossusFight.SHELL + 5;

    private boolean on, spent;
    private int charge = CHARGE, wait;

    public boolean on() {
        return on;
    }

    /** Run down to nothing: it must charge all the way up before it can be used again. */
    public boolean spent() {
        return spent;
    }

    public int charge() {
        return charge;
    }

    public int waiting() {
        return wait;
    }

    /** As the server says it is. */
    public void set(boolean on, boolean spent, int charge, int wait) {
        this.on = on;
        this.spent = spent;
        this.charge = charge;
        this.wait = wait;
    }

    public boolean ready() {
        return !on && !spent && wait <= 0 && charge >= LEAST;
    }

    /** @return whether it is on now, not having been */
    boolean start() {
        if (!ready()) {
            return false;
        }
        on = true;
        return true;
    }

    /** Let go: what it held is hurled off with all the power it has left. */
    void stop(boolean sent) {
        on = false;
        charge = sent ? 0 : charge;
        wait = sent ? WAIT_SENT : WAIT;
    }

    /** @return whether it has just run out */
    public boolean tick() {
        if (on) {
            if (--charge > 0) {
                return false;
            }
            charge = 0;
            on = false;
            spent = true;
            wait = WAIT;
            return true;
        }
        if (wait > 0) {
            wait--;
        } else if (charge < CHARGE && ++charge == CHARGE) {
            spent = false;
        }
        return false;
    }

    /** Where what is sent sets out from. */
    public static Vec3 leaves(Vec3 eyes, Vec3 look) {
        return eyes.add(look.scale(1.5)).add(0, -0.45, 0);
    }

    /** Where it is {@code t} ticks later. */
    public static Vec3 flown(Vec3 from, Vec3 look, double t) {
        return from.add(look.scale(SPEED * t)).add(0, -FALL / 2 * t * t, 0);
    }

    /** Where it runs into something of the city on its way from one point to another (in the world), or null. */
    public static Vec3 stopped(Player player, Vec3 from, Vec3 to) {
        BlockHitResult hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
    }

    /** How near something gets to {@code at} on its way from one point to another. */
    public static double near(Vec3 at, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from);
        double s = way.lengthSqr() < 1e-6 ? 0 : Mth.clamp(at.subtract(from).dot(way) / way.lengthSqr(), 0, 1);
        return at.distanceTo(from.add(way.scale(s)));
    }

    /** Whether something there is in the field of who looks that way from there. */
    public static boolean reaches(Vec3 eyes, Vec3 look, Vec3 at) {
        return at.distanceToSqr(eyes.add(look.scale(AHEAD))) < FIELD * FIELD;
    }
}
