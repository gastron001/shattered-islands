package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.world.depths.ColossusRise;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The cutscene of the colossus coming out of its cave (world/depths/ColossusRise), which ColossusFightView poses
 * and draws: the camera, the bars of a film, the sounds, the dust and the shaking. The player watches from where
 * the server has put them (ColossusRise#VIEW), hands off; at the end they are left looking up at it.
 *
 * <p>Where it lands, a cloud of dust and ash goes up that hides everything (drawn over the screen, and as a fog: not
 * particles), while the city round it comes down; when it settles, the ruins are flat and the arena far bigger.
 */
public final class RiseScene {
    /** The camera's places along the way (from the arena's middle): with the player, back and to the side, low before it, with the player again. */
    private static final Vec3 EYES = ColossusRise.VIEW.add(0, 1.62, 0), WIDE = new Vec3(8, 5.5, 18),
            LEAP = new Vec3(19, 4.5, 10), BELOW = new Vec3(7, 2.2, 23);
    /** The colour of the dust, and how much of the screen it hides at most. */
    private static final int DUST_RGB = 0x6B625A;
    private static final float DUST_MOST = 0.97f;
    /** When the camera comes back to the player's eyes. */
    private static final int HOME = ColossusRise.LENGTH - 34;
    /** How hard it shakes, now and a tick ago. */
    private static float shake, shakeBefore;

    private RiseScene() {}

    /** Whether the cutscene is on. */
    public static boolean active() {
        return ColossusFightView.rising() && ColossusFightView.since(0) < ColossusRise.LENGTH && DepthsView.middle() != null;
    }

    static void begin() {
        shake = shakeBefore = 0;
    }

    /** How thick the dust of its landing is, 0 to 1. */
    public static float dust(float partial) {
        if (!ColossusFightView.rising() || DepthsView.middle() == null) {
            return 0;
        }
        double t = ColossusFightView.since(partial);
        return (float) (smooth((t - ColossusRise.LANDS) / (ColossusRise.DUST_FULL - ColossusRise.LANDS))
                * (1 - smooth((t - ColossusRise.DUST_THINS) / (ColossusRise.DUST_GONE - ColossusRise.DUST_THINS))));
    }

    // ---- Going on ----

    /** Each tick of it: what is heard and seen, as it happens. */
    static void tick(ClientLevel level, LocalPlayer player, int t) {
        shakeBefore = shake;
        shake = Math.max(0, shake * 0.9f - 0.015f);
        if (t > ColossusRise.LENGTH) {
            return;
        }
        Vec3 body = ColossusRise.body(t), centre = body.add(0, 13, 0);
        if (t == 1) {
            ColossusFightView.sound(centre, ModSounds.ARENA_GRIND.get(), 5, 0.55f);
            shake = Math.max(shake, 0.25f);
        }
        for (int i = 0; i < ColossusRise.PLANTS.length; i++) {
            Vec3 foot = ColossusRise.foot(i, t);
            if (t == ColossusRise.PLANTS[i] - 30) {
                ColossusFightView.sound(foot, SoundEvents.PISTON_EXTEND, 5, 0.4f);
            }
            if (t == ColossusRise.PLANTS[i]) {
                ColossusFightView.sound(foot, SoundEvents.MACE_SMASH_GROUND_HEAVY, 7, 0.5f);
                ColossusFightView.sound(foot, SoundEvents.ANVIL_LAND, 4, 0.5f);
                ColossusFightView.burst(level, foot, 80, 0.45);
                shake = Math.max(shake, 1.1f);
            }
            if (t == ColossusRise.GRINDS[i]) {
                ColossusFightView.sound(centre, ModSounds.ARENA_GRIND.get(), 6, 0.7f);
            }
        }
        if (t == ColossusRise.LEAPS) {
            ColossusFightView.sound(centre, SoundEvents.PISTON_CONTRACT, 6, 0.4f);
            ColossusFightView.sound(body, SoundEvents.GENERIC_EXPLODE.value(), 4, 0.6f);
            for (int limb = 0; limb < 2; limb++) {
                ColossusFightView.burst(level, ColossusRise.foot(limb, t), 60, 0.5);
            }
            shake = Math.max(shake, 0.9f);
        }
        if (t == ColossusRise.LANDS) {
            ColossusFightView.sound(body, SoundEvents.GENERIC_EXPLODE.value(), 8, 0.45f);
            ColossusFightView.sound(body, SoundEvents.MACE_SMASH_GROUND_HEAVY, 8, 0.4f);
            ColossusFightView.burst(level, body, 180, 0.75);
            for (int limb = 0; limb < 2; limb++) {
                ColossusFightView.burst(level, ColossusRise.foot(limb, t), 70, 0.5);
            }
            shake = Math.max(shake, 2.2f);
        }
        if (t > ColossusRise.FLATTENS && t < ColossusRise.DUST_THINS + 20 && t % 7 == 0) {
            // The city coming down, unseen in the dust, all round.
            double angle = level.random.nextDouble() * Math.PI * 2, out = 20 + level.random.nextDouble() * 60;
            Vec3 at = ColossusRise.LANDING.add(Math.sin(angle) * out, 2, Math.cos(angle) * out);
            ColossusFightView.sound(at, level.random.nextInt(3) == 0 ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.DEEPSLATE_BREAK,
                    5, 0.45f + level.random.nextFloat() * 0.2f);
            shake = Math.max(shake, 0.35f);
        }
        if (t == ColossusRise.ROAR) {
            ColossusFightView.sound(centre, ModSounds.COLOSSUS_ROAR.get(), 10, 1);
            ColossusFightView.sound(centre, SoundEvents.RAVAGER_ROAR, 6, 0.45f);
        }
        if (t > ColossusRise.ROAR && t < ColossusRise.ROAR_ENDS) {
            shake = Math.max(shake, 0.75f);
            // Smoke and sparks out of its mouth, under the eye.
            BlockPos middle = DepthsView.middle();
            Vec3 face = new Vec3(-Math.sin(ColossusRise.yaw(t)), 0, Math.cos(ColossusRise.yaw(t)));
            Vec3 mouth = Vec3.atBottomCenterOf(middle).add(centre).add(face.scale(7)).add(0, -3, 0);
            for (int i = 0; i < 3; i++) {
                level.addParticle(i == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.ELECTRIC_SPARK, true,
                        mouth.x + level.random.nextGaussian() * 1.5, mouth.y + level.random.nextGaussian(), mouth.z,
                        face.x * (0.25 + level.random.nextDouble() * 0.3) + level.random.nextGaussian() * 0.15, 0.05 + level.random.nextDouble() * 0.1,
                        face.z * (0.25 + level.random.nextDouble() * 0.3) + level.random.nextGaussian() * 0.15);
            }
        }
        if (t == ColossusRise.LENGTH - 1) {
            // Left looking where the camera was: up at it.
            DescentCutscene.View view = DescentCutscene.look(EYES, centre, t, 0, false);
            player.setYRot(view.yaw());
            player.setXRot(view.pitch());
            player.yRotO = player.getYRot();
            player.xRotO = player.getXRot();
        }
    }

    // ---- The camera ----

    /** The view at this moment (CameraMixin), relative to the world; null when there is no cutscene. */
    public static DescentCutscene.View view(float partial) {
        BlockPos middle = DepthsView.middle();
        if (!active() || middle == null) {
            return null;
        }
        double t = ColossusFightView.since(partial);
        Vec3 arena = Vec3.atBottomCenterOf(middle);
        Vec3 at = place(t);
        Vec3 target = ColossusRise.body(t).add(0, 13, 0);
        if (t < ColossusRise.LEAPS) {
            // While it steps out, a little toward the foot it moves.
            int limb = t < (ColossusRise.PLANTS[0] + ColossusRise.PLANTS[1]) / 2.0 ? 0 : 1;
            target = target.lerp(ColossusRise.foot(limb, t).add(0, 4, 0), 0.3);
        }
        float hard = Mth.lerp(partial, shakeBefore, shake);
        DescentCutscene.View view = DescentCutscene.look(arena.add(at), arena.add(target), t, hard, at.distanceTo(EYES) > 0.45);
        return view;
    }

    /** Where the camera is, from the arena's middle. */
    private static Vec3 place(double t) {
        if (t < ColossusRise.PLANTS[1]) {
            return EYES.lerp(WIDE, smooth(t / ColossusRise.PLANTS[1]));
        }
        if (t < ColossusRise.LANDS) {
            return WIDE.lerp(LEAP, smooth((t - ColossusRise.LEAPS + 20) / 40));
        }
        if (t < HOME) {
            // Into the dust; there by the time it thins.
            return LEAP.lerp(BELOW, smooth((t - ColossusRise.LANDS - 30) / 50));
        }
        return BELOW.lerp(EYES, smooth((t - HOME) / (ColossusRise.LENGTH - 2 - HOME)));
    }

    /** The dust as it is seen with the eyes in it: thick all over, billowing in darker and lighter bands that drift past. */
    private static void dustOver(GuiGraphics graphics, float thick, double t) {
        if (thick <= 0.003f) {
            return;
        }
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        graphics.fill(0, 0, width, height, colour(DUST_MOST * thick * 0.9f, 0));
        for (int i = 0; i < 5; i++) {
            // Each band a soft stripe drifting down and across, lighter or darker than the rest.
            double phase = t * (0.004 + i * 0.0013) + i * 0.37;
            int middle = (int) ((phase % 1.4 - 0.2) * height), half = height / (4 + i);
            float alpha = thick * (0.18f + 0.05f * i);
            int shade = i % 2 == 0 ? 18 : -14;
            graphics.fillGradient(0, middle - half, width, middle, colour(0, shade), colour(alpha, shade));
            graphics.fillGradient(0, middle, width, middle + half, colour(alpha, shade), colour(0, shade));
        }
    }

    /** The dust's colour, a little lighter or darker, at that alpha. */
    private static int colour(float alpha, int shade) {
        int r = Mth.clamp((DUST_RGB >> 16 & 255) + shade, 0, 255), g = Mth.clamp((DUST_RGB >> 8 & 255) + shade, 0, 255),
                b = Mth.clamp((DUST_RGB & 255) + shade, 0, 255);
        return (int) (Mth.clamp(alpha, 0, 1) * 255) << 24 | r << 16 | g << 8 | b;
    }

    /** The dust's colour as a fog's (0 to 1 each). */
    static float[] dustColour() {
        return new float[] {(DUST_RGB >> 16 & 255) / 255f, (DUST_RGB >> 8 & 255) / 255f, (DUST_RGB & 255) / 255f};
    }

    private static double smooth(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    // ---- The screen ----

    /** The dust over everything; bars above and below like a film's, in and out. */
    static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (!active()) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        double t = ColossusFightView.since(partial);
        dustOver(graphics, dust(partial), t);
        double bars = smooth(t / 20) * (1 - smooth((t - ColossusRise.LENGTH + 18) / 18));
        int width = graphics.guiWidth(), height = graphics.guiHeight(), bar = (int) Math.round(height * 0.11 * bars);
        if (bar > 0) {
            graphics.fill(0, 0, width, bar, 0xFF000000);
            graphics.fill(0, height - bar, width, height, 0xFF000000);
        }
    }
}
