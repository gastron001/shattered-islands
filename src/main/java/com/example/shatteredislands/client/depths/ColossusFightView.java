package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ModEntities;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.boss.RelicColossusModel;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.ColossusStrike;
import com.example.shatteredislands.world.depths.ColossusStrike.Kind;
import com.example.shatteredislands.world.depths.DepthsShape;
import com.example.shatteredislands.world.depths.DescentPayloads;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * The fight with the Relic Colossus as the player sees it (the server runs it: world/depths/ColossusFight):
 * the ground each strike will hit, the limbs and the rocks that hit it, the player in the claw, the
 * colossus' eye following them, and the edge of the plaza, which the fight does not let them past.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class ColossusFightView {
    /** A strike on its way, {@code time} ticks in; its limb set out from {@code from}, its palm facing {@code fromPalm}. */
    private static final class Running {
        final ColossusStrike strike;
        final Vec3 from, fromPalm;
        final List<ColossusStrike.Rock> rocks;
        final List<ColossusStrike.Row> rows;
        int time;
        boolean caught;

        Running(ColossusStrike strike, Vec3 from, Vec3 fromPalm) {
            this.strike = strike;
            this.from = from;
            this.fromPalm = fromPalm;
            this.rocks = strike.rocks();
            this.rows = strike.rows();
        }

        double time(float partial) {
            return Math.max(0, time - 1 + partial);
        }
    }

    /** How long limbs take to go home when the fight is over, and the eye to narrow (ticks). */
    static final int WITHDRAW = 50;
    /** How far to each side the colossus goes after the player, at most (blocks). */
    private static final double LEAN = 11;
    /** How far open the eye stays after that. */
    private static final float DROOPING = 0.58f;
    private static final BlockState[] ROCKS = {Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.RAW_IRON_BLOCK.defaultBlockState(),
            Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.TUFF.defaultBlockState()};
    private static final BlockState[] EARTH = {Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.COARSE_DIRT.defaultBlockState(),
            Blocks.DEEPSLATE_BRICKS.defaultBlockState(), Blocks.TUFF.defaultBlockState(), Blocks.ROOTED_DIRT.defaultBlockState()};
    /** Blocks between two pieces of a row of earth. */
    private static final double EARTH_STEP = 1.5;
    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    /** In the dark of the cave past this, one is near enough to the colossus to see its legs. */
    private static final double LEGS_SEEN_Z = DepthsShape.MOUTH_Z - 16;

    /** A state of this client's own: the player has been dealt a deadly blow (DeathScene). */
    private static final int LOST = 3;

    /** 0, or what DescentPayloads.Fight says, or {@link #LOST}; and the ticks since it did. */
    private static int state, since;
    /** The ticks the player still has to survive. */
    private static int timeLeft;
    /** How far to the side the colossus hangs, following the player, and where its eye looks, in the arena; now and a tick ago. */
    private static double lean, leanBefore;
    private static Vec3 gaze = Vec3.ZERO, gazeBefore = Vec3.ZERO;
    private static final List<Running> strikes = new ArrayList<>();
    /** Where each limb was when the fight ended; null if it was at rest. */
    private static final Vec3[] left = new Vec3[2];
    /** And the way its palm faced, and how far the leg was laid down. */
    private static final Vec3[] leftPalm = {DOWN, DOWN};
    private static final double[] leftLaid = new double[2];
    /** How hard the camera shakes, now and a tick ago. */
    private static float shake, shakeBefore;
    private static int ticks;
    /** Drawn when the server does not show the client the real one, too far off for it. */
    private static RelicColossus standIn;
    private static RelicColossus real;

    private ColossusFightView() {}

    // ---- From the server ----

    public static void fight(DescentPayloads.Fight payload) {
        timeLeft = payload.left();
        if (payload.state() == DescentPayloads.Fight.TIME) {
            return;
        }
        if (payload.state() == DescentPayloads.Fight.OVER) {
            leaveLimbs();
            sound(new Vec3(0, 14, DepthsShape.LAIR_Z + 20), SoundEvents.BEACON_DEACTIVATE, 6, 0.5f);
        } else {
            clear();
            sound(new Vec3(0, 14, DepthsShape.LAIR_Z + 20), SoundEvents.WARDEN_ROAR, 6, 0.6f);
        }
        strikes.clear();
        state = payload.state();
        since = 0;
    }

    private static void leaveLimbs() {
        for (int limb = 0; limb < 2; limb++) {
            left[limb] = foot(limb, 1);
            leftPalm[limb] = palm(limb, 1);
            leftLaid[limb] = laid(limb, 1);
        }
    }

    /** The player is down: the colossus draws back its limbs, and watches. */
    static void lost() {
        if (state == DescentPayloads.Fight.ON) {
            leaveLimbs();
            strikes.clear();
            state = LOST;
            since = 0;
        }
    }

    public static void strike(ColossusStrike strike) {
        if (state != DescentPayloads.Fight.ON) {
            return;
        }
        if (!strike.kind().limbed()) {
            strikes.add(new Running(strike, Vec3.ZERO, DOWN));
            sound(new Vec3(0, 14, DepthsShape.MOUTH_Z), SoundEvents.BEACON_POWER_SELECT, 6, 0.5f);
            return;
        }
        Vec3 from = foot(strike.limb(), 1), palm = palm(strike.limb(), 1);
        strikes.removeIf(running -> running.strike.kind().limbed() && running.strike.limb() == strike.limb() && !running.strike.kind().lasting());
        strikes.add(new Running(strike, from == null ? ColossusStrike.rest(strike.limb()) : from, palm));
        sound(from == null ? ColossusStrike.rest(strike.limb()) : from, SoundEvents.PISTON_EXTEND, 5, 0.5f);
        sound(new Vec3(0, 14, DepthsShape.MOUTH_Z), SoundEvents.IRON_GOLEM_REPAIR, 4, strike.kind() == Kind.SWAT ? 0.9f : 0.5f);
    }

    public static void caught(DescentPayloads.Caught payload) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (Running running : strikes) {
            if (running.strike.id() == payload.id() && player != null) {
                running.caught = true;
                // Both clocks tell the same time from here on.
                running.time = Math.max(running.time, payload.time());
                player.getAbilities().flying = false;
                sound(running.strike.held(), SoundEvents.CHAIN_PLACE, 3, 0.5f);
            }
        }
    }

    static void clear() {
        state = 0;
        strikes.clear();
        left[0] = left[1] = null;
        shake = shakeBefore = 0;
        standIn = real = null;
        lean = leanBefore = 0;
        gaze = gazeBefore = Vec3.ZERO;
    }

    /** Whether the fight is on, or has been survived. */
    static boolean on() {
        return state == DescentPayloads.Fight.ON;
    }

    static boolean over() {
        return state == DescentPayloads.Fight.OVER;
    }

    /** The ticks since it began, or since it was over. */
    static double since(float partial) {
        return Math.max(0, since - 1 + partial);
    }

    static double timeLeft(float partial) {
        return Math.max(0, timeLeft + 1 - partial);
    }

    /** How far to the side the colossus has gone after the player, -1 to 1. */
    static double leaning(float partial) {
        return Mth.lerp(partial, leanBefore, lean) / LEAN;
    }

    /** Whether it has its eye on the player: in the fight, and until it has said what it has to say. */
    private static boolean watching() {
        return fighting() || over() && since < ColossusHud.SPOKEN;
    }

    /** It moves along with the player in the dark, and its eye turns after them, both a little behind. */
    private static void follow(LocalPlayer player) {
        leanBefore = lean;
        gazeBefore = gaze;
        Vec3 at = player.getEyePosition().subtract(Vec3.atBottomCenterOf(DepthsView.middle()));
        lean += ((watching() ? Mth.clamp(at.x * 0.5, -LEAN, LEAN) : 0) - lean) * 0.09;
        gaze = gaze.lerp(watching() ? at : Vec3.ZERO, 0.2);
    }

    static boolean fighting() {
        return state == DescentPayloads.Fight.ON || state == LOST;
    }

    // ---- Going on ----

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (state == 0 || minecraft.isPaused()) {
            return;
        }
        LocalPlayer player = minecraft.player;
        if (minecraft.level == null || player == null || DepthsView.middle() == null) {
            clear();
            return;
        }
        ticks++;
        since++;
        if (on()) {
            timeLeft = Math.max(0, timeLeft - 1);
        }
        follow(player);
        ColossusHud.tick(player, since);
        shakeBefore = shake;
        shake = Math.max(0, shake * 0.88f - 0.02f);
        for (Iterator<Running> it = strikes.iterator(); it.hasNext(); ) {
            Running running = it.next();
            running.time++;
            happen(minecraft.level, player, running);
            if (running.caught) {
                hold(player, running);
            }
            if (running.time >= running.strike.ends(running.caught)) {
                it.remove();
            }
        }
        findColossus(minecraft.level);
    }

    /** What is seen and heard of a strike at this tick. */
    private static void happen(ClientLevel level, LocalPlayer player, Running running) {
        ColossusStrike strike = running.strike;
        int time = running.time, lands = strike.lands();
        Vec3 foot = strike.foot(time, running.from, running.caught);
        switch (strike.kind()) {
            case STOMP, CATCH -> {
                if (time == lands) {
                    boolean stomp = strike.kind() == Kind.STOMP;
                    sound(foot, stomp ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.IRON_GOLEM_ATTACK, 5, 0.6f);
                    if (strike.y() < 1) {
                        burst(level, foot, stomp ? 90 : 45, stomp ? 0.5 : 0.35);
                        shake(player, foot, stomp ? 1.3f : 0.6f);
                    }
                }
            }
            case QUAKE -> {
                if (time == lands) {
                    sound(foot, SoundEvents.MACE_SMASH_GROUND_HEAVY, 6, 0.5f);
                    sound(foot, SoundEvents.GENERIC_EXPLODE.value(), 4, 0.5f);
                    burst(level, foot, 90, 0.5);
                    shake(player, foot, 1.3f);
                } else if (time > lands && time <= strike.struck()) {
                    double along = strike.rowsAt(time);
                    for (ColossusStrike.Row row : running.rows) {
                        if (along > row.length()) {
                            continue;
                        }
                        Vec3 at = row.at(along);
                        burst(level, at, 5, 0.22);
                        if (time % 3 == 0) {
                            sound(at, SoundEvents.DEEPSLATE_BREAK, 2, 0.5f);
                        }
                        shake(player, at, 0.3f);
                    }
                }
            }
            case SWEEP, SWAT, REAP -> {
                if (time == lands) {
                    sound(foot, SoundEvents.RAVAGER_ATTACK, 5, 0.5f);
                    shake(player, foot, 0.5f);
                }
                if (time > lands && time <= strike.struck()) {
                    burst(level, foot, 14, 0.25);
                    if (strike.kind().lies()) {
                        // All along the leg.
                        Vec3 mouth = new Vec3(foot.x * 0.4, 0, DepthsShape.MOUTH_Z + 6);
                        for (double on = 0; on < 1; on += 0.2) {
                            burst(level, mouth.lerp(foot.multiply(1, 0, 1), on), 6, 0.2);
                        }
                    }
                    if ((time - lands) % 4 == 1) {
                        sound(foot, SoundEvents.PLAYER_ATTACK_SWEEP, 4, 0.5f);
                        sound(foot, SoundEvents.DEEPSLATE_BREAK, 4, 0.5f);
                    }
                }
            }
            case DEBRIS -> {
                for (ColossusStrike.Rock rock : running.rocks) {
                    if (time == rock.risesAt() + 1) {
                        sound(rock.ground(), SoundEvents.DEEPSLATE_BREAK, 4, 0.5f);
                        burst(level, rock.ground().add(0, 1.5, 0), 20, 0.25);
                    }
                    if (time < rock.leaves()) {
                        magnetic(level, rock.at(time));
                    }
                    if (time == rock.leaves()) {
                        sound(rock.start(), SoundEvents.WITHER_SHOOT, 3, 0.5f);
                    } else if (time == rock.lands()) {
                        sound(rock.end(), SoundEvents.GENERIC_EXPLODE.value(), 2, 0.9f);
                        burst(level, rock.end(), 35, 0.3);
                        shake(player, rock.end(), 0.5f);
                    }
                }
            }
        }
    }

    /** Sparks drawn in around a rock that hangs in the air, and from the cave toward it. */
    private static void magnetic(ClientLevel level, Vec3 rock) {
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle()), at = middle.add(rock).add(0, 1, 0);
        Vec3 eye = middle.add(0, 14, DepthsShape.MOUTH_Z - 2);
        for (int i = 0; i < 3; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2, x = Math.cos(angle) * 2.6, y = level.random.nextDouble() * 4 - 2, z = Math.sin(angle) * 2.6;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, at.x + x, at.y + y, at.z + z, -x * 0.6, -y * 0.6, -z * 0.6);
        }
        Vec3 on = eye.lerp(at, level.random.nextDouble());
        level.addParticle(ParticleTypes.WITCH, true, on.x, on.y + level.random.nextGaussian() * 0.4, on.z, 0, 0, 0);
    }

    /** In the claw, and at last thrown out of it. */
    private static void hold(LocalPlayer player, Running running) {
        ColossusStrike strike = running.strike;
        if (running.time > strike.throwsAt() || !player.isAlive()) {
            return;
        }
        if (running.time == strike.throwsAt()) {
            player.setDeltaMovement(strike.throwSpeed());
            sound(strike.held(), SoundEvents.PLAYER_ATTACK_SWEEP, 3, 0.6f);
            return;
        }
        // Their middle in the palm.
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle()).add(0, -0.9, 0);
        Vec3 before = middle.add(strike.foot(running.time - 1, running.from, true)), now = middle.add(strike.foot(running.time, running.from, true));
        player.setPos(now);
        player.xo = player.xOld = before.x;
        player.yo = player.yOld = before.y;
        player.zo = player.zOld = before.z;
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    private static boolean held() {
        return strikes.stream().anyMatch(running -> running.caught && running.time < running.strike.throwsAt());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onMovementInput(MovementInputUpdateEvent event) {
        if (state != 0 && held()) {
            Input input = event.getInput();
            input.forwardImpulse = 0;
            input.leftImpulse = 0;
            input.up = input.down = input.left = input.right = false;
            input.jumping = false;
            input.shiftKeyDown = false;
        }
    }

    private static void sound(Vec3 at, SoundEvent sound, float volume, float pitch) {
        ClientLevel level = Minecraft.getInstance().level;
        BlockPos middle = DepthsView.middle();
        if (level != null && middle != null) {
            level.playLocalSound(middle.getX() + 0.5 + at.x, middle.getY() + at.y, middle.getZ() + 0.5 + at.z, sound, SoundSource.HOSTILE,
                    volume, pitch * (0.95f + level.random.nextFloat() * 0.1f), false);
        }
    }

    private static void burst(ClientLevel level, Vec3 at, int count, double speed) {
        Vec3 from = Vec3.atBottomCenterOf(DepthsView.middle()).add(at);
        for (int i = 0; i < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2, out = level.random.nextDouble() * 3, fast = speed * (0.3 + level.random.nextDouble());
            level.addParticle(i % 6 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE
                            : new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE_BRICKS.defaultBlockState()),
                    from.x + Math.cos(angle) * out, from.y + 0.2, from.z + Math.sin(angle) * out,
                    Math.cos(angle) * fast * (i % 6 == 0 ? 0.2 : 1), i % 6 == 0 ? 0.03 : fast, Math.sin(angle) * fast * (i % 6 == 0 ? 0.2 : 1));
        }
    }

    private static void shake(LocalPlayer player, Vec3 at, float hard) {
        double far = player.position().distanceTo(Vec3.atBottomCenterOf(DepthsView.middle()).add(at));
        shake = Math.max(shake, hard * (float) Mth.clamp(1.2 - far / 40, 0.1, 1));
    }

    @SubscribeEvent
    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (state == 0 || shake <= 0 && shakeBefore <= 0 || DescentCutscene.handsOff()) {
            return;
        }
        float partial = (float) event.getPartialTick(), hard = Mth.lerp(partial, shakeBefore, shake), t = ticks + partial;
        event.setPitch(event.getPitch() + hard * 2.2f * Mth.sin(t * 3.9f));
        event.setYaw(event.getYaw() + hard * 1.5f * Mth.sin(t * 2.7f + 1));
        event.setRoll(event.getRoll() + hard * 1.5f * Mth.sin(t * 3.3f + 2));
    }

    // ---- The colossus ----

    /** Where a limb's foot is, in the arena; null when it is at rest. */
    private static Vec3 foot(int limb, float partial) {
        if (state == DescentPayloads.Fight.OVER || state == LOST) {
            return left[limb] == null || since > WITHDRAW ? null
                    : left[limb].lerp(ColossusStrike.rest(limb), smooth((since - 1 + partial) / WITHDRAW));
        }
        Running running = running(limb);
        return running == null || running.strike.home(running.time(partial), running.caught) ? null
                : running.strike.foot(running.time(partial), running.from, running.caught);
    }

    /** The way its sole or its palm faces, in the arena. */
    private static Vec3 palm(int limb, float partial) {
        if (state == DescentPayloads.Fight.OVER || state == LOST) {
            Vec3 way = leftPalm[limb].lerp(DOWN, smooth((since - 1 + partial) / WITHDRAW));
            return way.lengthSqr() < 1e-4 ? DOWN : way.normalize();
        }
        Running running = running(limb);
        return running == null ? DOWN : running.strike.palm(running.time(partial), running.fromPalm, running.caught);
    }

    /** How far the leg lies along the ground. */
    private static double laid(int limb, float partial) {
        if (state == DescentPayloads.Fight.OVER || state == LOST) {
            return leftLaid[limb] * (1 - smooth((since - 1 + partial) / WITHDRAW));
        }
        Running running = running(limb);
        return running == null ? 0 : running.strike.laid(running.time(partial));
    }

    /** What the limb is doing: the last thing it was told. */
    private static Running running(int limb) {
        for (int i = strikes.size() - 1; i >= 0; i--) {
            if (strikes.get(i).strike.kind().limbed() && strikes.get(i).strike.limb() == limb) {
                return strikes.get(i);
            }
        }
        return null;
    }

    /** How far the claw is closed. */
    private static float grip(int limb, float partial) {
        Running running = running(limb);
        if (running == null || running.strike.kind() != Kind.CATCH) {
            return 0;
        }
        double t = running.time(partial);
        int lands = running.strike.lands(), opens = running.caught ? running.strike.throwsAt() : lands + 10;
        double wide = smooth((t - 6) / 12) * (1 - smooth((t - lands + 4) / 3)), shut = smooth((t - lands + 2) / 3) * (1 - smooth((t - opens) / 3));
        return (float) (shut - 0.6 * wide);
    }

    /** Poses the model for a colossus (RelicColossusModel#setupAnim): only the one of this arena, in its lair, moves. */
    public static void pose(RelicColossusModel model, RelicColossus colossus) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockPos middle = DepthsView.middle();
        Vec3 lair = middle == null ? null : Vec3.atBottomCenterOf(middle).add(0, 0, DepthsShape.LAIR_Z);
        boolean here = lair != null && minecraft.level != null && colossus.position().distanceToSqr(lair) < 9;
        // In its cave nothing is seen of the legs it has drawn in, unless one goes in there to look.
        model.hideLegs(here && minecraft.gameRenderer.getMainCamera().getPosition().z - middle.getZ() > LEGS_SEEN_Z);
        if (state == 0 || !here) {
            model.setLean(0);
            model.setLids(1);
            model.lookAt(null);
            model.resetFeet();
            model.setLighting(null);
            return;
        }
        float partial = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        model.setLean((float) Mth.lerp(partial, leanBefore, lean) * 16);
        model.setLids(eyeOpen(partial));
        model.lookAt(inModel(gazeBefore.lerp(gaze, partial).add(0, 0, -DepthsShape.LAIR_Z)));
        for (int limb = 0; limb < 2; limb++) {
            Vec3 foot = foot(limb, partial);
            model.setFoot(limb, foot == null ? null : inModel(foot.add(0, 0, -DepthsShape.LAIR_Z)), inModel(palm(limb, partial)).normalize(),
                    grip(limb, partial), (float) laid(limb, partial));
        }
        ClientLevel level = minecraft.level;
        model.setLighting(point -> LevelRenderer.getLightColor(level,
                BlockPos.containing(lair.x + point.x / 16, lair.y - point.y / 16, lair.z - point.z / 16)));
    }

    /** From blocks away from the colossus, which looks toward +z, to a point of its model. */
    private static Vector3f inModel(Vec3 at) {
        return new Vector3f((float) (at.x * 16), (float) (-at.y * 16), (float) (-at.z * 16));
    }

    /** How far open its eye is: it narrows once it has been outlasted. */
    static float eyeOpen(float partial) {
        return state == DescentPayloads.Fight.OVER ? Mth.lerp((float) smooth((since + partial) / WITHDRAW), 1, DROOPING) : 1;
    }

    /** Whether this one is drawn here ({@link #onRender}) and not by the game. */
    public static boolean draws(RelicColossus colossus) {
        return state != 0 && colossus == real && DepthsView.middle() != null && DepthsView.active();
    }

    static RelicColossus standIn() {
        return standIn;
    }

    /** Sees to it that the limbs are drawn even when their box is out of sight, and the colossus when it is not there. */
    private static void findColossus(ClientLevel level) {
        Vec3 lair = Vec3.atBottomCenterOf(DepthsView.middle()).add(0, 0, DepthsShape.LAIR_Z);
        real = level.getEntitiesOfClass(RelicColossus.class, AABB.ofSize(lair, 4, 4, 4)).stream().findFirst().orElse(null);
        if (real != null) {
            real.noCulling = true;
            real.setHidden(false);  // the server may be too far from it to say so
            standIn = null;
        } else if (standIn == null && (standIn = ModEntities.RELIC_COLOSSUS.get().create(level)) != null) {
            standIn.moveTo(lair.x, lair.y, lair.z, 0, 0);
            standIn.setYBodyRot(0);
            standIn.setYHeadRot(0);
            standIn.yBodyRotO = standIn.yHeadRotO = 0;
        }
    }

    // ---- The rocks ----

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        BlockPos middle = DepthsView.middle();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || state == 0 || middle == null || !DepthsView.active()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        // Not by the game: it draws nobody who is in a part of the world it has not built yet, as the lair may be
        // behind the player; and the fog is thinner for the colossus and what it flings (see CaveFront).
        buffers.endBatch();
        float[] fog = CaveFront.thinFog(CaveFront.COLOSSUS_TO);
        RelicColossus colossus = real != null ? real : standIn;
        if (colossus != null) {
            minecraft.getEntityRenderDispatcher().render(colossus, colossus.getX() - camera.x, colossus.getY() - camera.y, colossus.getZ() - camera.z,
                    0, partial, pose, buffers, minecraft.getEntityRenderDispatcher().getPackedLightCoords(colossus, partial));
        }
        for (Running running : strikes) {
            double t = running.time(partial);
            for (int i = 0; i < running.rocks.size(); i++) {
                ColossusStrike.Rock rock = running.rocks.get(i);
                if (t < rock.risesAt() || t >= rock.lands()) {
                    continue;
                }
                Vec3 at = Vec3.atBottomCenterOf(middle).add(rock.at(t)).add(0, 1, 0);
                int light = LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.x, Math.max(at.y, middle.getY()), at.z));
                // It only turns fast once it flies.
                double turned = 0.2 * Math.min(t, rock.leaves()) + Math.max(0, t - rock.leaves());
                pose.pushPose();
                pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
                pose.mulPose(Axis.XP.rotationDegrees((float) turned * (9 + i)));
                pose.mulPose(Axis.ZP.rotationDegrees((float) turned * 5 + i * 50));
                // A big lump with two smaller ones stuck to it.
                lump(minecraft, pose, buffers, ROCKS[i % ROCKS.length], light, 0, 0, 0, 2.3f, 0);
                lump(minecraft, pose, buffers, ROCKS[(i + 1) % ROCKS.length], light, 0.9f, 0.6f, 0.3f, 1.5f, 35);
                lump(minecraft, pose, buffers, ROCKS[(i + 2) % ROCKS.length], light, -0.8f, -0.5f, 0.6f, 1.4f, 60);
                pose.popPose();
            }
        }
        buffers.endBatch();
        CaveFront.fogAgain(fog);
        for (Running running : strikes) {
            double t = running.time(partial);
            for (int i = 0; i < running.rows.size(); i++) {
                earth(minecraft, pose, buffers, Vec3.atBottomCenterOf(middle), camera, running.strike, running.rows.get(i), i, t);
            }
        }
        buffers.endBatch();
    }

    /** A jagged line of violet light between two points (from the camera), another one at every {@code turn}. */
    private static void arc(VertexConsumer buffer, Matrix4f matrix, Vec3 from, Vec3 to, int number, int turn, float strong) {
        Random random = new Random(number * 7919L + turn * 104729L);
        int pieces = 9;
        Vec3 last = from;
        for (int i = 1; i <= pieces; i++) {
            double on = i / (double) pieces, wild = i == pieces ? 0 : 1.6;
            Vec3 next = from.lerp(to, on).add((random.nextDouble() - 0.5) * wild, (random.nextDouble() - 0.5) * wild + 3 * on * (1 - on), (random.nextDouble() - 0.5) * wild);
            // Turned to the camera: a wide faint band with a thin bright one in it.
            Vec3 wide = next.subtract(last).cross(last).normalize();
            ribbon(buffer, matrix, last, next, wide.scale(0.28), 0.45f, 0.2f, 0.9f, 0.3f * strong);
            ribbon(buffer, matrix, last, next, wide.scale(0.08), 0.85f, 0.7f, 1, 0.9f * strong);
            last = next;
        }
    }

    private static void ribbon(VertexConsumer buffer, Matrix4f matrix, Vec3 from, Vec3 to, Vec3 wide, float r, float g, float b, float alpha) {
        for (Vec3 at : new Vec3[] {from.subtract(wide), from.add(wide), to.add(wide), to.subtract(wide)}) {
            buffer.addVertex(matrix, (float) at.x, (float) at.y, (float) at.z).setColor(r, g, b, alpha);
        }
    }

    /** A row of earth, as much of it as stands at {@code t}: jagged pieces that shoot up, stay a moment, and sink. */
    private static void earth(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 middle, Vec3 camera,
                              ColossusStrike strike, ColossusStrike.Row row, int number, double t) {
        double first = strike.rowsAt(0);
        for (int i = 0; first + i * EARTH_STEP <= row.length(); i++) {
            double along = first + i * EARTH_STEP, age = t - strike.lands() - (along - first) / ColossusStrike.ROW_SPEED;
            if (age <= 0 || age >= ColossusStrike.ROW_STANDS) {
                continue;
            }
            double up = smooth(age / 3) * (1 - smooth((age - 13) / (ColossusStrike.ROW_STANDS - 13)));
            // Always the same for the same piece.
            int pick = Math.floorMod((i * 31 + number * 17) * 7919, 1000);
            float tall = 1.9f + pick % 10 * 0.13f, aside = (pick / 10 % 10 - 4.5f) * 0.09f;
            Vec3 at = middle.add(row.at(along)).add(row.dz() * aside, 0, -row.dx() * aside);
            int light = LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.x, at.y + 1, at.z));
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y + (up - 1) * (tall + 0.6), at.z - camera.z);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(row.dx(), row.dz())));
            // Leaning the way the row runs, with a smaller piece to each side.
            pose.mulPose(Axis.XP.rotationDegrees(18 + pick % 17));
            pose.mulPose(Axis.YP.rotationDegrees(pick % 90));
            lump(minecraft, pose, buffers, EARTH[pick % EARTH.length], light, 0, tall * 0.35f, 0, 1.5f, 0);
            lump(minecraft, pose, buffers, EARTH[(pick + 1) % EARTH.length], light, 0, tall * 0.8f, 0, 0.95f, 40);
            lump(minecraft, pose, buffers, EARTH[(pick + 2) % EARTH.length], light, 0.95f, tall * 0.15f, 0.2f, 1.05f, 25);
            lump(minecraft, pose, buffers, EARTH[(pick + 3) % EARTH.length], light, -0.95f, tall * 0.1f, -0.2f, 1.1f, 65);
            pose.popPose();
        }
    }

    private static void lump(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, BlockState block, int light,
                             float x, float y, float z, float size, float turn) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        pose.scale(size, size, size);
        pose.translate(-0.5f, -0.5f, -0.5f);
        minecraft.getBlockRenderer().renderSingleBlock(block, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    // ---- The ground ----

    /** Where the strikes will land, filling up until they do, and the edge of the plaza. Called by DepthsView, which has set up the drawing. */
    static void renderGround(Matrix4f matrix, float x, float y, float z, float partial) {
        if (!fighting()) {
            return;
        }
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (Running running : strikes) {
            ColossusStrike strike = running.strike;
            double t = running.time(partial);
            if (strike.kind() == Kind.DEBRIS) {
                for (ColossusStrike.Rock rock : running.rocks) {
                    // Once it hangs there, about to be flung.
                    int shows = ColossusStrike.ROCK_RISE / 2;
                    if (t > shows && t < rock.lands()) {
                        zone(buffer, matrix, x, y, z, new ColossusStrike.Zone(rock.end().x, rock.end().z, 0, ColossusStrike.ROCK_RADIUS, -Math.PI, Math.PI),
                                0, (t - shows) / (rock.lands() - shows), t - shows);
                    }
                }
                // What pulls at them, out of the dark; here, as the fog would hide it.
                Vec3 eye = new Vec3(x, y + 14, z + DepthsShape.MOUTH_Z - 1);
                for (int i = 0; i < running.rocks.size(); i++) {
                    ColossusStrike.Rock rock = running.rocks.get(i);
                    float strong = (float) (smooth((t - rock.risesAt()) / 5) * (1 - smooth((t - rock.leaves()) / 3)));
                    if (strong > 0) {
                        Vec3 at = rock.at(t).add(x, y + 1, z);
                        arc(buffer, matrix, eye, at, i, ticks / 2, strong);
                        arc(buffer, matrix, eye, at, i + 50, (ticks + 1) / 2, strong * 0.6f);
                    }
                }
            } else if (strike.kind() == Kind.QUAKE) {
                if (t < strike.lands()) {
                    zone(buffer, matrix, x, y, z, strike.zone(), 0, t / strike.lands(), t);
                }
                for (ColossusStrike.Row row : running.rows) {
                    strip(buffer, matrix, x, y, z, row, ColossusStrike.ROW_HALF, strike.rowsAt(t), t / strike.lands(), t);
                }
            } else if (strike.kind() == Kind.CATCH) {
                if (t < strike.lands()) {
                    strip(buffer, matrix, x, y, z, strike.grab(), ColossusStrike.GRAB_HALF, 0, t / strike.lands(), t);
                    if (strike.y() > 1) {
                        strip(buffer, matrix, x, y + strike.y(), z, strike.grab(), ColossusStrike.GRAB_HALF, 0, t / strike.lands(), t);
                    }
                }
            } else if (t < strike.struck()) {
                boolean swings = strike.kind().sweeps();
                zone(buffer, matrix, x, y, z, strike.zone(), swings ? strike.limb() == 0 ? 1 : -1 : 0, t / strike.lands(), t);
            }
        }
        edge(buffer, matrix, x, y, z);
        var mesh = buffer.build();
        if (mesh != null) {
            RenderSystem.disableCull();
            BufferUploader.drawWithShader(mesh);
        }
    }

    /**
     * A zone on the ground: dim all over, brighter where it has filled, with a bright rim.
     *
     * @param swing 0 if it fills from its middle out; else the side it is swung over from (1: toward +x)
     * @param full  how far it has filled, 0 to 1; at 1 it hits
     */
    private static void zone(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, ColossusStrike.Zone zone, int swing, double full, double t) {
        full = Mth.clamp(full, 0, 1);
        float shown = (float) Mth.clamp(t / 4, 0, 1), flash = (float) smooth((full - 0.75) / 0.25);
        float dim = 0.2f * shown, bright = (0.3f + 0.2f * flash) * shown, rim = 0.85f * shown;
        double from = zone.from(), to = zone.to(), inner = zone.inner(), outer = zone.outer(), edge = 0.22;
        y += 0.06f;
        ring(buffer, matrix, x, y, z, zone, inner, outer, from, to, dim, flash);
        if (swing == 0) {
            ring(buffer, matrix, x, y + 0.01f, z, zone, inner, inner + (outer - inner) * full, from, to, bright, flash);
        } else {
            double width = (to - from) * full;
            ring(buffer, matrix, x, y + 0.01f, z, zone, inner, outer, swing > 0 ? to - width : from, swing > 0 ? to : from + width, bright, flash);
        }
        ring(buffer, matrix, x, y + 0.02f, z, zone, outer - edge, outer, from, to, rim, flash);
        if (!zone.round()) {
            ring(buffer, matrix, x, y + 0.02f, z, zone, inner, inner + edge, from, to, rim, flash);
            double thin = edge / outer;
            ring(buffer, matrix, x, y + 0.02f, z, zone, inner, outer, from, from + thin, rim, flash);
            ring(buffer, matrix, x, y + 0.02f, z, zone, inner, outer, to - thin, to, rim, flash);
        }
    }

    /** A line on the ground, as a zone: where a row of earth will break out, from where it already has, on; or where the claw darts. */
    private static void strip(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, ColossusStrike.Row row,
                              double half, double from, double full, double t) {
        full = Mth.clamp(full, 0, 1);
        if (from >= row.length()) {
            return;
        }
        float shown = (float) Mth.clamp(t / 4, 0, 1), flash = (float) smooth((full - 0.75) / 0.25);
        double edge = 0.2;
        y += 0.06f;
        bar(buffer, matrix, x, y, z, row, from, row.length(), -half, half, 0.2f * shown, flash);
        bar(buffer, matrix, x, y + 0.01f, z, row, from, from + (row.length() - from) * full, -half, half, (0.3f + 0.2f * flash) * shown, flash);
        bar(buffer, matrix, x, y + 0.02f, z, row, from, row.length(), -half, edge - half, 0.85f * shown, flash);
        bar(buffer, matrix, x, y + 0.02f, z, row, from, row.length(), half - edge, half, 0.85f * shown, flash);
        bar(buffer, matrix, x, y + 0.02f, z, row, from, from + edge, -half, half, 0.85f * shown, flash);
        bar(buffer, matrix, x, y + 0.02f, z, row, row.length() - edge, row.length(), -half, half, 0.85f * shown, flash);
    }

    private static void bar(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, ColossusStrike.Row row,
                            double from, double to, double left, double right, float alpha, float flash) {
        double[][] corners = {{from, left}, {from, right}, {to, right}, {to, left}};
        for (double[] corner : corners) {
            buffer.addVertex(matrix, (float) (x + row.x() + row.dx() * corner[0] + row.dz() * corner[1]), y,
                    (float) (z + row.z() + row.dz() * corner[0] - row.dx() * corner[1])).setColor(1, 0.2f + 0.25f * flash, 0.06f, alpha);
        }
    }

    private static void ring(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, ColossusStrike.Zone zone,
                             double inner, double outer, double from, double to, float alpha, float flash) {
        if (to - from < 1e-5 || outer - inner < 1e-5) {
            return;
        }
        int pieces = Mth.clamp((int) Math.ceil((to - from) * outer / 1.2), 1, 96);
        float r = 1, g = 0.2f + 0.25f * flash, b = 0.06f;
        float cx = x + (float) zone.x(), cz = z + (float) zone.z();
        for (int i = 0; i < pieces; i++) {
            double a0 = from + (to - from) * i / pieces, a1 = from + (to - from) * (i + 1) / pieces;
            float s0 = (float) Math.sin(a0), c0 = (float) Math.cos(a0), s1 = (float) Math.sin(a1), c1 = (float) Math.cos(a1);
            float in = (float) inner, out = (float) outer;
            buffer.addVertex(matrix, cx + s0 * in, y, cz + c0 * in).setColor(r, g, b, alpha);
            buffer.addVertex(matrix, cx + s0 * out, y, cz + c0 * out).setColor(r, g, b, alpha);
            buffer.addVertex(matrix, cx + s1 * out, y, cz + c1 * out).setColor(r, g, b, alpha);
            buffer.addVertex(matrix, cx + s1 * in, y, cz + c1 * in).setColor(r, g, b, alpha);
        }
    }

    /** A low wall of purple light where the player cannot go on, seen only from near it. */
    private static void edge(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z) {
        int pieces = 96;
        float radius = (float) ColossusStrike.BOUND + 1.2f, high = 5;
        for (int i = 0; i < pieces; i++) {
            float a0 = i * Mth.TWO_PI / pieces, a1 = (i + 1) * Mth.TWO_PI / pieces;
            float x0 = x + Mth.sin(a0) * radius, z0 = z + Mth.cos(a0) * radius, x1 = x + Mth.sin(a1) * radius, z1 = z + Mth.cos(a1) * radius;
            // The camera is at 0, 0.
            float alpha0 = 0.5f * Mth.clamp(1 - Mth.sqrt(x0 * x0 + z0 * z0) / 13, 0, 1), alpha1 = 0.5f * Mth.clamp(1 - Mth.sqrt(x1 * x1 + z1 * z1) / 13, 0, 1);
            if (alpha0 <= 0 && alpha1 <= 0) {
                continue;
            }
            float r = 0.66f, g = 0.34f, b = 1;
            buffer.addVertex(matrix, x0, y, z0).setColor(r, g, b, alpha0);
            buffer.addVertex(matrix, x1, y, z1).setColor(r, g, b, alpha1);
            buffer.addVertex(matrix, x1, y + high, z1).setColor(r, g, b, 0);
            buffer.addVertex(matrix, x0, y + high, z0).setColor(r, g, b, 0);
        }
    }

    private static double smooth(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
