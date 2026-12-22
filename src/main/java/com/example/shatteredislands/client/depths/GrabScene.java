package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.world.depths.ColossusGrab;
import com.example.shatteredislands.world.depths.HuntPlace;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The cutscene of the player picking up the colossus' manipulator (world/depths/ColossusGrab): they tug at it, seen
 * from the side; an eye opens far off in the fog, seen over their shoulder, and rocks come down on them out of the fog above; the
 * thing wakes in their hand and stops the rocks, and they toss them aside. The third phase begins with their own eyes.
 */
public final class GrabScene {
    /** The camera beside the player and behind them, from where they stand; their eyes. */
    private static final Vec3 BESIDE = new Vec3(3.1, 1.35, 1.9), BEHIND = new Vec3(-1.9, 1.15, -4.6), EYES = new Vec3(0, 1.62, 0);
    /** The manipulator is in the player's hand a little before it wakes. */
    private static final int TAKEN = ColossusGrab.WAKES - 9;

    private static int seed;
    private static Vec3 stands = Vec3.ZERO;
    private static List<ColossusGrab.Rock> rocks = List.of();
    private static float shake, shakeBefore;

    private GrabScene() {}

    public static boolean active() {
        return ColossusFightView.grabbing() && ColossusFightView.since(0) < ColossusGrab.LENGTH && DepthsView.middle() != null;
    }

    static void begin(int with) {
        seed = with;
        stands = ColossusGrab.stands(seed);
        rocks = ColossusGrab.rocks(seed);
        shake = shakeBefore = 0;
    }

    static List<ColossusGrab.Rock> rocks() {
        return active() ? rocks : List.of();
    }

    /** Whether they have it in their hand by now. */
    static boolean taken() {
        return active() && ColossusFightView.since(1) >= TAKEN;
    }

    /** How strong its field is before the player, 0 to 1. */
    static double field(double t) {
        return smooth((t - ColossusGrab.WAKES) / 3) * (1 - smooth((t - ColossusGrab.TOSSED) / 5));
    }

    /** How far the field's middle is before the player's chest, in the arena. */
    static Vec3 before() {
        return stands.add(0, 3, 1.4);
    }

    /** Where the manipulator's head is then, held up. */
    static Vec3 head() {
        return stands.add(0.35, 2.35, 1);
    }

    /** How hard they pull at it at this moment, 0 to 1. */
    private static double tug(double t) {
        double hard = 0;
        for (int tug : ColossusGrab.TUGS) {
            double s = t - tug;
            if (s > 0 && s < 11) {
                hard = Math.max(hard, Math.sin(s / 11 * Math.PI));
            }
        }
        return hard;
    }

    /** How far the manipulator is pulled up from where it lies, not coming loose. */
    static double lifted(double t) {
        return active() ? 0.12 * tug(t) : 0;
    }

    // ---- Going on ----

