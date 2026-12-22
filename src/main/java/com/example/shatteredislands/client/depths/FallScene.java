package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.client.boss.RelicColossusModel.Husk;
import com.example.shatteredislands.world.depths.StormShape;
import com.example.shatteredislands.world.depths.StormShape.Half;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * The end of the fight: with the core gone nothing holds the wreck up any more, and it comes down out of the storm's
 * eye, through the fog, to the ground, the player in the lower half of it. They are thrown out as it strikes, and once
 * the dust has thinned, get up before what is left of it. All of it follows from the ticks since the storm let go
 * (StormShape#DOWN, #FALLEN; the server, ColossusStorm, counts them too).
 */
public final class FallScene {
    /** The camera goes out past the edge; is down on the ground, looking up; is with the player; goes back into them. */
    private static final int OUT = 34, GROUND = StormShape.DOWN - 36, BESIDE = StormShape.DOWN + 46, HOME = StormShape.FALLEN - 34;
    /** The upper half comes down a little after the lower; the player lies there, then is up on a knee, then stands. */
    private static final int LATER = 9, THROWN = 18, KNEE = StormShape.DOWN + 98, UP = StormShape.DOWN + 116;
    private static final Vec3 EYES = new Vec3(0, 1.62, 0);

    private static StormShape shape;
    private static int time = -1;
    private static float shake, shakeBefore;
    /** Where the player was as it began, in the arena, and which way they looked. */
    private static Vec3 from = Vec3.ZERO;
    private static float fromYaw;

    private FallScene() {}

    /** Whether it has the player. What fell is drawn here until it is told to lie (RemainsView). */
    public static boolean active() {
        return time >= 0 && time < StormShape.FALLEN && DepthsView.middle() != null;
    }

    static void begin(StormShape storm, LocalPlayer player) {
        shape = storm;
        time = 0;
        shake = shakeBefore = 0;
        from = player.position().subtract(Vec3.atBottomCenterOf(DepthsView.middle()));
        fromYaw = player.getYRot();
        net.minecraft.client.Minecraft.getInstance().setScreen(null);
    }

    static void stop() {
        if (time < 0) {
            return;
        }
        time = -1;
        shape = null;
        LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null) {
            player.setForcedPose(null);
        }
    }

    // ---- What falls ----

    /** How far down it is, 0 to 1: faster and faster. */
    private static double down(double t) {
        double s = Mth.clamp(t / StormShape.DOWN, 0, 1);
        return Math.pow(s, 1.9);
    }

    private static Half bowl(double t) {
        Half rests = shape.bowl();
        double s = down(t), drift = smooth((s - 0.55) / 0.45), sway = Math.sin(t * 0.13) * 0.16 * smooth(t / 30) * (1 - smooth((t - StormShape.DOWN + 14) / 14));
        Vec3 at = new Vec3(Mth.lerp(drift, shape.x, rests.at().x), Mth.lerp(s, StormShape.CORE_Y, rests.at().y), Mth.lerp(drift, shape.z, rests.at().z));
        return new Half(at, rests.yaw(), rests.lean() * smooth(s * 1.3) + sway, false);
    }

    private static Half dome(double t) {
        Half rests = shape.dome();
        double s = down(t - LATER), drift = smooth((s - 0.25) / 0.75);
        Vec3 at = new Vec3(Mth.lerp(drift, shape.x, rests.at().x), Mth.lerp(s, StormShape.CORE_Y + StormShape.OPENED - 6, rests.at().y), Mth.lerp(drift, shape.z, rests.at().z));
        return new Half(at, rests.yaw(), rests.lean() * drift + 0.12 * Math.sin(t * 0.09) * (1 - drift), true);
    }

    // ---- The player ----

    private static Vec3 player(double t) {
        Vec3 stands = shape.stands();
        double out = smooth((t - StormShape.DOWN) / THROWN);
        Half bowl = bowl(Math.min(t, StormShape.DOWN));
        // On the deck; in the air over it while that falls faster than they do.
        var on = bowl.turned().transform(new org.joml.Vector3f(0, (float) (StormShape.DECK - StormShape.CORE_Y) + 0.05f, 0));
        double floats = 1.1 * smooth((t - 14) / 30) * (1 - smooth((t - StormShape.DOWN + 10) / 10));
        Vec3 deck = bowl.at().add(on.x, on.y + floats, on.z);
        Vec3 there = from.lerp(deck, smooth(t / 24));
        if (t < 24) {
            there = new Vec3(there.x, Math.max(there.y, deck.y), there.z);
        }
        there = there.lerp(stands, out);
        return out <= 0 ? there : new Vec3(there.x, Math.max(0, there.y) + 5 * Math.sin(out * Math.PI), there.z);
    }

    /** The way from where the player lies to the wreck, as a yaw. */
    private static float atWreck() {
        return (float) (Mth.atan2(shape.inward.x, -shape.inward.z) * Mth.RAD_TO_DEG);
    }

    private static float yaw(double t) {
        return fromYaw + Mth.wrapDegrees(atWreck() - fromYaw) * (float) smooth(t / 40);
    }

    private static float pitch(double t) {
        return t < StormShape.DOWN ? (float) (35 * smooth((t - 8) / 20)) : (float) (35 * (1 - smooth((t - KNEE) / 26)) - 6 * smooth((t - UP) / 14));
    }

    static void tick(ClientLevel level, LocalPlayer player) {
        if (!active()) {
            return;
        }
        time++;
        shakeBefore = shake;
        shake = Math.max(0, shake * 0.9f - 0.015f);
        Vec3 bowl = bowl(time).at(), middle = Vec3.atBottomCenterOf(DepthsView.middle());
        if (time == 1) {
            ColossusFightView.sound(bowl, SoundEvents.BEACON_DEACTIVATE, 10, 0.5f);
            ColossusFightView.sound(bowl, SoundEvents.CHAIN_BREAK, 10, 0.5f);
            shake = 0.6f;
        }
        if (time == 8) {
            ColossusFightView.sound(bowl, SoundEvents.ANVIL_DESTROY, 10, 0.4f);
            shake = 0.9f;
        }
        if (time > 8 && time < StormShape.DOWN) {
            shake = Math.max(shake, 0.3f);
            if (time % 14 == 0) {
                ColossusFightView.sound(view(1).at().subtract(middle), SoundEvents.ELYTRA_FLYING, 1.4f, 0.6f);
            }
            for (int i = 0; i < 5; i++) {
                // What it leaves behind it.
                Vec3 at = middle.add(bowl).add(level.random.nextGaussian() * 8, 6, level.random.nextGaussian() * 8);
                level.addParticle(i < 3 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LAVA, true, at.x, at.y, at.z, 0, 0.02, 0);
            }
        }
        if (time == StormShape.DOWN || time == StormShape.DOWN + LATER) {
            boolean first = time == StormShape.DOWN;
            Vec3 at = (first ? shape.bowl() : shape.dome()).at().multiply(1, 0, 1);
            ColossusFightView.sound(at, SoundEvents.GENERIC_EXPLODE.value(), 10, first ? 0.4f : 0.6f);
            ColossusFightView.sound(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 10, 0.4f);
            ColossusFightView.sound(at, SoundEvents.ANVIL_LAND, 10, first ? 0.4f : 0.5f);
            ColossusFightView.burst(level, at, 220, 0.8);
            shake = Math.max(shake, first ? 2.4f : 1.4f);
        }
        if (time == StormShape.DOWN + THROWN) {
            ColossusFightView.sound(shape.stands(), SoundEvents.PLAYER_BIG_FALL, 1, 0.8f);
        }
        if (time > StormShape.DOWN + 20) {
            if (time % 26 == 0) {
                ColossusFightView.sound(shape.bowl().at(), level.random.nextBoolean() ? SoundEvents.DEEPSLATE_BREAK : SoundEvents.CHAIN_HIT, 3, 0.5f);
            }
            RemainsView.smoke(level, shape, 2);
        }
        place(player, middle);
        if (time >= StormShape.FALLEN) {
            player.setForcedPose(null);
        }
    }

    private static void place(LocalPlayer player, Vec3 middle) {
        Vec3 before = middle.add(player(time - 1)), now = middle.add(player(time));
        player.setPos(now);
        player.xo = player.xOld = before.x;
        player.yo = player.yOld = before.y;
        player.zo = player.zOld = before.z;
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.yRotO = player.yBodyRotO = player.yHeadRotO = yaw(time - 1);
        player.setYRot(yaw(time));
        player.yBodyRot = player.yHeadRot = player.getYRot();
        player.xRotO = pitch(time - 1);
        player.setXRot(pitch(time));
        player.setForcedPose(time < 14 ? Pose.CROUCHING : time < StormShape.DOWN ? Pose.STANDING : time < KNEE ? Pose.SWIMMING : time < UP ? Pose.CROUCHING : Pose.STANDING);
        boolean falls = time > 20 && time < StormShape.DOWN + THROWN;
        player.walkAnimation.update(falls ? 0.9f : 0, 0.4f);
    }

    // ---- What is seen ----

    /** The view at this moment (CameraMixin). */
    public static DescentCutscene.View view(float partial) {
        if (!active()) {
            return null;
        }
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle());
        double t = Math.max(0, time - 1 + partial);
        float hard = Mth.lerp(partial, shakeBefore, shake);
        Vec3 self = player(t), side = new Vec3(shape.inward.z, 0, -shape.inward.x), eyes = self.add(EYES), at, target;
        if (t < GROUND) {
            // Out of the player, between the halves and over the edge, and down with it, going round it.
            Half bowl = bowl(t);
            double out = smooth((t - 6) / (OUT - 6)), round = shape.comesIn + 0.25 + t * 0.011;
            Vec3 way = new Vec3(Math.sin(round), 0, Math.cos(round));
            at = eyes.lerp(bowl.at().add(way.scale(Mth.lerp(out, 6, 27))).add(0, Mth.lerp(smooth((t - 30) / 44), 1.5, 8), 0), smooth(t / 18));
            Vec3 ahead = eyes.add(Vec3.directionFromRotation(pitch(t), yaw(t)).scale(6));
            target = ahead.lerp(self.add(0, 0.9, 0), smooth(t / 14)).lerp(bowl.at().add(0, 1, 0), smooth((t - OUT) / 24));
        } else if (t < BESIDE) {
            // From the ground, on the way the storm has torn, up at what comes down.
            at = new Vec3(shape.x, 2.2, shape.z).add(shape.inward.scale(44)).add(side.scale(3));
            target = bowl(t).at().lerp(dome(t).at(), 0.35).add(0, 1, 0);
        } else {
            // Low behind them as they lie there, the wreck before them; then back into them.
            double home = smooth((t - HOME) / (StormShape.FALLEN - 2 - HOME)), near = smooth((t - BESIDE) / (HOME - BESIDE));
            at = shape.stands().add(shape.inward.scale(Mth.lerp(near, 7.5, 5))).add(side.scale(Mth.lerp(near, 3.4, 2.2))).add(0, Mth.lerp(near, 1.1, 2.2), 0).lerp(eyes, home);
            Vec3 wreck = new Vec3(shape.x, 5, shape.z), ahead = eyes.add(Vec3.directionFromRotation(pitch(t), yaw(t)).scale(20));
            target = wreck.lerp(self.add(0, 0.6, 0), 0.25).lerp(ahead, home);
        }
        return DescentCutscene.look(middle.add(at), middle.add(target), t, hard, at.distanceTo(eyes) > 0.45);
    }

    /** What falls, or lies there already. Called by StormView. */
    static void renderSolid(PoseStack pose, MultiBufferSource buffers, Vec3 camera, float partial) {
        if (time < 0 || shape == null) {
            return;
        }
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle());
        double t = Math.max(0, time - 1 + partial);
        RemainsView.half(bowl(t), middle, camera, pose, buffers, partial);
        RemainsView.half(dome(t), middle, camera, pose, buffers, partial);
        if (t < 26) {
            // The rams come out of the upper half as that is left behind.
            float out = (float) (StormShape.OPENED + 0.4);
            Half bowl = bowl(t);
            RemainsView.part(Husk.RAMS, out, middle.add(bowl.at()).add(0, -t * t * 0.02, 0), new Quaternionf().rotateY((float) shape.comesIn), 1, camera, pose, buffers, partial,
                    RemainsView.light(middle.add(bowl.at())));
        }
        if (t > StormShape.DOWN) {
            RemainsView.rubble(shape, middle, camera, pose, buffers);
        }
    }

    /** How thick the dust of it is before the eyes, 0 to 1. */
    static float dust(float partial) {
        if (!active()) {
            return 0;
        }
        double t = time - 1 + partial - StormShape.DOWN;
        return (float) (smooth((t - 3) / 26) * (1 - smooth((t - 48) / 52)));
    }

    static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (!active()) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        double t = Math.max(0, time - 1 + partial);
        RiseScene.dustOver(graphics, dust(partial), t);
        double bars = smooth(t / 16) * (1 - smooth((t - StormShape.FALLEN + 18) / 18));
        int width = graphics.guiWidth(), height = graphics.guiHeight(), bar = (int) Math.round(height * 0.11 * bars);
        if (bar > 0) {
            graphics.fill(0, 0, width, bar, 0xFF000000);
            graphics.fill(0, height - bar, width, height, 0xFF000000);
        }
    }

    private static double smooth(double t) {
        return DescentCutscene.smooth(t);
    }
}
