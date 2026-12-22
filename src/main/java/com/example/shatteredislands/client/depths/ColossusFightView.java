package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ModEntities;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.boss.RelicColossusModel;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.ColossusFight;
import com.example.shatteredislands.world.depths.ColossusGrab;
import com.example.shatteredislands.world.depths.ColossusRise;
import com.example.shatteredislands.world.depths.ColossusStrike;
import com.example.shatteredislands.world.depths.ColossusStrike.Kind;
import com.example.shatteredislands.world.depths.ColossusStrike.Stance;
import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.client.boss.RelicColossusRenderer;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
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
 * colossus' eye following them, and the edge of the plaza, which the fight does not let them past; then the
 * colossus coming out of its cave (world/depths/ColossusRise, filmed by RiseScene).
 *
 * <p>While it is in its cave, nothing of it but its eye is seen from outside, and the limbs it reaches out with.
 *
 * <p>In the second phase it stands in the flattened ruins it leapt into ({@link #second}), where the fog is thinner:
 * it is drawn where and as its strikes say, on four legs, turning, slamming down, spinning as a disc that glows
 * hotter at its edge (the way it will go shown on the ground ahead of it), its cooling module out of its back; and
 * at the end flung further into the ruins, where it lies in the smoke, one manipulator left behind. The third phase,
 * once that is picked up (GrabScene), is HuntView's.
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
    /** How high the ball's middle is over where it stands, and how far out its shell is (blocks). */
    private static final double BALL = 226 / 16.0, SHELL = 7.4;
    /** In the dark of the cave past this, one is near enough to the colossus to see its legs. */
    private static final double LEGS_SEEN_Z = DepthsShape.MOUTH_Z - 16;

    /** A state of this client's own: the player has been dealt a deadly blow (DeathScene). */
    private static final int LOST = 3;
    /** Another: the fourth phase, all of which StormView does. */
    private static final int STORM = 5;
    /** How near the lair, or the middle, a colossus must be to be the one of this fight. */
    private static final double FIND = 4;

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
    /** The second phase: whether it has begun; where the colossus stands; how often its module has been hit. */
    private static boolean second;
    private static Stance stance = Stance.standing(0, 0, 0);
    private static int moduleHits;
    /** Its last spin, once it has ended it in the ruins; where its claw lies (from the middle), and which way. */
    private static ColossusStrike finale;
    private static Vec3 manipulator;
    private static float manipulatorYaw;
    /** Ticks since it burst against the edge of the arena and was flung (the smoke there), or below 0; and where. */
    private static int fallen = -1;
    private static Vec3 impact;
    /** Ticks since the dust of its landing began to settle over the flattened city (the fog thinning), or below 0. */
    private static int cleared = -1;
    /** How much further the fog lets one see once the city is flattened (blocks). */
    private static final float CLEARER = 96;
    /** When its cooling module was last hit (in {@link #ticks}): it is drawn in at once, and comes out again. */
    private static int moduleHitAt = -1000;
    /** How far ahead the way the disc goes is shown (ticks), and between two points of it. */
    private static final int PATH_AHEAD = 70, PATH_STEP = 2;

    private ColossusFightView() {}

    // ---- From the server ----

    public static void fight(DescentPayloads.Fight payload) {
        timeLeft = payload.left();
        if (payload.state() == DescentPayloads.Fight.TIME) {
            return;
        }
        if (payload.state() == DescentPayloads.Fight.MODULE) {
            moduleHits = payload.left();
            moduleHitAt = ticks;
            // Hit once, it is done cooling: the module goes in and the lid shuts over it (as on the server).
            for (Running running : strikes) {
                if (running.strike.kind() == Kind.SPIN && !running.strike.doomed()) {
                    running.time = Math.max(running.time, ColossusStrike.MODULE_IN);
                }
            }
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                shake = Math.max(shake, moduleHits >= 3 ? 1.2f : 0.5f);
            }
            return;
        }
        if (payload.state() == DescentPayloads.Fight.DONE) {
            state = DescentPayloads.Fight.DONE;
            HuntView.done();
            StormView.clear();
            return;
        }
        RemainsView.clear();
        if (payload.state() == DescentPayloads.Fight.LEFT || payload.state() == DescentPayloads.Fight.GRAB) {
            boolean grab = payload.state() == DescentPayloads.Fight.GRAB;
            second = true;
            cleared = Math.max(cleared, 1);
            if (cleared == 1) {
                cleared = 1000;  // straight here (the command)
            }
            manipulator = ColossusGrab.lies(payload.left());
            manipulatorYaw = ColossusGrab.turned(payload.left());
            state = payload.state();
            since = 0;
            if (grab) {
                strikes.clear();  // not before: the spin that was its last may have a tick to go here
                fallen = -1;
                HuntView.begin();
                GrabScene.begin(payload.left());
            }
            return;
        }
        if (payload.state() == DescentPayloads.Fight.HUNT) {
            if (StormView.on() || !HuntView.on()) {
                // Time has run back from the end of the storm.
                StormView.again();
                HuntView.begin();
            }
            state = DescentPayloads.Fight.HUNT;
            since = 0;
            manipulator = null;
            GrabScene.release();
            HuntView.hunt();
            return;
        }
        if (payload.state() == DescentPayloads.Fight.FAILS) {
            HuntView.fails(payload.left());
            return;
        }
        if (payload.state() == DescentPayloads.Fight.FALLS) {
            HuntView.falls();
            return;
        }
        if (payload.state() == DescentPayloads.Fight.SECOND) {
            second = true;
            stance = Stance.standing(ColossusRise.LANDING.x, ColossusRise.LANDING.z, ColossusRise.yaw(ColossusRise.LENGTH));
            left[0] = left[1] = null;
            if (cleared < 0) {
                cleared = 1000;  // straight here (the command): the dust long gone
            }
        } else if (payload.state() == DescentPayloads.Fight.RISE) {
            // Its limbs are home by now (see WITHDRAW): it stands as it was built.
            left[0] = left[1] = null;
            RiseScene.begin();
        } else if (payload.state() == DescentPayloads.Fight.OVER) {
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

    /** The fourth phase: the third's arena, and nothing left of the colossus but what StormView draws. */
    static void stormBegins() {
        if (grabbing()) {
            GrabScene.release();
        }
        HuntView.done();
        strikes.clear();
        fallen = -1;
        manipulator = null;
        second = true;
        if (cleared < 0) {
            cleared = 1000;
        }
        state = STORM;
        since = 0;
    }

    /** Shakes the camera, from wherever. */
    static void rumble(float hard) {
        shake = Math.max(shake, hard);
    }

    static void stillShaking() {
        shake = shakeBefore = 0;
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
        if (state == STORM) {
            StormView.lost();
        } else if (state == DescentPayloads.Fight.HUNT) {
            HuntView.lost();
            state = LOST;
            since = 0;
        } else if (state == DescentPayloads.Fight.SECOND) {
            // It stands where it was, done with them.
            ColossusStrike.Body body = body(1);
            stance = Stance.standing(body.at().x, body.at().z, body.yaw());
            strikes.clear();
            state = LOST;
            since = 0;
        } else if (state == DescentPayloads.Fight.ON) {
            leaveLimbs();
            strikes.clear();
            state = LOST;
            since = 0;
        }
    }

    public static void strike(ColossusStrike strike) {
        if (state != DescentPayloads.Fight.ON && state != DescentPayloads.Fight.SECOND) {
            return;
        }
        if (strike.stance().out()) {
            begin(strike);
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
        if (grabbing()) {
            GrabScene.release();
        }
        state = 0;
        strikes.clear();
        left[0] = left[1] = null;
        shake = shakeBefore = 0;
        standIn = real = null;
        lean = leanBefore = 0;
        gaze = gazeBefore = Vec3.ZERO;
        second = false;
        stance = Stance.standing(0, 0, 0);
        moduleHits = 0;
        moduleHitAt = -1000;
        finale = null;
        manipulator = null;
        fallen = -1;
        impact = null;
        cleared = -1;
        HuntView.clear();
        StormView.clear();
    }

    /** Whether the player is picking up the manipulator it has left behind; and whether that is lying there still. */
    static boolean grabbing() {
        return state == DescentPayloads.Fight.GRAB;
    }

    static boolean leftLying() {
        return state == DescentPayloads.Fight.LEFT;
    }

    /** Where it lies, from the arena's middle; null if there is none. */
    static Vec3 leftBehind() {
        return leftLying() ? manipulator : null;
    }

    /** The colossus to draw: the real one, or one that stands in for it. */
    static RelicColossus shown() {
        return real != null ? real : standIn;
    }

    /** Whether the fight is on, or has been survived. */
    static boolean on() {
        return state == DescentPayloads.Fight.ON;
    }

    static boolean over() {
        return state == DescentPayloads.Fight.OVER;
    }

    /** Whether the colossus is coming out of its cave, or has come out (when {@link #since} is past ColossusRise#LENGTH). */
    static boolean rising() {
        return state == DescentPayloads.Fight.RISE;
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

    /** Whether the colossus is about: rising, fought, or its fight just lost or survived (no far-off grinding then). */
    public static boolean about() {
        return state != 0 && state != DescentPayloads.Fight.DONE;
    }

    static boolean fighting() {
        return state == DescentPayloads.Fight.ON || state == LOST || state == DescentPayloads.Fight.SECOND
                || state == DescentPayloads.Fight.LEFT || state == DescentPayloads.Fight.GRAB || state == DescentPayloads.Fight.HUNT || state == STORM;
    }

    /** How much further than usual the fog lets one see: more, once the city round where it landed is flattened. */
    static float clearer(float partial) {
        return RemainsView.there() ? CLEARER : cleared < 0 ? 0 : CLEARER * (float) smooth((cleared + partial) / 120);
    }

    /** Whether the fight is in the second phase's arena, round where it landed in the ruins. */
    static boolean outside() {
        return second || rising() && since >= ColossusRise.LANDS;
    }

    /** Whether the last phase has been won: the arena round where it landed is open. */
    static boolean won() {
        return state == DescentPayloads.Fight.DONE;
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
        if (rising()) {
            RiseScene.tick(minecraft.level, player, since);
            if (since == ColossusRise.DUST_THINS) {
                cleared = 0;
            }
        }
        if (grabbing()) {
            GrabScene.tick(minecraft.level, player, since);
        }
        HuntView.tick(minecraft.level, player, since);
        StormView.tick(minecraft.level, player);
        if (cleared >= 0 && cleared < 1000) {
            cleared++;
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
                if (running.strike.kind().body()) {
                    stance = running.strike.endStance();
                    if (running.strike.doomed()) {
                        finale = running.strike;
                    }
                }
            }
        }
        if (fallen >= 0) {
            fallen++;
            smoulder(minecraft.level);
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
                    rows(level, player, running, time);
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
                        Vec3 mouth = strike.stance().out() ? strike.stance().at().lerp(foot.multiply(1, 0, 1), 0.2)
                                : new Vec3(foot.x * 0.4, 0, DepthsShape.MOUTH_Z + 6);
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
            case SLAM, TURN, SPIN, JUMP -> happenWhole(level, player, running);
            case DEBRIS -> {
                for (ColossusStrike.Rock rock : running.rocks) {
                    if (time == rock.risesAt() + 1) {
                        sound(rock.ground(), SoundEvents.DEEPSLATE_BREAK, 4, 0.5f);
                        burst(level, rock.ground().add(0, 1.5, 0), 20, 0.25);
                    }
                    if (time < rock.leaves()) {
                        magnetic(level, rock.at(time), strike.eye());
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

    /** The earth breaking out along the rows. */
    private static void rows(ClientLevel level, LocalPlayer player, Running running, int time) {
        double along = running.strike.rowsAt(time);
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

    /** Sparks drawn in around a rock that hangs in the air, and from the cave toward it. */
    private static void magnetic(ClientLevel level, Vec3 rock, Vec3 from) {
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle()), at = middle.add(rock).add(0, 1, 0);
        Vec3 eye = middle.add(from);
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

    static void sound(Vec3 at, SoundEvent sound, float volume, float pitch) {
        ClientLevel level = Minecraft.getInstance().level;
        BlockPos middle = DepthsView.middle();
        if (level != null && middle != null) {
            level.playLocalSound(middle.getX() + 0.5 + at.x, middle.getY() + at.y, middle.getZ() + 0.5 + at.z, sound, SoundSource.HOSTILE,
                    volume, pitch * (0.95f + level.random.nextFloat() * 0.1f), false);
        }
    }

    static void burst(ClientLevel level, Vec3 at, int count, double speed) {
        Vec3 from = Vec3.atBottomCenterOf(DepthsView.middle()).add(at);
        for (int i = 0; i < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2, out = level.random.nextDouble() * 3, fast = speed * (0.3 + level.random.nextDouble());
            level.addParticle(i % 6 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE
                            : new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE_BRICKS.defaultBlockState()),
                    from.x + Math.cos(angle) * out, from.y + 0.2, from.z + Math.sin(angle) * out,
                    Math.cos(angle) * fast * (i % 6 == 0 ? 0.2 : 1), i % 6 == 0 ? 0.03 : fast, Math.sin(angle) * fast * (i % 6 == 0 ? 0.2 : 1));
        }
    }

    static void shake(LocalPlayer player, Vec3 at, float hard) {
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
        if (second) {
            return secondFoot(limb, partial);
        }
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
        if (second) {
            Running running = running(limb), whole = whole();
            if (running != null && !running.strike.home(running.time(partial), running.caught)) {
                return running.strike.palm(running.time(partial), running.fromPalm, running.caught);
            }
            if (whole != null) {
                return whole.strike.bodyPalm(limb, whole.time(partial));
            }
            return finale != null ? finale.bodyPalm(limb, finale.wreckedAt()) : DOWN;
        }
        if (state == DescentPayloads.Fight.OVER || state == LOST) {
            Vec3 way = leftPalm[limb].lerp(DOWN, smooth((since - 1 + partial) / WITHDRAW));
            return way.lengthSqr() < 1e-4 ? DOWN : way.normalize();
        }
        Running running = running(limb);
        return running == null ? DOWN : running.strike.palm(running.time(partial), running.fromPalm, running.caught);
    }

    /** How far the leg lies along the ground. */
    private static double laid(int limb, float partial) {
        if (second) {
            Running running = running(limb), whole = whole();
            if (running != null && !running.strike.home(running.time(partial), running.caught)) {
                return running.strike.laid(running.time(partial));
            }
            if (whole != null) {
                return whole.strike.bodyLaid(whole.time(partial));
            }
            return finale != null ? 1 : 0;
        }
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

    /** Poses the model for a colossus (RelicColossusModel#setupAnim): only the one of this arena moves, in its lair or coming out of it. */
    public static void pose(RelicColossusModel model, RelicColossus colossus) {
        if (HuntView.poses(model)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        BlockPos middle = DepthsView.middle();
        Vec3 lair = middle == null ? null : Vec3.atBottomCenterOf(middle).add(0, 0, DepthsShape.LAIR_Z);
        if (middle != null && second && (colossus == real || colossus == standIn)) {
            model.hideLegs(false);
            model.hideBody(false);
            poseSecond(model, minecraft, middle);
            return;
        }
        // Nothing left over from the second phase of another fight: the back legs as built, the vent shut.
        model.resetFeet();
        model.openVent(0);
        model.setModule(0, 0, 0, false);
        model.setLost(false);
        boolean rising = middle != null && rising() && (colossus == real || colossus == standIn);
        boolean here = lair != null && minecraft.level != null && colossus.position().distanceToSqr(lair) < 9 && !rising;
        // In its cave nothing is seen of it but its eye and what it reaches out with, unless one goes in there to look.
        boolean outside = here && minecraft.gameRenderer.getMainCamera().getPosition().z - middle.getZ() > LEGS_SEEN_Z;
        model.hideLegs(outside);
        model.hideBody(outside);
        if (rising) {
            poseRising(model, minecraft, middle);
            return;
        }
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

    /** Coming out of its cave (ColossusRise): its front feet where they step, its eye on the player. */
    private static void poseRising(RelicColossusModel model, Minecraft minecraft, BlockPos middle) {
        float partial = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        double t = since(partial);
        Vec3 body = ColossusRise.body(t), arena = Vec3.atBottomCenterOf(middle);
        // Its own frame, as it turns round in the air.
        Stance now = Stance.standing(body.x, body.z, ColossusRise.yaw(t));
        model.setLean(0);
        model.setLids(1);
        LocalPlayer player = minecraft.player;
        model.lookAt(player == null ? null : inModel(now.local(player.getEyePosition(partial).subtract(arena)).subtract(0, body.y, 0)));
        for (int limb = 0; limb < 2; limb++) {
            model.setFoot(limb, inModel(now.local(ColossusRise.foot(limb, t)).subtract(0, body.y, 0)), inModel(DOWN).normalize(), 0, 0);
        }
        ClientLevel level = minecraft.level;
        model.setLighting(point -> {
            Vec3 at = arena.add(now.world(point.x / 16, Math.max(body.y, 0) - point.y / 16, -point.z / 16));
            return LevelRenderer.getLightColor(level, BlockPos.containing(at));
        });
    }

    /**
     * Where this fight's colossus is drawn, if not where it is: while it comes out of its cave it is wherever it has
     * got to (the server moves it to the middle only once it is all over). Null for anything else.
     */
    public static Vec3 drawnAt(RelicColossus colossus, float partial) {
        BlockPos middle = DepthsView.middle();
        if (middle == null || colossus != real && colossus != standIn) {
            return null;
        }
        if (second) {
            // Turned as it is, as well.
            turn(colossus, (float) body(partial).yaw() * Mth.RAD_TO_DEG);
            return Vec3.atBottomCenterOf(middle).add(body(partial).at());
        }
        if (rising()) {
            turn(colossus, (float) ColossusRise.yaw(since(partial)) * Mth.RAD_TO_DEG);
            return Vec3.atBottomCenterOf(middle).add(ColossusRise.body(since(partial)));
        }
        return null;
    }

    static void turn(RelicColossus colossus, float yaw) {
        colossus.yBodyRot = colossus.yBodyRotO = colossus.yHeadRot = colossus.yHeadRotO = yaw;
        colossus.setYRot(yaw);
        colossus.yRotO = yaw;
    }

    /** From blocks away from the colossus, which looks toward +z, to a point of its model. */
    static Vector3f inModel(Vec3 at) {
        return new Vector3f((float) (at.x * 16), (float) (-at.y * 16), (float) (-at.z * 16));
    }

    /** How far open its eye is: it narrows once it has been outlasted (and opens wide again as it comes out). */
    static float eyeOpen(float partial) {
        if (rising()) {
            return Mth.lerp((float) smooth((since + partial) / 30), DROOPING, 1);
        }
        if (second) {
            // Dim and guttering, once it lies in the ruins.
            return finale != null ? 0.25f + 0.1f * Mth.sin((ticks + partial) * 0.7f) : 1;
        }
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
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle()), lair = middle.add(0, 0, DepthsShape.LAIR_Z);
        // In its lair; or, once it has come out, where it is now (as far as where it is flung at the end).
        Vec3 near = second ? middle.add(stance.at()) : lair;
        real = level.getEntitiesOfClass(RelicColossus.class, new AABB(lair.add(-DepthsShape.SECOND_BOUND - 30, -8, -FIND),
                        middle.add(DepthsShape.SECOND_BOUND + 30, 60, DepthsShape.THROWN_Z + 30)))
                .stream().min(java.util.Comparator.comparingDouble(colossus -> colossus.position().distanceToSqr(near))).orElse(null);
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


    // ---- The second phase ----

    /** A strike of the colossus out on the plaza. */
    private static void begin(ColossusStrike strike) {
        stance = strike.stance();
        Kind kind = strike.kind();
        Vec3 centre = strike.stance().at().add(0, BALL, 0);
        if (!kind.limbed()) {
            strikes.add(new Running(strike, Vec3.ZERO, DOWN));
            switch (kind) {
                case DEBRIS -> sound(strike.eye(), SoundEvents.BEACON_POWER_SELECT, 6, 0.5f);
                case SLAM -> {
                    sound(centre, SoundEvents.PISTON_EXTEND, 6, 0.35f);
                    sound(centre, SoundEvents.IRON_GOLEM_REPAIR, 5, 0.4f);
                }
                case TURN -> sound(centre, SoundEvents.PISTON_EXTEND, 4, 0.4f);
                case JUMP -> sound(centre, SoundEvents.PISTON_CONTRACT, 6, 0.4f);
                case SPIN -> sound(centre, SoundEvents.BEACON_ACTIVATE, 6, 0.5f);
                default -> { }
            }
            return;
        }
        Vec3 from = foot(strike.limb(), 1), palm = palm(strike.limb(), 1);
        strikes.removeIf(running -> running.strike.kind().limbed() && running.strike.limb() == strike.limb() && !running.strike.kind().lasting());
        strikes.add(new Running(strike, from == null ? stance.foot(strike.limb()) : from, palm));
        sound(from == null ? stance.foot(strike.limb()) : from, SoundEvents.PISTON_EXTEND, 5, 0.5f);
        sound(centre, SoundEvents.IRON_GOLEM_REPAIR, 4, 0.5f);
    }

    /** What the whole of it does, as it is seen and heard. */
    private static void happenWhole(ClientLevel level, LocalPlayer player, Running running) {
        ColossusStrike strike = running.strike;
        int t = running.time;
        ColossusStrike.Body body = strike.body(t);
        Vec3 at = body.at().multiply(1, 0, 1), centre = body.at().add(0, BALL, 0);
        switch (strike.kind()) {
            case SLAM -> {
                if (t == strike.lands()) {
                    sound(at, SoundEvents.GENERIC_EXPLODE.value(), 7, 0.5f);
                    sound(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 8, 0.45f);
                    sound(at, SoundEvents.ANVIL_LAND, 4, 0.4f);
                    ring(level, at, ColossusStrike.SLAM_RADIUS * 0.7, 60, 0.4);
                    burst(level, at, 120, 0.7);
                    shake(player, at, 2.2f);
                } else if (t > strike.lands() && t <= strike.struck()) {
                    rows(level, player, running, t);
                }
            }
            case TURN -> {
                for (int leg = 0; leg < 4; leg++) {
                    // As each pair of feet comes down.
                    if (t == ((leg == 0 || leg == 3) ? strike.lands() / 2 : strike.lands() - 2)) {
                        Vec3 foot = strike.bodyFoot(leg, t);
                        sound(foot, SoundEvents.MACE_SMASH_GROUND_HEAVY, 3, 0.55f);
                        burst(level, foot, 25, 0.3);
                        shake(player, foot, 0.4f);
                    }
                }
            }
            case SPIN -> happenSpin(level, player, strike, t, body, at, centre);
            case JUMP -> {
                if (t == ColossusStrike.JUMP_CROUCH) {
                    sound(at, SoundEvents.GENERIC_EXPLODE.value(), 5, 0.6f);
                    for (int leg = 0; leg < 4; leg++) {
                        burst(level, strike.stance().foot(leg), 40, 0.45);
                    }
                    shake(player, at, 0.9f);
                }
                if (t == strike.lands()) {
                    sound(at, SoundEvents.GENERIC_EXPLODE.value(), 8, 0.45f);
                    sound(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 8, 0.4f);
                    for (int leg = 0; leg < 4; leg++) {
                        burst(level, strike.bodyFoot(leg, t), 60, 0.5);
                    }
                    ring(level, at, ColossusStrike.JUMP_RADIUS * 0.8, 70, 0.45);
                    shake(player, at, 2.4f);
                }
            }
            default -> { }
        }
    }

    private static void happenSpin(ClientLevel level, LocalPlayer player, ColossusStrike strike, int t, ColossusStrike.Body body, Vec3 at, Vec3 centre) {
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle());
        double heat = strike.heat(t);
        int bursts = strike.doomed() ? strike.burstsAt() : -1;
        boolean whirling = t > ColossusStrike.FOLD - 4 && t < (strike.doomed() ? bursts : ColossusStrike.SPUN + 10);
        if (t == ColossusStrike.FOLD) {
            sound(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 6, 0.4f);
            burst(level, at, 70, 0.5);
            shake(player, at, 1.2f);
        }
        if (whirling) {
            if (t % 5 == 0) {
                sound(at, SoundEvents.PLAYER_ATTACK_SWEEP, 5, 0.45f + (float) heat * 0.2f);
            }
            // Grinding over the ground at its edge, hotter and hotter.
            for (int i = 0; i < 6; i++) {
                double angle = level.random.nextDouble() * Math.PI * 2;
                Vec3 edge = middle.add(at).add(Math.sin(angle) * ColossusStrike.DISC, 0.3, Math.cos(angle) * ColossusStrike.DISC);
                level.addParticle(i % 2 == 0 ? new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE_BRICKS.defaultBlockState())
                        : ParticleTypes.ELECTRIC_SPARK, true, edge.x, edge.y, edge.z, Math.cos(angle) * 0.3, 0.15, -Math.sin(angle) * 0.3);
                if (level.random.nextDouble() < heat) {
                    level.addParticle(level.random.nextDouble() < 0.2 ? ParticleTypes.LAVA : ParticleTypes.FLAME, true,
                            edge.x, edge.y + 0.6, edge.z, Math.cos(angle) * 0.1, 0.05, -Math.sin(angle) * 0.1);
                }
            }
            shake(player, at, 0.25f);
        }
        if (t == ColossusStrike.HEATS) {
            sound(centre, SoundEvents.FURNACE_FIRE_CRACKLE, 6, 0.5f);
        }
        if (strike.doomed() && t == ColossusStrike.DOOM_TURNS) {
            // Nothing to cool it: it will not stop.
            sound(centre, SoundEvents.WARDEN_SONIC_CHARGE, 8, 0.5f);
            sound(centre, ModSounds.COLOSSUS_ROAR.get(), 8, 1.25f);
        }
        // Its wreckage coming loose off its limbs, pulled into the disc; and, standing, back onto them.
        if (t == ColossusStrike.SHEDS - 8) {
            sound(centre, SoundEvents.CHAIN_BREAK, 6, 0.45f);
            sound(centre, SoundEvents.IRON_GOLEM_DAMAGE, 5, 0.5f);
        }
        if (!strike.doomed() && t == ColossusStrike.STILL - 4) {
            // The disc sags, overheated, toward the module.
            sound(centre, SoundEvents.ANVIL_LAND, 6, 0.35f);
            sound(centre, SoundEvents.CHAIN_BREAK, 5, 0.6f);
        }
        if (t == ColossusStrike.SQUARED - 3) {
            sound(centre, SoundEvents.ANVIL_PLACE, 6, 0.45f);
            sound(centre, SoundEvents.BEACON_POWER_SELECT, 6, 0.6f);
        }
        if (!strike.doomed() && t == ColossusStrike.LEGS_UNDER + 4) {
            sound(centre, SoundEvents.CHAIN_PLACE, 6, 0.45f);
            sound(centre, SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 6, 0.5f);
        }
        if (!strike.doomed()) {
            if (t == ColossusStrike.SPUN) {
                sound(centre, SoundEvents.BEACON_DEACTIVATE, 7, 0.5f);
            }
            if (t == ColossusStrike.STILL) {
                sound(centre, SoundEvents.ANVIL_LAND, 5, 0.4f);
                sound(centre, SoundEvents.FIRE_EXTINGUISH, 6, 0.5f);
            }
            if (t == ColossusStrike.MODULE_OPENS) {
                sound(centre, SoundEvents.IRON_TRAPDOOR_OPEN, 6, 0.4f);
            }
            if (t == ColossusStrike.MODULE_OPENS + 8) {
                sound(centre, SoundEvents.PISTON_EXTEND, 5, 0.5f);
            }
            if (t == ColossusStrike.MODULE_IN) {
                sound(centre, SoundEvents.PISTON_CONTRACT, 5, 0.5f);
            }
            if (t == ColossusStrike.MODULE_SHUT - 4) {
                sound(centre, SoundEvents.IRON_TRAPDOOR_CLOSE, 6, 0.4f);
            }
        }
        if (strike.moduleOut(t) > 0.3) {
            // Steam out of the open vent; from a broken module, smoke.
            double back = strike.backAngle(t);
            Vec3 vent = middle.add(strike.modulePoint(t));
            level.addParticle(moduleHits >= 3 || strike.doomed() ? ParticleTypes.LARGE_SMOKE : ParticleTypes.CLOUD, true,
                    vent.x, vent.y + 0.5, vent.z, Math.sin(back) * 0.15, 0.12, Math.cos(back) * 0.15);
        }
        if (!strike.doomed()) {
            return;
        }
        if (t > ColossusStrike.DOOM_TURNS && t < bursts && t % 4 == 0) {
            sound(centre, SoundEvents.FIRE_AMBIENT, 6, 0.6f);
            Vec3 c = middle.add(centre);
            level.addParticle(ParticleTypes.LAVA, true, c.x, c.y, c.z, 0, 0, 0);
            level.addParticle(ParticleTypes.LARGE_SMOKE, true, c.x + level.random.nextGaussian() * 4, c.y + 3, c.z + level.random.nextGaussian() * 4,
                    0, 0.15, 0);
        }
        if (t == bursts) {
            sound(centre, SoundEvents.GENERIC_EXPLODE.value(), 10, 0.5f);
            sound(centre, SoundEvents.GENERIC_EXPLODE.value(), 10, 0.7f);
            sound(centre, SoundEvents.ANVIL_DESTROY, 6, 0.5f);
            Vec3 c = middle.add(centre);
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.EXPLOSION_EMITTER, true, c.x + level.random.nextGaussian() * 3, c.y + level.random.nextGaussian() * 2,
                        c.z + level.random.nextGaussian() * 3, 0, 0, 0);
            }
            burst(level, at, 160, 0.9);
            shake(player, at, 2.6f);
            // One of its magnetic manipulators knocked loose against the edge, left lying there.
            Vec3 edge = strike.stoppedAt();
            manipulator = ColossusGrab.lies(strike.seed());
            manipulatorYaw = ColossusGrab.turned(strike.seed());
            impact = edge.add(0, 0, ColossusStrike.DISC);
            fallen = 0;
        }
        if (t == strike.flungAt()) {
            // Far off in the fog, heard more than seen.
            sound(at, SoundEvents.GENERIC_EXPLODE.value(), 16, 0.35f);
            sound(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 16, 0.3f);
            shake(player, at, 1);
        }
    }

    /** The smoke round where it fell, out over the ruins it flattens, and thinning; then the fire smouldering in it. */
    private static void smoulder(ClientLevel level) {
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle()), fell = middle.add(impact == null ? Vec3.ZERO : impact);
        if (fallen < 140) {
            int count = fallen < 60 ? 30 : 12;
            for (int i = 0; i < count; i++) {
                double angle = level.random.nextDouble() * Math.PI * 2, out = 6 + level.random.nextDouble() * Math.min(24, 8 + fallen * 0.8);
                level.addParticle(i % 3 == 0 ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                        fell.x + Math.sin(angle) * out, fell.y + level.random.nextDouble() * 3, fell.z + Math.cos(angle) * out,
                        Math.sin(angle) * 0.08, 0.04 + level.random.nextDouble() * 0.05, Math.cos(angle) * 0.08);
            }
        }
        if (fallen % 4 == 0) {
            ColossusStrike.Body body = body(1);
            Vec3 c = middle.add(body.at()).add(0, BALL, 0);
            level.addParticle(ParticleTypes.LARGE_SMOKE, true, c.x + level.random.nextGaussian() * 3, c.y + 4, c.z + level.random.nextGaussian() * 3,
                    0, 0.1, 0);
            if (level.random.nextInt(3) == 0) {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, c.x + level.random.nextGaussian() * 5, c.y, c.z + level.random.nextGaussian() * 5,
                        0, 0.2, 0);
            }
        }
        if (manipulator != null && fallen % 9 == 0) {
            Vec3 m = middle.add(manipulator);
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, m.x + level.random.nextGaussian(), m.y + 1, m.z + level.random.nextGaussian(), 0, 0.15, 0);
        }
    }

    /** Dust kicked up all round a circle on the ground. */
    private static void ring(ClientLevel level, Vec3 at, double radius, int count, double speed) {
        Vec3 from = Vec3.atBottomCenterOf(DepthsView.middle()).add(at);
        for (int i = 0; i < count; i++) {
            double angle = (i + level.random.nextDouble()) / count * Math.PI * 2;
            double x = from.x + Math.sin(angle) * radius, z = from.z + Math.cos(angle) * radius;
            level.addParticle(i % 4 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE_BRICKS.defaultBlockState()),
                    x, from.y + 0.2, z, Math.sin(angle) * speed * (i % 4 == 0 ? 0.2 : 1), i % 4 == 0 ? 0.03 : speed * 0.8, Math.cos(angle) * speed * (i % 4 == 0 ? 0.2 : 1));
        }
    }

    /** What the whole of it is doing, if anything. */
    private static Running whole() {
        for (Running running : strikes) {
            if (running.strike.kind().body()) {
                return running;
            }
        }
        return null;
    }

    /** Where its middle is and how it is turned (see ColossusStrike#body). */
    private static ColossusStrike.Body body(float partial) {
        Running whole = whole();
        if (whole != null) {
            return whole.strike.body(whole.time(partial));
        }
        if (finale != null) {
            return finale.body(finale.wreckedAt());
        }
        return new ColossusStrike.Body(stance.at(), stance.yaw());
    }

    private static Vec3 secondFoot(int limb, float partial) {
        Running running = running(limb), whole = whole();
        if (running != null && !running.strike.home(running.time(partial), running.caught)) {
            return running.strike.foot(running.time(partial), running.from, running.caught);
        }
        if (whole != null) {
            return whole.strike.bodyFoot(limb, whole.time(partial));
        }
        return finale != null ? finale.bodyFoot(limb, finale.wreckedAt()) : stance.foot(limb);
    }

    /** On the plaza: each foot where it is, the ball where it is, the eye on the player. */
    private static void poseSecond(RelicColossusModel model, Minecraft minecraft, BlockPos middle) {
        float partial = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        ColossusStrike.Body body = body(partial);
        Stance now = Stance.standing(body.at().x, body.at().z, body.yaw());
        double raised = body.at().y;
        Vec3 arena = Vec3.atBottomCenterOf(middle);
        model.setLean(0);
        model.setLids(eyeOpen(partial));
        LocalPlayer player = minecraft.player;
        model.lookAt(player == null || finale != null ? null : inModel(now.local(player.getEyePosition(partial).subtract(arena)).subtract(0, raised, 0)));
        // Laid out in a disc as it is flung, its limbs stay so, not down on the ground far below.
        Running doing = whole();
        boolean flying = doing != null && doing.strike.kind() == Kind.SPIN && doing.strike.doomed() && doing.time(partial) > doing.strike.burstsAt();
        model.setGround((float) ((flying ? -ColossusStrike.LOW : raised) * 16));
        for (int limb = 0; limb < 4; limb++) {
            Vec3 foot = foot(limb, partial), palm = palm(limb, partial);
            Vec3 way = now.local(now.at().add(palm.x, palm.y, palm.z));
            model.setFoot(limb, inModel(now.local(foot).subtract(0, raised, 0)), inModel(way).normalize(), grip(limb, partial), (float) laid(limb, partial));
        }
        Running whole = whole();
        double t = whole == null ? 0 : whole.time(partial);
        double vent = whole != null ? whole.strike.moduleOut(t) : finale != null ? 1 : 0;
        model.openVent((float) Math.min(1, vent / RelicColossusModel.LID_PART));
        ColossusStrike spin = whole != null && whole.strike.kind() == Kind.SPIN ? whole.strike : finale;
        if (spin != null) {
            // Its wreckage in the disc, its limbs in the square, leaning back to cool.
            double at = spin == finale && (whole == null || whole.strike != finale) ? finale.wreckedAt() : t;
            model.setSpin((float) spin.shed(at), (float) spin.discTurn(at), (float) spin.droop(at));
            model.setRecline((float) spin.recline(at));
            for (int limb = 0; limb < 4; limb++) {
                model.setSquare(limb, (float) spin.squared(limb, at));
            }
        }
        if (whole != null && whole.strike.kind() == Kind.SPIN) {
            model.setModule((float) moduleOut(whole.strike, t, partial), (float) (t * 0.35), jolt(partial), moduleHits >= ColossusFight.MODULE_HITS || whole.strike.doomed());
        } else {
            model.setModule(0, 0, 0, moduleHits >= ColossusFight.MODULE_HITS);
        }
        model.setLost(false);
        ClientLevel level = minecraft.level;
        model.setLighting(point -> {
            Vec3 at = arena.add(now.world(point.x / 16, Math.max(0, raised - point.y / 16), -point.z / 16));
            return LevelRenderer.getLightColor(level, BlockPos.containing(at));
        });
    }

    /**
     * While the colossus cools after a spin, its cooling module out: how long it still has to cool, of how long it
     * cools (0 to 1); below 0 when it is not cooling, or the module is broken.
     */
    static double cooling(float partial) {
        Running whole = whole();
        if (whole == null || whole.strike.kind() != Kind.SPIN || moduleHits >= ColossusFight.MODULE_HITS) {
            return -1;
        }
        double left = whole.strike.coolingLeft(whole.time(partial));
        return left < 0 ? -1 : left / ColossusStrike.COOLING_TICKS;
    }

    static int moduleHits() {
        return moduleHits;
    }

    /**
     * How far the cooling module is out (0 to 1): as the spin has it (once hit, the spin is on past its cooling, and it
     * goes back in: see {@link #fight}); doomed, what is left of it sunk in the open vent.
     */
    private static double moduleOut(ColossusStrike spin, double t, float partial) {
        double out = spin.moduleOut(t);
        return spin.doomed() ? Math.min(out, 0.35) : out;
    }

    /** Whether this fight's colossus has been flung over the edge of the arena, past where the fog lets it be seen; and has come down there. */
    private static boolean flung(float partial) {
        Running whole = whole();
        return finale != null || whole != null && whole.strike.doomed() && whole.time(partial) > whole.strike.burstsAt();
    }

    static boolean gone(RelicColossus colossus, float partial) {
        Running whole = whole();
        return (colossus == real || colossus == standIn)
                && (HuntView.on() || StormView.on() || leftLying() || state == DescentPayloads.Fight.DONE || finale != null || whole != null && whole.strike.doomed() && whole.time(partial) > whole.strike.flungAt() - 4);
    }

    /** How hard the module shakes, just hit. */
    private static float jolt(float partial) {
        double since = ticks + partial - moduleHitAt;
        return since < 0 || since > 12 ? 0 : (float) ((1 - since / 12) * Math.sin(since * 2.4));
    }

    /** The disc and how hot its edge is, the claw left lying. */
    private static void renderSecond(Minecraft minecraft, PoseStack pose, MultiBufferSource.BufferSource buffers, RelicColossus colossus,
                                     Vec3 middle, Vec3 camera, float partial) {
        Running whole = whole();
        ColossusStrike spin = whole != null && whole.strike.kind() == Kind.SPIN ? whole.strike : finale;
        double t = whole != null && spin == whole.strike ? whole.time(partial) : spin == null ? 0 : spin.wreckedAt();
        ColossusStrike.Body body = body(partial);
        Vec3 centre = middle.add(body.at());
        if (manipulator != null && !GrabScene.taken() && minecraft.getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer) {
            Vec3 at = middle.add(manipulator).add(0, GrabScene.lifted(since(partial)), 0);
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(-manipulatorYaw));
            renderer.renderManipulator(colossus, partial, pose, buffers, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.add(0, 1, 0))));
            pose.popPose();
        }
        buffers.endBatch();
        if (spin != null) {
            disc(spin, t, centre.subtract(camera), body.at().y);
        }
    }

    /** The limbs spun into a disc, a blur round it, and the glow at its edge, wider the hotter it is. */
    private static void disc(ColossusStrike spin, double t, Vec3 centre, double raised) {
        if (spin.doomed() && t > spin.burstsAt()) {
            return;  // flung: its light is not to be seen through the fog
        }
        double heat = spin.heat(t), whirl = spin.doomed() && t >= spin.burstsAt() ? 0
                : smooth((t - ColossusStrike.FOLD + 6) / 10) * (spin.doomed() ? 1 : 1 - smooth((t - ColossusStrike.SPUN) / 16));
        if (heat <= 0.01 && whirl <= 0.01) {
            return;
        }
        // At the disc's height (RelicColossusModel#DISC_UP).
        float y = (float) (centre.y - raised + Math.max(0, raised + ColossusStrike.LOW) + 1.9);
        float cx = (float) centre.x, cz = (float) centre.z;
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f matrix = new Matrix4f();
        if (whirl > 0.01) {
            RenderSystem.defaultBlendFunc();
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            annulus(buffer, matrix, cx, y + 0.6f, cz, 3, (float) ColossusStrike.DISC, 0.16f, 0.15f, 0.14f, (float) (0.32 * whirl), (float) (0.18 * whirl));
            draw(buffer);
        }
        if (heat > 0.01) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            float h = (float) Math.min(1.5, heat), wide = 0.35f + 2.2f * h, r = (float) ColossusStrike.DISC;
            float g = Mth.lerp(Math.min(1, h), 0.25f, 0.75f), b = Mth.lerp(Math.max(0, h - 0.8f) / 0.7f, 0.05f, 0.6f);
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            annulus(buffer, matrix, cx, y + 0.65f, cz, r - wide, r + wide * 0.25f, 1, g, b, 0, 0.75f * Math.min(1, h));
            annulus(buffer, matrix, cx, y + 0.66f, cz, r - wide * 0.35f, r + wide * 0.1f, 1, g, b, 0.6f * Math.min(1, h), 0.6f * Math.min(1, h));
            // A wall of glow round the rim.
            int pieces = 64;
            float high = 0.4f + 1.8f * h;
            for (int i = 0; i < pieces; i++) {
                float a0 = i * Mth.TWO_PI / pieces, a1 = (i + 1) * Mth.TWO_PI / pieces;
                buffer.addVertex(matrix, cx + Mth.sin(a0) * r, y, cz + Mth.cos(a0) * r).setColor(1, g, b, 0.7f * Math.min(1, h));
                buffer.addVertex(matrix, cx + Mth.sin(a1) * r, y, cz + Mth.cos(a1) * r).setColor(1, g, b, 0.7f * Math.min(1, h));
                buffer.addVertex(matrix, cx + Mth.sin(a1) * r, y + high, cz + Mth.cos(a1) * r).setColor(1, g, b, 0);
                buffer.addVertex(matrix, cx + Mth.sin(a0) * r, y + high, cz + Mth.cos(a0) * r).setColor(1, g, b, 0);
            }
            draw(buffer);
            RenderSystem.defaultBlendFunc();
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** A flat ring, its colour fading from the inner edge's alpha to the outer's. */
    static void annulus(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, float inner, float outer,
                                float r, float g, float b, float innerAlpha, float outerAlpha) {
        int pieces = 64;
        inner = Math.max(0, inner);
        for (int i = 0; i < pieces; i++) {
            float a0 = i * Mth.TWO_PI / pieces, a1 = (i + 1) * Mth.TWO_PI / pieces;
            buffer.addVertex(matrix, x + Mth.sin(a0) * inner, y, z + Mth.cos(a0) * inner).setColor(r, g, b, innerAlpha);
            buffer.addVertex(matrix, x + Mth.sin(a0) * outer, y, z + Mth.cos(a0) * outer).setColor(r, g, b, outerAlpha);
            buffer.addVertex(matrix, x + Mth.sin(a1) * outer, y, z + Mth.cos(a1) * outer).setColor(r, g, b, outerAlpha);
            buffer.addVertex(matrix, x + Mth.sin(a1) * inner, y, z + Mth.cos(a1) * inner).setColor(r, g, b, innerAlpha);
        }
    }

    static void draw(BufferBuilder buffer) {
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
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
        // Not once it is flung far over the edge: then the fog hides it, as anything else so far off.
        float[] fog = flung(partial) ? null : CaveFront.thinFog(CaveFront.COLOSSUS_TO);
        RelicColossus colossus = real != null ? real : standIn;
        if (colossus != null && !gone(colossus, partial)) {
            Vec3 at = drawnAt(colossus, partial);
            if (at == null) {
                at = colossus.position();
            }
            minecraft.getEntityRenderDispatcher().render(colossus, at.x - camera.x, at.y - camera.y, at.z - camera.z,
                    0, partial, pose, buffers, minecraft.getEntityRenderDispatcher().getPackedLightCoords(colossus, partial));
        }
        if (second && colossus != null) {
            renderSecond(minecraft, pose, buffers, colossus, Vec3.atBottomCenterOf(middle), camera, partial);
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
        if (fog != null) {
            CaveFront.fogAgain(fog);
        }
        HuntView.renderSolid(minecraft, pose, buffers, camera, partial);
        for (Running running : strikes) {
            double t = running.time(partial);
            for (int i = 0; i < running.rows.size(); i++) {
                earth(minecraft, pose, buffers, Vec3.atBottomCenterOf(middle), camera, running.strike, running.rows.get(i), i, t);
            }
        }
        buffers.endBatch();
    }

    /** A jagged line of violet light between two points (from the camera), another one at every {@code turn}. */
    static void arc(VertexConsumer buffer, Matrix4f matrix, Vec3 from, Vec3 to, int number, int turn, float strong) {
        arc(buffer, matrix, from, to, number, turn, strong, false);
    }

    /** @param far whether it is thicker the further off it is, to be seen from there too */
    static void arc(VertexConsumer buffer, Matrix4f matrix, Vec3 from, Vec3 to, int number, int turn, float strong, boolean far) {
        Random random = new Random(number * 7919L + turn * 104729L);
        int pieces = 9;
        Vec3 last = from;
        for (int i = 1; i <= pieces; i++) {
            double on = i / (double) pieces, wild = i == pieces ? 0 : 1.6;
            Vec3 next = from.lerp(to, on).add((random.nextDouble() - 0.5) * wild, (random.nextDouble() - 0.5) * wild + 3 * on * (1 - on), (random.nextDouble() - 0.5) * wild);
            // Turned to the camera: a wide faint band with a thin bright one in it.
            Vec3 wide = next.subtract(last).cross(last).normalize().scale(far ? Math.max(1, last.length() / 42) : 1);
            ribbon(buffer, matrix, last, next, wide.scale(0.28), 0.45f, 0.2f, 0.9f, 0.3f * strong);
            ribbon(buffer, matrix, last, next, wide.scale(0.08), 0.85f, 0.7f, 1, 0.9f * strong);
            last = next;
        }
    }

    static void ribbon(VertexConsumer buffer, Matrix4f matrix, Vec3 from, Vec3 to, Vec3 wide, float r, float g, float b, float alpha) {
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

    static void lump(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, BlockState block, int light,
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
        double rise = since(partial);
        if (rising() && rise > ColossusRise.LEAPS && rise < ColossusRise.LANDS) {
            // Where it will come down, as it leaps.
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            zone(buffer, matrix, x, y, z, new ColossusStrike.Zone(ColossusRise.LANDING.x, ColossusRise.LANDING.z, 0, ColossusRise.CRUSH, -Math.PI, Math.PI),
                    0, (rise - ColossusRise.LEAPS) / (ColossusRise.LANDS - ColossusRise.LEAPS), rise - ColossusRise.LEAPS);
            draw(buffer);
            return;
        }
        HuntView.renderGround(matrix, x, y, z, partial);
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
                Vec3 eye = strike.eye().add(x, y, z + (strike.stance().out() ? 0 : 1));
                for (int i = 0; i < running.rocks.size(); i++) {
                    ColossusStrike.Rock rock = running.rocks.get(i);
                    float strong = (float) (smooth((t - rock.risesAt()) / 5) * (1 - smooth((t - rock.leaves()) / 3)));
                    if (strong > 0) {
                        Vec3 at = rock.at(t).add(x, y + 1, z);
                        arc(buffer, matrix, eye, at, i, ticks / 2, strong);
                        arc(buffer, matrix, eye, at, i + 50, (ticks + 1) / 2, strong * 0.6f);
                    }
                }
            } else if (strike.kind().quakes()) {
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
            } else if (strike.kind() == Kind.SPIN) {
                if (t < strike.lands()) {
                    zone(buffer, matrix, x, y, z, strike.zone(), 0, t / strike.lands(), t);
                }
                path(buffer, matrix, x, y, z, strike, t);
            } else if (strike.zone() != null && t < strike.struck()) {
                boolean swings = strike.kind().sweeps();
                zone(buffer, matrix, x, y, z, strike.zone(), swings ? strike.startSide() : 0, t / strike.lands(), t);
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
    static void zone(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, ColossusStrike.Zone zone, int swing, double full, double t) {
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

    /**
     * The way the spinning disc will go, ahead of it on the ground (it bounces off the edge where the line turns): a
     * line down its middle, its two edges, and faintly all it will pass over; fading the further ahead it is.
     */
    private static void path(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, ColossusStrike spin, double t) {
        double until = spin.doomed() ? spin.burstsAt() : ColossusStrike.SPUN + 12;
        int steps = PATH_AHEAD / PATH_STEP;
        float shown = (float) Mth.clamp(t / 6, 0, 1);
        Vec3 last = spin.spunTo(t);
        for (int i = 1; i <= steps && t + i * PATH_STEP <= until; i++) {
            Vec3 next = spin.spunTo(t + i * PATH_STEP), way = next.subtract(last).multiply(1, 0, 1);
            if (way.lengthSqr() < 1e-6) {
                continue;
            }
            way = way.normalize();
            Vec3 side = new Vec3(way.z, 0, -way.x);
            float fade = shown * (1 - (i - 1f) / steps);
            float d = (float) ColossusStrike.DISC;
            lane(buffer, matrix, x, y + 0.07f, z, last, next, side, 0, d, 0.07f * fade);
            lane(buffer, matrix, x, y + 0.08f, z, last, next, side, 0, 0.45f, 0.6f * fade);
            lane(buffer, matrix, x, y + 0.08f, z, last, next, side, d - 0.2f, 0.2f, 0.55f * fade);
            lane(buffer, matrix, x, y + 0.08f, z, last, next, side, -d + 0.2f, 0.2f, 0.55f * fade);
            last = next;
        }
    }

    /** A piece of a lane on the ground from one point to the next, {@code half} to each side of {@code off} to the side. */
    private static void lane(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, Vec3 from, Vec3 to, Vec3 side,
                             float off, float half, float alpha) {
        Vec3 a = side.scale(off - half), b = side.scale(off + half);
        for (Vec3 at : new Vec3[] {from.add(a), from.add(b), to.add(b), to.add(a)}) {
            buffer.addVertex(matrix, x + (float) at.x, y, z + (float) at.z).setColor(1, 0.3f, 0.06f, alpha);
        }
    }

    /** A line on the ground, as a zone: where a row of earth will break out, from where it already has, on; or where the claw darts. */
    static void strip(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z, ColossusStrike.Row row,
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

    /** A low wall of purple light where the player cannot go on (round the arena the fight is in), seen only from near it. */
    private static void edge(BufferBuilder buffer, Matrix4f matrix, float x, float y, float z) {
        boolean out = outside();
        Vec3 middle = ColossusStrike.arenaMiddle(out);
        x += (float) middle.x;
        z += (float) middle.z;
        int pieces = out ? 240 : 96;
        float radius = (float) ColossusStrike.arenaBound(out) + 1.2f, high = 5;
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
