package com.example.shatteredislands.client.world;

import net.minecraft.client.Minecraft;

/**
 * The Shattered Islands' wind, shared by the drifting fog (VoidFog), the puffs of cloud
 * (WindParticles) and the wind sound (WindSound), so they all blow the same way and gust together.
 */
public final class Wind {
    /** Main direction (radians from +x towards +z) and base speed of the fog drift (blocks per second). */
    public static final double ANGLE = 0.45;
    public static final float SPEED = 5f;

    private Wind() {}

    /** Seconds of game time, for smooth motion. */
    public static float seconds(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null ? 0 : (minecraft.level.getGameTime() + partialTick) / 20f;
    }

    /** How hard it blows now, 0.3 (lull) to 1 (gust): a few slow overlapping swells. */
    public static float strength(float seconds) {
        double s = 0.5 * Math.sin(seconds * 0.11) + 0.3 * Math.sin(seconds * 0.047 + 1.3) + 0.2 * Math.sin(seconds * 0.23 + 4.1);
        double t = (s + 1) / 2;
        return (float) (0.3 + 0.7 * t * t * (3 - 2 * t));
    }

    public static double dirX() {
        return Math.cos(ANGLE);
    }

    public static double dirZ() {
        return Math.sin(ANGLE);
    }
}
