package com.example.shatteredislands.entity;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** The winged animals glide: they never fall faster than {@link #MAX_FALL} blocks per tick. */
final class Glide {
    static final double MAX_FALL = 0.1;

    private Glide() {}

    static void apply(Mob mob) {
        Vec3 motion = mob.getDeltaMovement();
        if (!mob.onGround() && motion.y < -MAX_FALL) {
            mob.setDeltaMovement(motion.x, -MAX_FALL, motion.z);
        }
    }
}