    static void tick(ClientLevel level, LocalPlayer player, int t) {
        if (t > ColossusGrab.LENGTH) {
            return;
        }
        shakeBefore = shake;
        shake = Math.max(0, shake * 0.86f - 0.02f);
        still(player, t);
        Vec3 lies = ColossusGrab.lies(seed), ball = HuntPlace.FIRST.ball(0);
        for (int tug : ColossusGrab.TUGS) {
            if (t == tug + 2) {
                ColossusFightView.sound(lies, SoundEvents.CHAIN_HIT, 1, 0.6f);
                ColossusFightView.sound(lies, SoundEvents.ANVIL_PLACE, 0.25f, 1.5f);
                sparks(level, lies.add(0, 0.4, 0), 5, 0.12);
            }
        }
        if (t == ColossusGrab.EYE) {
            ColossusFightView.sound(ball, ModSounds.COLOSSUS_ROAR.get(), 16, 0.75f);
            shake = 0.5f;
        }
        if (t == ColossusGrab.FLUNG) {
            ColossusFightView.sound(ball, SoundEvents.WITHER_SHOOT, 14, 0.5f);
            ColossusFightView.sound(ball, SoundEvents.GENERIC_EXPLODE.value(), 14, 0.5f);
        }
        if (t == ColossusGrab.STARTS) {
            ColossusFightView.sound(stands, SoundEvents.WARDEN_HEARTBEAT, 2, 0.9f);
        }
        if (t == TAKEN) {
            ColossusFightView.sound(stands, SoundEvents.CHAIN_BREAK, 1.5f, 0.7f);
        }
        if (t == ColossusGrab.WAKES) {
            ColossusFightView.sound(stands, SoundEvents.BEACON_POWER_SELECT, 2, 1.5f);
            ColossusFightView.sound(stands, SoundEvents.TRIDENT_THUNDER.value(), 1.5f, 1.6f);
            sparks(level, before(), 60, 0.5);
            shake = 1.3f;
        }
        if (t > ColossusGrab.WAKES && t < ColossusGrab.TOSSED) {
            sparks(level, before(), 3, 0.25);
            shake = Math.max(shake, 0.15f);
            if (t % 9 == 0) {
                ColossusFightView.sound(stands, SoundEvents.BEACON_AMBIENT, 1.5f, 1.6f);
            }
        }
        if (t == ColossusGrab.TOSSED) {
            ColossusFightView.sound(stands, SoundEvents.PLAYER_ATTACK_SWEEP, 2, 0.6f);
            ColossusFightView.sound(stands, SoundEvents.BEACON_DEACTIVATE, 2, 1.6f);
            shake = 0.7f;
        }
        for (ColossusGrab.Rock rock : rocks) {
            if (t == rock.down()) {
                Vec3 at = rock.at(t).multiply(1, 0, 1);
                ColossusFightView.sound(at, SoundEvents.DEEPSLATE_BREAK, 3, 0.5f);
                ColossusFightView.burst(level, at, 18, 0.25);
            }
        }
        if (t == ColossusGrab.LENGTH - 1) {
            DescentCutscene.View view = DescentCutscene.look(stands.add(EYES), ball, t, 0, false);
            player.setYRot(view.yaw());
            player.setXRot(view.pitch());
            player.yRotO = player.getYRot();
            player.xRotO = player.getXRot();
            player.setForcedPose(null);
        }
    }

    /** The player where they stand, facing the fog; down at the thing, then up. */
    private static void still(LocalPlayer player, int t) {
        Vec3 at = Vec3.atBottomCenterOf(DepthsView.middle()).add(stands);
        player.setPos(at);
        player.xo = player.xOld = at.x;
        player.yo = player.yOld = at.y;
        player.zo = player.zOld = at.z;
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.setYRot(0);
        player.yRotO = player.yBodyRot = player.yBodyRotO = player.yHeadRot = player.yHeadRotO = 0;
        player.xRotO = pitch(t - 1);
        player.setXRot(pitch(t));
        player.setForcedPose(t > ColossusGrab.DOWN - 6 && t < ColossusGrab.STARTS ? Pose.CROUCHING : Pose.STANDING);
    }

    private static float pitch(double t) {
        return (float) (52 * smooth(t / ColossusGrab.DOWN) * (1 - smooth((t - ColossusGrab.EYE - 10) / 10)) - 42 * smooth((t - ColossusGrab.STARTS) / 8) * (1 - smooth((t - ColossusGrab.TOSSED) / 20)));
    }

