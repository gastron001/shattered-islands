package com.example.shatteredislands.world;

import com.example.shatteredislands.sunstone.SunstoneFocusBlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The shape of a magic link: a curve from one island's underside to the other's that bows out
 * sideways and hangs down, and slowly sways, so it never runs straight. It starts at the bottom
 * face of the rock block below each end's anchor. Shared by the drawing and the sparks.
 */
public final class MagicStream {
    private MagicStream() {}

    /** The point at t (0 at the focus, 1 at the other end), in world coordinates, at this time (ticks). */
    public static Vec3 point(SunstoneFocusBlockEntity focus, double t, float time) {
        return point(focus.getBlockPos(), focus.getBlockPos().offset(focus.target()), focus.seed(), t, time);
    }

    /** The same for a link between two ends given as block positions (see MagicLinks). */
    public static Vec3 point(net.minecraft.core.BlockPos from, net.minecraft.core.BlockPos to, long seed, double t, float time) {
        // The ends sit one block up inside the rock: start and end at the underside below them.
        Vec3 start = Vec3.atCenterOf(from).add(0, -1.5, 0);
        Vec3 end = Vec3.atCenterOf(to).add(0, -1.5, 0);
        Vec3 along = end.subtract(start);
        double length = along.length();
        Vec3 dir = along.scale(1 / length);
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        double phaseA = (seed & 0xFFFF) / 65535.0 * Math.PI * 2;
        double phaseB = (seed >>> 16 & 0xFFFF) / 65535.0 * Math.PI * 2;
        double bow = length * (0.18 + 0.12 * ((seed >>> 32 & 0xFF) / 255.0));
        double s = Math.sin(Math.PI * t);
        // A broad bow to one side, hanging down (clear of the rock above), plus a wave that
        // travels along it over time.
        double sideways = bow * s * Math.cos(phaseA) + 0.9 * s * Math.sin(t * Math.PI * 3 + time * 0.05 + phaseB);
        double sag = bow * (0.5 + 0.4 * Math.abs(Math.sin(phaseA))) * s;
        double wave = 0.7 * s * Math.cos(t * Math.PI * 2.5 - time * 0.04 + phaseA);
        return start.add(along.scale(t)).add(side.scale(sideways)).add(0, -sag + wave, 0);
    }
}
