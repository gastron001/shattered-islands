package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.depths.DescentCutscene.View;
import com.example.shatteredislands.client.rift.RiftCutRenderer;
import com.example.shatteredislands.entity.RiftCut;
import com.example.shatteredislands.world.depths.DescentPayloads.Dying;
import com.example.shatteredislands.world.depths.DescentPayloads.Tell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A death in the Depths (see world/depths/Descent), as the player who dies sees it, from outside: they go
 * down where they are, on one knee or on their back; a small rift opens in the ground under them and they
 * drop through it; another lets them out over the island far above, and there, once they lie still, they die.
 *
 * <p>The player themself only stands there all the while: the rest is in how they are drawn
 * ({@link #onRenderPlayer}, and {@link #pose}, called by HumanoidModelMixin). DescentCutscene keeps the HUD
 * and the player's hands away meanwhile. The camera stays with the body until they respawn.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class DeathScene {
    private enum Part { NONE, DOWN, GONE, UP }

    // Going down, in ticks from when they stand on the ground: the knee, or the back, hits it; the rift opens; they drop.
    private static final int KNEE = 14, BACK = 19, RIFT = 44, DROP = 64, THROUGH = DROP + 10, DARK = THROUGH + 6;
    // Up on the island: out of the rift, on the ground, from the knee onto the face, the rift closes, the end.
    private static final int OUT = 10, GROUND = OUT + 9, TOPPLE = GROUND + 3, CLOSE = GROUND + 6, END = 50;
    /** How long they may take to reach the ground, and the place up there to be built, before it goes on without (ticks). */
    private static final int AIR_MAX = 80, WAIT_MAX = 80;
    /** How high the rift over the island is, and how far they drop through the one in the ground. */
    private static final double HIGH = 2.7, DEEP = 2.4;
    /** Kneeling: how much lower they are, and how long their legs look, bent as they are (model pixels). */
    private static final float KNELT = 8, SHIN = 9;
    /** How much wider than the sword's rifts these are: wide enough for a player. */
    private static final float WIDER = 3;

    private static Part part = Part.NONE;
    /** Ticks into the part (below 0 while what is to be seen is not there yet), in all, in the air, and since they died. */
    private static int time, clock, air, dead;
    private static boolean onBack;
    private static LocalPlayer self;
    private static ClientLevel level;
    private static float yaw;
    /** Which way the camera is from the player, away from where they face (radians). */
    private static double side;

    private DeathScene() {}

    public static boolean active() {
        return part != Part.NONE;
    }

    // ---- From the server ----

    public static void dying(Dying payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (payload.part() == Dying.OVER || minecraft.player == null) {
            stop();
            return;
        }
        if (part == Part.NONE) {
            self = minecraft.player;
            level = minecraft.level;
            yaw = self.getYRot();
            onBack = payload.onBack();
            clock = air = dead = 0;
            minecraft.setScreen(null);
            self.stopFallFlying();
            self.getAbilities().flying = false;
        }
        if (payload.part() == Dying.DOWN) {
            ColossusFightView.lost();
            part = Part.DOWN;
            time = 0;
        } else {
            part = Part.UP;
            time = -WAIT_MAX;
        }
        side = clearestSide();
    }

    private static void stop() {
        if (self != null) {
            self.setForcedPose(null);
        }
        part = Part.NONE;
        self = null;
        level = null;
    }

    // ---- Going on ----

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (part == Part.NONE || minecraft.isPaused()) {
            return;
        }
        if (minecraft.player != self || minecraft.level != level) {
            stop();  // respawned, or gone
            return;
        }
        clock++;
        still();
        if (!self.isAlive()) {
            dead++;
            self.deathTime = 0;  // they lie there already
        }
        switch (part) {
            case DOWN -> {
                if (time == 0 && !self.onGround() && ++air < AIR_MAX) {
                    return;
                }
                time++;
                tickDown();
            }
            case GONE -> time++;
            case UP -> {
                if (time < 0) {
                    // The game builds the place once the camera, still in the dark, looks at it.
                    boolean built = time > 5 - WAIT_MAX && minecraft.levelRenderer.isSectionCompiled(self.blockPosition().below());
                    time = built ? 0 : time + 1;
                    return;
                }
                time++;
                tickUp();
            }
            default -> { }
        }
    }

    private static void tickDown() {
        if (time == 1) {
            sound(SoundEvents.WARDEN_HEARTBEAT, 1.5f, 0.7f);
        } else if (!onBack && time == KNEE) {
            sound(SoundEvents.PLAYER_SMALL_FALL, 1, 0.7f);
            sound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 1, 0.6f);
        } else if (onBack && time == BACK) {
            sound(SoundEvents.PLAYER_BIG_FALL, 1, 0.7f);
            sound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 1, 0.5f);
        } else if (time == 30) {
            sound(SoundEvents.WARDEN_HEARTBEAT, 1.5f, 0.6f);
        } else if (time == RIFT) {
            sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1, 0.5f);
            sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.7f, 0.6f);
        } else if (time == DROP) {
            sound(SoundEvents.ENDERMAN_TELEPORT, 0.7f, 0.6f);
        }
        if (time > RIFT) {
            motes(0.1);
        }
        if (time >= DARK) {
            part = Part.GONE;
            time = 0;
            PacketDistributor.sendToServer(new Tell(Tell.GONE));
        }
    }

    private static void tickUp() {
        if (time == 2) {
            sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1, 0.5f);
        } else if (time == GROUND || !onBack && time == TOPPLE + 9) {
            sound(SoundEvents.PLAYER_BIG_FALL, 0.8f, 0.7f);
        } else if (time == CLOSE) {
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1, 0.6f);
        }
        if (time < CLOSE + RiftCut.CLOSING) {
            motes(HIGH);
        }
        if (time == END) {
            PacketDistributor.sendToServer(new Tell(Tell.DONE));
        } else if (time > END + 60 && dead == 0) {
            stop();  // the server knows nothing of it
        }
    }

    /** The player does not turn nor look about. */
    private static void still() {
        self.setYRot(yaw);
        self.yRotO = self.yBodyRot = self.yBodyRotO = self.yHeadRot = self.yHeadRotO = yaw;
        self.setXRot(0);
        self.xRotO = 0;
        self.setForcedPose(Pose.STANDING);
    }

    private static void motes(double up) {
        Vec3 middle = riftMiddle(self.position()), along = ahead();
        for (int i = 0; i < 2; i++) {
            double on = (level.random.nextDouble() - 0.5) * 2;
            level.addParticle(level.random.nextInt(5) == 0 ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL,
                    middle.x + along.x * on + (level.random.nextDouble() - 0.5) * 0.6, middle.y + up,
                    middle.z + along.z * on + (level.random.nextDouble() - 0.5) * 0.6,
                    (level.random.nextDouble() - 0.5) * 0.03, 0.03, (level.random.nextDouble() - 0.5) * 0.03);
        }
    }

    private static void sound(SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(self, sound, SoundSource.PLAYERS, volume, pitch);
    }

    // ---- The body ----

    /** The time into the part at this moment of the frame. */
    private static double now(float partial) {
        return time <= 0 ? time : time - 1 + partial;
    }

    private static double smooth(double t) {
        return DescentCutscene.smooth(t);
    }

    /** The way the player faces. */
    private static Vec3 ahead() {
        return Vec3.directionFromRotation(0, yaw);
    }

    /** Falling ever faster, from 0 to 1 over {@code length}. */
    private static double drop(double t, double length) {
        t = Mth.clamp(t / length, 0, 1);
        return t * t;
    }

    /** How far down on one knee they are, 0 to 1. */
    private static double knee(double t) {
        return onBack ? 0 : part == Part.DOWN ? smooth((t - 5) / (KNEE - 5)) : 1 - smooth((t - TOPPLE) / 8);
    }

    /** How far down on their back, with a small bounce. */
    private static double back(double t) {
        if (!onBack) {
            return 0;
        }
        if (part != Part.DOWN) {
            return 1;
        }
        double bounce = t > BACK && t < BACK + 6 ? 0.05 * Math.sin((t - BACK) / 6 * Math.PI) : 0;
        return drop(t - 8, BACK - 8) - bounce;
    }

    /** How far down on their face, from the knee. */
    private static double face(double t) {
        return onBack || part == Part.DOWN ? 0 : drop(t - TOPPLE, 9);
    }

    /** How high over where they stand they are drawn. */
    private static double height(double t) {
        return part == Part.DOWN ? -DEEP * drop(t - DROP, THROUGH - DROP) : HIGH * (1 - drop(t - OUT, GROUND - OUT));
    }

    /** Whether they are between the two rifts; or gone, as the dead are after a while. */
    private static boolean hidden(double t) {
        return part == Part.GONE || part == Part.DOWN && t >= THROUGH || part == Part.UP && t < OUT || dead > 20;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (part == Part.NONE || event.getEntity() != self) {
            return;
        }
        double t = now(event.getPartialTick());
        if (hidden(t)) {
            event.setCanceled(true);
            return;
        }
        double back = back(t), face = face(t);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();  // until Post
        // Lying, what was their back or their front is on the ground.
        pose.translate(0, height(t) - KNELT * 0.9375 / 16 * knee(t) + 0.15 * (back + face), 0);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees((float) (90 * (face - back))));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onRenderedPlayer(RenderPlayerEvent.Post event) {
        if (part != Part.NONE && event.getEntity() == self) {
            // The game never sets these back, and other players are drawn with the same model.
            event.getRenderer().getModel().rightLeg.yScale = event.getRenderer().getModel().leftLeg.yScale = 1;
            event.getPoseStack().popPose();
        }
    }

    /** Poses the player's limbs, over what the game has them do. Called by HumanoidModelMixin. */
    public static void pose(HumanoidModel<?> model, LivingEntity entity) {
        if (part == Part.NONE || entity != self) {
            return;
        }
        double t = now(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        float knee = (float) knee(t), back = (float) Mth.clamp(back(t), 0, 1), face = (float) face(t);
        if (part == Part.DOWN) {
            // Swaying first, the head going down.
            turn(model.head, (float) smooth(t / 8), 0.35f, 0);
        }
        // The body upright; the right leg flat on the ground under it and behind, the left one standing close before it,
        // a hand on it, the other on the wound.
        float breath = 0.06f * Mth.sin(clock * 0.16f), ground = 24 - KNELT;
        model.rightLeg.y = Mth.lerp(knee, model.rightLeg.y, ground - 2);
        model.rightLeg.z = Mth.lerp(knee, model.rightLeg.z, -1.9f);
        model.leftLeg.y = Mth.lerp(knee, model.leftLeg.y, ground - SHIN);
        model.leftLeg.z = Mth.lerp(knee, model.leftLeg.z, -4.2f);
        model.rightLeg.yScale = model.leftLeg.yScale = Mth.lerp(knee, 1, SHIN / 12);
        turn(model.head, knee, 0.55f + breath, 0);
        turn(model.rightLeg, knee, Mth.HALF_PI, 0);
        turn(model.leftLeg, knee, 0, 0);
        turn(model.rightArm, knee, -0.85f + breath, 0);
        model.rightArm.yRot = Mth.lerp(knee, model.rightArm.yRot, -0.7f);
        turn(model.leftArm, knee, -0.75f, 0);
        // On the back: the arms fly up in the fall, and come to lie spread out.
        turn(model.head, back, -0.1f, 0);
        turn(model.rightLeg, back, -0.1f, 0.14f);
        turn(model.leftLeg, back, 0, -0.1f);
        turn(model.rightArm, back, 0, 1.15f);
        turn(model.leftArm, back, 0, -0.9f);
        float flail = onBack && part == Part.DOWN && t > 5 && t < BACK + 4 ? Mth.sin((float) ((t - 5) / (BACK - 1) * Math.PI)) : 0;
        model.rightArm.xRot -= 1.6f * flail;
        model.leftArm.xRot -= 1.9f * flail;
        // On the face: one arm stretched out, the head to the side.
        turn(model.head, face, -0.1f, 0);
        model.head.yRot = Mth.lerp(face, model.head.yRot, 0.9f);
        turn(model.rightLeg, face, 0.05f, 0.12f);
        turn(model.leftLeg, face, 0, -0.08f);
        turn(model.rightArm, face, -2.75f, 0.2f);
        model.rightArm.yRot = Mth.lerp(face, model.rightArm.yRot, 0);
        turn(model.leftArm, face, 0.1f, -0.4f);
        model.hat.copyFrom(model.head);
    }

    /** Turns a part of the body {@code much} (0 to 1) of the way there. The head is never rolled: the game would not roll it back. */
    private static void turn(ModelPart bodyPart, float much, float x, float z) {
        bodyPart.xRot = Mth.lerp(much, bodyPart.xRot, x);
        if (z != 0 || bodyPart.zRot != 0) {
            bodyPart.zRot = Mth.lerp(much, bodyPart.zRot, z);
        }
    }

    // ---- The rifts ----

    /** The middle of where the body lies. */
    private static Vec3 riftMiddle(Vec3 at) {
        return onBack ? at.add(ahead().scale(-0.85)) : at;
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || part != Part.DOWN && part != Part.UP || self == null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double t = now(partial), since = part == Part.DOWN ? t - RIFT : t + 4;
        float closing = part == Part.DOWN ? 1 : (float) Mth.clamp(1 - (t - CLOSE) / RiftCut.CLOSING, 0, 1);
        if (t < 0 || since <= 0 || closing <= 0) {
            return;
        }
        Vec3 at = riftMiddle(self.getPosition(partial)).add(0, part == Part.DOWN ? 0.04 : HIGH, 0).subtract(event.getCamera().getPosition());
        PoseStack pose = new PoseStack();
        pose.translate(at.x, at.y, at.z);
        // Lying flat, along the body.
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.scale(WIDER, 1.1f, 1);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        RiftCutRenderer.draw(pose, buffers, (float) Mth.clamp(since / RiftCut.DRAW, 0, 1),
                (float) Mth.clamp((since - RiftCut.DRAW * 0.6) / RiftCut.WIDEN, 0, 1) * closing, closing, clock + partial);
        buffers.endBatch();
    }

    // ---- The camera ----

    /** The view at this moment, or null for the player's own. Called by CameraMixin. */
    public static View view(float partial) {
        if (part == Part.NONE || Minecraft.getInstance().player != self) {
            return null;
        }
        Vec3 feet = self.getPosition(partial);
        double t = now(partial), all = Math.max(0, clock - 1 + partial), out = part == Part.DOWN ? smooth(all / 16) : 1;
        Vec3 target = target(feet), at = camera(feet, side + all * 0.003);
        if (part == Part.UP) {
            // Up at the rift first, then down with them.
            target = target.add(0, 0.5 * height(Math.max(0, t)), 0);
        }
        at = feet.add(0, self.getEyeHeight(Pose.STANDING), 0).lerp(at, out);
        double hit = part == Part.DOWN ? time == 0 ? 0 : t - (onBack ? BACK : KNEE) : t - GROUND;
        double shake = hit > 0 && hit < 8 ? 0.35 * (1 - hit / 8) : 0;
        return DescentCutscene.look(at, target, all, shake, out > 0.25 && !hidden(t));
    }

    /** What the camera looks at. */
    private static Vec3 target(Vec3 feet) {
        return riftMiddle(feet).add(0, part == Part.UP ? 0.9 : onBack ? 0.5 : 0.8, 0);
    }

    /** Where it is, that many radians round from where the player faces: nearer if something is in the way. */
    private static Vec3 camera(Vec3 feet, double round) {
        Vec3 from = target(feet), way = Vec3.directionFromRotation(0, yaw + (float) (round * Mth.RAD_TO_DEG));
        Vec3 to = from.add(way.scale(part == Part.UP ? 5 : 3.4)).add(0, part == Part.UP ? 1.3 : onBack ? 1.9 : 0.7, 0);
        Vec3 hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self)).getLocation();
        double far = from.distanceTo(hit);
        return from.lerp(to, Math.max(0.1, far - (hit.distanceToSqr(to) < 1e-4 ? 0 : 0.25)) / from.distanceTo(to));
    }

    /** From the front a little aside if there is room, or else from wherever there is the most. */
    private static double clearestSide() {
        double best = 0, farthest = -1;
        Vec3 feet = self.position();
        for (double round : new double[] {0.7, -0.7, 1.5, -1.5, 2.4, -2.4}) {
            double far = camera(feet, round).distanceTo(target(feet));
            if (far > farthest + 0.3) {
                farthest = far;
                best = round;
            }
        }
        return best;
    }

    // ---- The screen ----

    /** Bars above and below, and the dark between the rifts. Called by DescentCutscene, whose layer it is. */
    static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (part == Part.NONE) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        double t = now(partial);
        double dark = part == Part.DOWN ? smooth((t - THROUGH + 5) / (DARK - THROUGH + 4)) : part == Part.GONE ? 1 : 1 - smooth(t / 12);
        double bars = part == Part.DOWN ? smooth((clock - 1 + partial) / 16) : dead > 0 ? 1 - smooth((dead - 1 + partial) / 12) : 1;
        int width = graphics.guiWidth(), height = graphics.guiHeight(), bar = (int) Math.round(height * 0.11 * bars);
        if (bar > 0) {
            graphics.fill(0, 0, width, bar, 0xFF000000);
            graphics.fill(0, height - bar, width, height, 0xFF000000);
        }
        if (dark > 0.003) {
            graphics.fill(0, 0, width, height, (int) (dark * 255) << 24 | 0x0A0414);
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }
}