    /** Lets go of the player, however it ended. */
    static void release() {
        LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null && player.getForcedPose() != null) {
            player.setForcedPose(null);
        }
    }

    private static void sparks(ClientLevel level, Vec3 at, int count, double speed) {
        Vec3 from = Vec3.atBottomCenterOf(DepthsView.middle()).add(at);
        for (int i = 0; i < count; i++) {
            level.addParticle(i % 4 == 0 ? ParticleTypes.WITCH : ParticleTypes.ELECTRIC_SPARK, true, from.x + level.random.nextGaussian() * 0.4,
                    from.y + level.random.nextGaussian() * 0.3, from.z + level.random.nextGaussian() * 0.4,
                    level.random.nextGaussian() * speed, level.random.nextGaussian() * speed, level.random.nextGaussian() * speed);
        }
    }

    /** The arms: down at it and pulling; thrown up before them as it wakes; swung aside with the rocks. */
    static void arms(HumanoidModel<?> model, float partial) {
        double t = ColossusFightView.since(partial);
        float down = (float) (smooth(t / ColossusGrab.DOWN) * (1 - smooth((t - TAKEN + 4) / 6))), pull = (float) tug(t);
        float up = (float) (smooth((t - TAKEN) / 7) * (1 - smooth((t - ColossusGrab.HOME) / 14))), strain = (float) field(t);
        float toss = (float) (Math.sin(Mth.clamp((t - ColossusGrab.TOSSED + 4) / 16, 0, 1) * Math.PI));
        // Bent down to it, as someone sneaking (which the game does not show of the player themselves here).
        model.body.xRot += 0.5f * down;
        model.body.y += 3.2f * down;
        model.head.y += 4.2f * down;
        model.hat.copyFrom(model.head);
        model.rightArm.y += 3.2f * down;
        model.leftArm.y += 3.2f * down;
        model.rightLeg.z += 4 * down;
        model.leftLeg.z += 4 * down;
        float tremble = 0.05f * strain * Mth.sin((float) t * 2.9f);
        model.rightArm.xRot = Mth.lerp(up, Mth.lerp(down, model.rightArm.xRot, -0.75f - 0.35f * pull), -2.35f + 0.9f * toss + tremble);
        model.leftArm.xRot = Mth.lerp(up, Mth.lerp(down, model.leftArm.xRot, -0.7f - 0.35f * pull), -2.15f + 0.9f * toss - tremble);
        model.rightArm.yRot = Mth.lerp(up, Mth.lerp(down, model.rightArm.yRot, -0.25f), -0.1f + 0.9f * toss);
        model.leftArm.yRot = Mth.lerp(up, Mth.lerp(down, model.leftArm.yRot, 0.25f), 0.45f - 0.9f * toss);
    }

    // ---- The camera ----

    /** The view at this moment (CameraMixin). */
    public static DescentCutscene.View view(float partial) {
        BlockPos middle = DepthsView.middle();
        if (!active() || middle == null) {
            return null;
        }
        double t = ColossusFightView.since(partial);
        double out = smooth(t / 26), round = smooth((t - ColossusGrab.EYE + 6) / 22), home = smooth((t - ColossusGrab.HOME) / (ColossusGrab.LENGTH - 2 - ColossusGrab.HOME));
        Vec3 at = EYES.lerp(BESIDE, out).lerp(BEHIND, round).lerp(EYES, home);
        Vec3 atHand = new Vec3(0, 0.75, 0.8).subtract(at).normalize();
        Vec3 atEye = HuntPlace.FIRST.ball(0).subtract(stands).subtract(at).normalize();
        // Up at what comes down on them, and back once that is tossed away.
        double above = smooth((t - ColossusGrab.STARTS + 8) / 16) * (1 - smooth((t - ColossusGrab.TOSSED - 4) / 22));
        Vec3 atRocks = new Vec3(0, 4.4, 1.4).subtract(at).normalize();
        Vec3 way = atHand.lerp(atEye, round).lerp(atRocks, above * 0.85);
        Vec3 arena = Vec3.atBottomCenterOf(middle).add(stands);
        return DescentCutscene.look(arena.add(at), arena.add(at).add(way), t, Mth.lerp(partial, shakeBefore, shake), at.distanceTo(EYES) > 0.45);
    }

    /** Bars above and below like a film's; a flash as the thing wakes. */
    static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (!active()) {
            return;
        }
        double t = ColossusFightView.since(deltaTracker.getGameTimeDeltaPartialTick(false));
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        double flash = t < ColossusGrab.WAKES ? 0 : 0.45 * Math.max(0, 1 - (t - ColossusGrab.WAKES) / 9);
        if (flash > 0.01) {
            graphics.fill(0, 0, width, height, (int) (flash * 255) << 24 | 0xC49CFF);
        }
        int bar = (int) Math.round(height * 0.11 * smooth(t / 20) * (1 - smooth((t - ColossusGrab.LENGTH + 18) / 18)));
        if (bar > 0) {
            graphics.fill(0, 0, width, bar, 0xFF000000);
            graphics.fill(0, height - bar, width, height, 0xFF000000);
        }
    }

    private static double smooth(double t) {
        return DescentCutscene.smooth(t);
    }
}
