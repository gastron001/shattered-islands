package com.example.shatteredislands.client.rift;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;

/**
 * The magic flowing through a rift: vanilla ender (portal) particles. A portal particle flies from
 * where it appears (its point plus its offset) to its point. The farther from the rift a particle's
 * journey reaches, the bigger it is, up to {@link #MAX_SCALE} times the vanilla size, so the flow
 * looks thick far out and fine where it meets the glass.
 */
final class RiftParticles {
    /** Biggest size, as a multiple of a vanilla portal particle. */
    private static final float MAX_SCALE = 3;

    private RiftParticles() {}

    /**
     * @param reach    how far from the rift the particle's journey reaches, in blocks
     * @param minReach the shortest such journey: particles that reach only this far keep the vanilla size
     * @param maxReach the longest: particles that reach this far are {@link #MAX_SCALE} times as big
     */
    static void spawn(double x, double y, double z, double dx, double dy, double dz,
                      float reach, float minReach, float maxReach) {
        Minecraft minecraft = Minecraft.getInstance();
        ParticleStatus setting = minecraft.options.particles().get();
        if (setting == ParticleStatus.MINIMAL
                || setting == ParticleStatus.DECREASED && minecraft.level.getRandom().nextInt(3) == 0) {
            return;
        }
        Particle particle = minecraft.particleEngine.createParticle(ParticleTypes.PORTAL, x, y, z, dx, dy, dz);
        if (particle != null) {
            float t = Mth.clamp((reach - minReach) / (maxReach - minReach), 0, 1);
            particle.scale(1 + (MAX_SCALE - 1) * t);
        }
    }
}
