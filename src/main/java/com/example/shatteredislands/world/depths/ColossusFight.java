package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.mixin.ServerGamePacketListenerAccessor;
import com.example.shatteredislands.world.depths.ColossusStrike.Kind;
import com.example.shatteredislands.world.depths.ColossusStrike.Stance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * One player's fight with the Relic Colossus, run by their Descent while they are in their arena.
 *
 * <p>In its first phase the colossus stays in its cave, where nothing can hurt it, and strikes out
 * over the plaza with its limbs, with rocks and with the ground itself (see ColossusStrike). Where a
 * strike will land is shown on the ground before it does. While something sweeps over the ground, nothing
 * is stomped on or grabbed, nor the other way round. Whoever comes near the cave is swatted away at once.
 * Of its two sweeps, the foot along an arc goes after who is further than the plaza's middle, the whole leg
 * on the ground after who is nearer, and either after who is within {@link #SWEEPS_OVERLAP} of it.
 *
 * <p>After {@link #LENGTH} ticks survived it stops, and the colossus has its say; then it comes out of its
 * cave and leaps far into the ruins (ColossusRise), where the dust it raises hides the city being flattened round
 * it (DepthsShape#flattened, for good), a far bigger arena; and the second phase begins there.
 *
 * <p>In the second it stands on four legs, and strikes much as before, with any of them, but
 * never with more than two at a time: it stomps, sweeps a third of the way round itself with a whole leg
 * laid on the ground (on the side that leg is on), grabs who flies and flings rocks; it raises the earth by
 * slamming down its whole ball (rows of earth out all round it), and turns to face the player when it has a mind
 * to. Its limbs reach only so far ({@link ColossusStrike#ARM_REACH}), and only the one nearest the player goes after
 * them, never two at once; whoever is further off it leaps onto. After every
 * {@link #SPIN_AFTER} or so of those it spins, its limbs a disc round it, over the arena and off its edge, growing
 * hotter (its edge, hot, sets who it hits on fire), until it overheats and comes to a stop: then a cooling module
 * comes out of its back while it cools, for {@link ColossusStrike#COOLING_TICKS}; it can be hit once, and is then
 * drawn back in and shut away, the cooling over; three hits in all break it. Nothing else hurts it ({@link RelicColossus}).
 * The spin after that it does not survive: with nothing to cool it, it does not stop, but runs for the edge of the
 * arena nearest where it will lie, bursts against it, leaving one of its magnetic manipulators there, and is flung far
 * over it, past the end of the city, where the fog hides it.
 *
 * <p>The manipulator it left is all there is then; the player may take their time. Once they reach for it (right click)
 * the third phase begins: rocks come out of the fog at them, and the thing comes to life in their hand (ColossusGrab, a
 * cutscene). The rest is fought with it, against a colossus far out in the fog (ColossusHunt).
 *
 * <p>Beaten there, it sets about destroying itself and all round it, in a storm of rubble that reaches up over the fog
 * (ColossusStorm). There its core can be taken; or, too late, all begins again where the third phase did.
 *
 * <p>Its blows go through armour, and take a share of the player's health, not so many hearts.
 */
public final class ColossusFight {
    /** How many phases there are, and how long the first is: three minutes. */
    static final int PHASES = 4;
    public static final int LENGTH = 3 * 60 * 20;
    /** Quiet before the first strike; and between strikes, at the start and near the end. */
    private static final int QUIET = 60, GAP_AT_FIRST = 40, GAP_AT_LAST = 14;
    /** From this much of the phase on, a second strike may come while the first is still on its way. */
    private static final float TWO_FROM = 0.33f;
    /** Ticks from a sweep to a stomp or a grab, and the other way round. */
    private static final int CLEAR = 5;
    /** Ticks after a swat before the next. */
    private static final int SWAT_AGAIN = 14;
    /** How high over the ground the strikes still reach (the catch goes after who is higher), and the rising earth. */
    private static final double REACH_UP = 6, EARTH_UP = 2.6;
    /** For this long after being thrown, the fall does not hurt. */
    private static final int SOFT_LANDING = 70;
    /** How far on either side of the plaza's middle (from the colossus) either sweep may come. */
    static final double SWEEPS_OVERLAP = 5;

    // The second phase.
    /** Quiet after it has roared; the gap between its strikes. */
    private static final int SECOND_QUIET = 40, SECOND_GAP = 22;
    /** How many other attacks it makes between one spin and the next, at least (and up to {@link #SPIN_MORE} more). */
    private static final int SPIN_AFTER = 10, SPIN_MORE = 3;
    /** Once hit, the module is drawn in, and is out again to be hit after this many ticks (as client/depths/ColossusFightView shows it). */
    public static final int MODULE_AGAIN = 30;
    /** Its legs that may be off the ground at once: it stands on the others. */
    private static final int LEGS_OFF = 2;
    /** How far to the side of where it faces the player may be before it may turn; and how far it turns at most. */
    /**
     * It turns once the player is this far off its front, in steps of at most {@link #TURN_STEP}, one after another
     * until they are within {@link #TURN_DONE} of it.
     */
    private static final double TURN_FROM = Math.toRadians(70), TURN_STEP = Math.toRadians(40), TURN_DONE = Math.toRadians(20);
    /** How many pieces of debris, sent back, end the third phase. */
    public static final int HUNT_HITS = 30;
    /** How many hits break the cooling module. */
    public static final int MODULE_HITS = 3;
    /** How high the ball's middle is over its feet (blocks). */
    public static final double BALL = 226 / 16.0, SHELL = 7.4;

    /**
     * Striking out; having its say once the first phase is survived; coming out of its cave; the second phase; flung
     * away, its manipulator left lying; the player picking that up; the third phase; the storm.
     */
    private enum Stage { FIGHTING, SPEAKING, RISING, SECOND, LEFT, GRABBING, HUNT, STORM }

    private static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "colossus"));

    private static final class Running {
        final ColossusStrike strike;
        int time, lastHit = -100;
        boolean caught, hit;

        Running(ColossusStrike strike) {
            this.strike = strike;
        }
    }

    /** What the fight does to the arena's blocks (Descent). */
    interface Ground {
        /** The colossus has landed in the ruins. */
        void flatten();

        /** The storm rises there, and tears the city away. */
        void tear(StormShape storm);

        /** Time runs back: it stands again. */
        void mend();

        /** Whether the sky over there is free for the storm. */
        boolean open(StormShape storm);
    }

    private final ServerLevel sky;
    private final BlockPos middle;
    private final Ground ground;
    private final RandomSource random = RandomSource.create();
    private final List<Running> strikes = new ArrayList<>();
    private int survived, nextId, untilNext = QUIET, untilSwat, soft;
    /** Whether it is turning to face the player, a step at a time. */
    private boolean turning;
    private Kind last;
    /** Where the player was a tick ago, and how they move on average (blocks per tick). */
    private Vec3 before, moving = Vec3.ZERO;
    private boolean stopped;
    private Stage stage = Stage.FIGHTING;
    private int stageTicks;
    // The second phase: where it stands; the module's hits, and the round in which it was last hit; the next spin.
    private Stance stance = Stance.LAIR;
    private int moduleHits, lastModuleHit = -1000, sinceSpin, spinAfter;
    private boolean wrecked;
    /** The seed of the spin that was its last. */
    private int doom;
    /** The third phase: where the manipulator lies follows from this; what is clicked on for it; the hunt, once it is on. */
    private int seed;
    private Interaction manipulatorBox;
    private ColossusHunt hunt;
    /** The fourth phase, once it is on; and how the player was when the third began, for when it begins again. */
    private ColossusStorm storm;
    private float healthBefore;
    /** Who it fights, and with which colossus, as of the last tick. */
    private ServerPlayer player;
    private RelicColossus colossus;

    /** Whether it runs on a Sunheart instead of its own core. */
    final boolean sunheart;

    ColossusFight(ServerLevel sky, BlockPos middle, ServerPlayer player, boolean sunheart, Ground ground) {
        this.sunheart = sunheart;
        this.sky = sky;
        this.middle = middle;
        this.ground = ground;
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.ON, LENGTH));
    }

    /** For the command: goes on from where only {@code left} ticks are left of the phase; with 0, it is survived (or, in the third, won). */
    void skipTo(ServerPlayer player, int left) {
        if (stage == Stage.HUNT && left == 0) {
            hunt.end(player);
            return;
        }
        if (stage == Stage.STORM) {
            storm.end(player);
            return;
        }
        survived = Mth.clamp(LENGTH - left, 0, LENGTH);
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.TIME, LENGTH - survived));
    }

    /** Whether the colossus is coming out of its cave (a cutscene, on the client). */
    boolean rising() {
        return stage == Stage.RISING;
    }

    /** Whether the arena is the second phase's (from when it lands in the ruins). */
    boolean outside() {
        return stage.compareTo(Stage.SECOND) >= 0 || stage == Stage.RISING && stageTicks >= ColossusRise.LANDS;
    }

    /** Whether the player is in the cutscene of picking up the manipulator: nothing hurts them then. */
    boolean grabbing() {
        return stage == Stage.GRABBING;
    }

    /** Whether nothing can hurt the player just now. */
    boolean untouchable() {
        return grabbing() || stage == Stage.STORM && storm.untouchable();
    }

    /** Whether the fourth phase is on: the player may go up out of the Depths then, and the storm holds them. */
    boolean storming() {
        return stage == Stage.STORM;
    }

    /** Whether the player has their hands full with the manipulator: nothing else can be used, nor is there any flying. */
    boolean handsFull() {
        return stage == Stage.GRABBING || stage == Stage.HUNT || stage == Stage.STORM && storm.handsFull();
    }

    /** Whether the player has its core: it is beaten, whatever comes now. */
    boolean taken() {
        return storm != null && storm.taken();
    }

    /** Where the storm rose, once it has. */
    StormShape shape() {
        return storm == null ? null : storm.shape();
    }

    /** Whether the storm could rise where it would stand. */
    boolean open(HuntPlace place) {
        return ground.open(StormShape.at(place));
    }

    boolean stopped() {
        return stopped;
    }

    /** The arena's middle, in the world. */
    Vec3 origin() {
        return Vec3.atBottomCenterOf(middle);
    }

    /** Ends it, won or not. */
    void stop() {
        stopped = true;
        strikes.clear();
        moduleBox(null);
        if (storm != null) {
            storm.stop();
        }
        if (manipulatorBox != null) {
            manipulatorBox.discard();
            manipulatorBox = null;
        }
    }

    /** For the command: straight to the colossus coming out of its cave. */
    void rise(ServerPlayer player) {
        strikes.clear();
        survived = LENGTH;
        stage = Stage.RISING;
        stageTicks = 0;
        Vec3 view = Vec3.atBottomCenterOf(middle).add(ColossusRise.VIEW);
        player.stopRiding();
        player.teleportTo(sky, view.x, view.y, view.z, 180, 0);
        player.setDeltaMovement(Vec3.ZERO);
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.RISE, 0));
    }

    /**
     * Where the colossus is kept once it is all over: where it lies, but no further than the arena goes (it lies past
     * the end of it, where the client draws it: there it would be in nobody's care).
     */
    Vec3 restsAt() {
        return Vec3.atBottomCenterOf(middle).add(within(stance.at()));
    }

    /** That place on the ground, but within the arena's ground. */
    private static Vec3 within(Vec3 at) {
        double out = Math.hypot(at.x, at.z), most = DepthsShape.GROUND - 12;
        return out > most ? new Vec3(at.x * most / out, 0, at.z * most / out) : new Vec3(at.x, 0, at.z);
    }

    float restsFacing() {
        return stance.yaw() * Mth.RAD_TO_DEG;
    }

    // ---- The third phase ----

    /** It is flung away: its manipulator lies there, to be picked up. */
    private void leave(ServerPlayer player, int seed) {
        this.seed = seed;
        stage = Stage.LEFT;
        stageTicks = 0;
        strikes.clear();
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.LEFT, seed));
    }

    /** While it lies there: a box to click on, kept there. */
    private void offerManipulator() {
        if (manipulatorBox == null || manipulatorBox.isRemoved()) {
            manipulatorBox = box(origin().add(ColossusGrab.lies(seed)), 2.4, MANIPULATOR_TAG);
        }
    }

    /** Someone has reached for the box round the manipulator: whether it was this fight's, and they are picking it up now. */
    boolean manipulatorClicked(ServerPlayer player, net.minecraft.world.entity.Entity box) {
        if (stage != Stage.LEFT || box != manipulatorBox || player != this.player || player.isSpectator()) {
            return false;
        }
        grab(player);
        return true;
    }

    /** For the command: straight to picking up the manipulator, the city flattened. */
    void grabNow(ServerPlayer player) {
        ground.flatten();
        this.player = player;
        seed = random.nextInt();
        stance = Stance.standing(0, DepthsShape.THROWN_Z, Math.PI);
        grab(player);
    }

    private void grab(ServerPlayer player) {
        stage = Stage.GRABBING;
        stageTicks = 0;
        strikes.clear();
        if (manipulatorBox != null) {
            manipulatorBox.discard();
            manipulatorBox = null;
        }
        Vec3 at = origin().add(ColossusGrab.stands(seed));
        player.closeContainer();
        player.stopRiding();
        player.stopFallFlying();
        player.teleportTo(sky, at.x, at.y, at.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.GRAB, seed));
    }

    private boolean tickThird(ServerPlayer player, RelicColossus colossus) {
        if (colossus != null && !colossus.isHidden()) {
            // Out of the way: the client draws it in the fog, or what shows of it.
            Vec3 rests = restsAt();
            colossus.moveTo(rests.x, rests.y, rests.z, restsFacing(), 0);
            colossus.setHidden(true);
        }
        Vec3 at = watch(player);
        stageTicks++;
        if (stage == Stage.LEFT) {
            offerManipulator();
            return false;
        }
        if (stage == Stage.HUNT) {
            if (hunt.tick(player, colossus, at, moving)) {
                storm(player, StormShape.at(hunt.fell()));
            }
            return false;
        }
        if (stage == Stage.STORM) {
            switch (storm.tick(player, colossus, at)) {
                case WON -> {
                    PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.DONE, 0));
                    return true;
                }
                case AGAIN -> {
                    // As it was when the third phase began.
                    storm.stop();
                    ColossusStorm.sweep(sky, middle, storm.shape());
                    storm = null;
                    Vec3 stands = origin().add(ColossusGrab.stands(seed));
                    player.teleportTo(sky, stands.x, stands.y, stands.z, 0, 0);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.setHealth(Math.max(player.getHealth(), healthBefore));
                    hunt(player);
                }
                default -> { }
            }
            return false;
        }
        player.resetFallDistance();
        ((ServerGamePacketListenerAccessor) player.connection).shatteredislands$setAboveGroundTickCount(0);
        if (stageTicks >= ColossusGrab.LENGTH) {
            hunt(player);
        }
        return false;
    }

    private void hunt(ServerPlayer player) {
        stage = Stage.HUNT;
        hunt = new ColossusHunt(this, random);
        before = null;
        healthBefore = player.getHealth();
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.HUNT, ColossusHunt.HITS));
    }

    private void storm(ServerPlayer player, StormShape shape) {
        stage = Stage.STORM;
        stageTicks = 0;
        hunt = null;
        ground.tear(shape);
        storm = new ColossusStorm(this, sky, middle, shape, player);
    }

    /** For the command: straight to the storm, the city flattened; or on to where only {@code left} ticks of it are left, if that is not below 0. */
    void stormNow(ServerPlayer player, int left) {
        ground.flatten();
        this.player = player;
        strikes.clear();
        seed = random.nextInt();
        healthBefore = player.getMaxHealth();
        stance = Stance.standing(0, DepthsShape.THROWN_Z, Math.PI);
        StormShape shape = StormShape.at(HuntPlace.FIRST);
        Vec3 at = origin().add(0, 1, DepthsShape.SECOND_Z).subtract(shape.inward.scale(44));
        player.stopRiding();
        player.teleportTo(sky, at.x, at.y, at.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        storm(player, shape);
        if (left >= 0) {
            storm.skipTo(player, left);
        }
    }

    /** The storm has burst: while the player watches that, all of it is put back. */
    void mend() {
        ground.mend();
    }

    /** What the player has yet to be given for it all; empty if nothing. */
    net.minecraft.world.item.ItemStack owed() {
        return storm == null ? net.minecraft.world.item.ItemStack.EMPTY : storm.owed();
    }

    /** Someone has struck at a power node or the core, or reached for it: whether it was this fight's. */
    boolean stormTouched(ServerPlayer player, net.minecraft.world.entity.Entity box, boolean struck) {
        return stage == Stage.STORM && player == this.player && storm.touched(player, box, struck);
    }

    /** The player holds the manipulator on, or lets it go (from the client). */
    void grip(ServerPlayer player, boolean hold) {
        if (stage == Stage.HUNT) {
            hunt.grip(player, hold);
        }
    }

    /** @return true once the colossus is beaten for good: its core taken */
    boolean tick(ServerPlayer player, RelicColossus colossus) {
        this.player = player;
        this.colossus = colossus;
        if (stage == Stage.SECOND) {
            return tickSecond(player, colossus);
        }
        if (stage.compareTo(Stage.SECOND) > 0) {
            return tickThird(player, colossus);
        }
        if (stage != Stage.FIGHTING) {
            return afterwards(player);
        }
        if (player.isSpectator() && survived < LENGTH) {
            return false;
        }
        Vec3 at = watch(player);

        survived++;
        if (survived % 20 == 0) {
            // The client counts for itself (client/depths/ColossusHud); this keeps it right.
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.TIME, Math.max(0, LENGTH - survived)));
        }
        Boolean held = tickStrikes(player, at, colossus);
        if (held == null) {
            return false;  // it was a deadly blow (see Descent#collapse)
        }
        if (survived >= LENGTH && !held) {
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.OVER, 0));
            strikes.clear();
            stage = Stage.SPEAKING;
            stageTicks = 0;
            return false;
        }

        untilSwat--;
        untilNext--;
        if (soft == 0 && untilSwat <= 0 && at.y < REACH_UP && Math.hypot(at.x, at.z - ColossusStrike.MOUTH_Z) < ColossusStrike.CLOSE
                && fits(Kind.SWAT)) {
            swat(player, at);
        } else if (untilNext <= 0) {
            strike(player, at);
        }
        return false;
    }

    /** Where the player is, from the middle; and how they move on average. */
    private Vec3 watch(ServerPlayer player) {
        Vec3 at = player.position().subtract(Vec3.atBottomCenterOf(middle));
        if (before != null) {
            Vec3 step = at.subtract(before);
            moving = moving.lerp(step.lengthSqr() > 9 ? Vec3.ZERO : step, 0.25);
        }
        before = at;
        return at;
    }

    /** One tick of each strike going on. @return whether the player is held in a claw; null if they have been dealt a deadly blow */
    private Boolean tickStrikes(ServerPlayer player, Vec3 at, RelicColossus colossus) {
        boolean held = false;
        for (Iterator<Running> it = strikes.iterator(); it.hasNext(); ) {
            Running running = it.next();
            running.time++;
            tickStrike(player, at, running, colossus);
            if (stopped || !player.isAlive()) {
                return null;
            }
            held |= running.caught && running.time < running.strike.throwsAt();
            if (running.time >= running.strike.ends(running.caught)) {
                it.remove();
                if (running.strike.kind().body()) {
                    stance = running.strike.endStance();
                    if (running.strike.doomed()) {
                        wrecked = true;
                        doom = running.strike.seed();
                    }
                }
            }
        }
        if (held) {
            soft = SOFT_LANDING;
        }
        if (soft > 0) {
            // The client has them in the claw, then in the air: neither counts as flying or falling.
            soft--;
            player.resetFallDistance();
            ((ServerGamePacketListenerAccessor) player.connection).shatteredislands$setAboveGroundTickCount(0);
            untilNext = Math.max(untilNext, 25);
        }
        return held;
    }

    /** Once the first phase is over: it speaks, then comes out. */
    private boolean afterwards(ServerPlayer player) {
        stageTicks++;
        if (stage == Stage.SPEAKING) {
            if (stageTicks >= ColossusRise.AFTER_OVER) {
                rise(player);
            }
            return false;
        }
        // The cutscene holds them where they watch from: neither flying nor falling counts.
        player.resetFallDistance();
        ((ServerGamePacketListenerAccessor) player.connection).shatteredislands$setAboveGroundTickCount(0);
        if (stageTicks == ColossusRise.LANDS) {
            Vec3 at = player.position().subtract(Vec3.atBottomCenterOf(middle)), on = ColossusRise.LANDING;
            if (Math.hypot(at.x - on.x, at.z - on.z) < ColossusRise.CRUSH) {
                hit(player, null, 0.25f, away(at, on.x, on.z, 1.6, 0.6));
            }
        }
        if (stageTicks == ColossusRise.FLATTENS) {
            // Behind the dust.
            ground.flatten();
        }
        if (stageTicks >= ColossusRise.LENGTH) {
            stage = Stage.SECOND;
            stance = Stance.standing(ColossusRise.LANDING.x, ColossusRise.LANDING.z, ColossusRise.yaw(ColossusRise.LENGTH));
            untilNext = SECOND_QUIET;
            sinceSpin = 0;
            spinAfter = SPIN_AFTER + random.nextInt(SPIN_MORE + 1);
            before = null;
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.SECOND, 0));
        }
        return false;
    }

    // ---- Striking out ----

    /** Too near: at once, with whichever limb is free, or else with the one that has only begun something. */
    private void swat(ServerPlayer player, Vec3 at) {
        int limb = freeLimb(at.x >= 0 ? 0 : 1);
        if (limb < 0) {
            limb = at.x >= 0 ? 0 : 1;
        }
        begin(player, ColossusStrike.fromLair(nextId++, Kind.SWAT, limb, (float) at.x, 0, (float) at.z, 0));
        untilSwat = strikes.getLast().strike.struck() + SWAT_AGAIN;
        untilNext = Math.max(untilNext, 30);
    }

    private void strike(ServerPlayer player, Vec3 at) {
        boolean flying = at.y > REACH_UP - 1 && !player.onGround();
        Kind kind = flying ? fits(Kind.CATCH) ? Kind.CATCH : null : pick(at);
        if (kind == null) {
            untilNext = 4;
            return;
        }
        Vec3 aim = aim(kind, at);
        if (kind == Kind.SWEEP || kind == Kind.REAP) {
            kind = sweepFor(aim);
            if (kind == null) {
                untilNext = 4;
                return;
            }
        }
        int limb = !kind.limbed() ? 0 : freeLimb(random.nextInt(5) == 0 ? random.nextInt(2) : aim.x >= 0 ? 0 : 1);
        if (limb < 0) {
            untilNext = 4;
            return;
        }
        ColossusStrike strike = ColossusStrike.fromLair(nextId++, kind, limb, (float) aim.x, flying ? (float) at.y : 0, (float) aim.z, random.nextInt());
        begin(player, strike);
        last = kind;
        float done = survived / (float) LENGTH;
        untilNext = done > TWO_FROM && random.nextFloat() < 0.2f + 0.3f * done ? 18
                : strike.struck() + Mth.lerpInt(done, GAP_AT_FIRST, GAP_AT_LAST);
    }

    /** A little ahead of who runs, so that running straight on does not always do; within the plaza. */
    private Vec3 aim(Kind kind, Vec3 at) {
        double ahead = switch (kind) {
            case STOMP -> 14;
            case CATCH -> 11;
            case DEBRIS -> 32;
            case QUAKE -> 24;
            case JUMP -> 30;
            default -> 0;
        } * (0.5 + random.nextDouble() * 0.6);
        Vec3 aim = at.add(moving.x * ahead, 0, moving.z * ahead);
        boolean outside = stage == Stage.SECOND;
        if (outside && (kind == Kind.STOMP || kind == Kind.CATCH)) {
            // No further than its limbs reach.
            Vec3 off = aim.subtract(stance.at()).multiply(1, 0, 1);
            if (off.length() > ColossusStrike.ARM_REACH) {
                aim = stance.at().add(off.scale(ColossusStrike.ARM_REACH / off.length())).add(0, aim.y, 0);
            }
        }
        // Within the arena; where it leaps, far enough in that it stands in it.
        double keep = kind == Kind.JUMP ? ColossusStrike.JUMP_KEEP_IN : 1;
        Vec3 middle = ColossusStrike.arenaMiddle(outside), off = aim.subtract(middle).multiply(1, 0, 1);
        double out = off.length(), bound = ColossusStrike.arenaBound(outside);
        return out > bound - keep ? middle.add(off.scale((bound - keep) / out)).add(0, aim.y, 0) : aim;
    }

    /**
     * Which sweep goes after someone there: the foot along an arc beyond the plaza's middle, the whole leg on the
     * ground before it, and within {@link #SWEEPS_OVERLAP} of it either; one that goes with what is going on, or null.
     */
    private Kind sweepFor(Vec3 aim) {
        double out = Math.hypot(aim.x, aim.z - DepthsShape.LAIR_Z), middle = -DepthsShape.LAIR_Z;
        boolean reap = out < middle + SWEEPS_OVERLAP && fits(Kind.REAP), sweep = out > middle - SWEEPS_OVERLAP && fits(Kind.SWEEP);
        if (reap && sweep) {
            return random.nextBoolean() ? Kind.REAP : Kind.SWEEP;
        }
        return reap ? Kind.REAP : sweep ? Kind.SWEEP : null;
    }

    /** What it does as a rule, as often as it is in here (its two sweeps share their places: see {@link #sweepFor}). */
    private static final Kind[] USUAL = {Kind.STOMP, Kind.STOMP, Kind.STOMP, Kind.SWEEP, Kind.SWEEP, Kind.REAP, Kind.REAP,
            Kind.CATCH, Kind.CATCH, Kind.DEBRIS, Kind.DEBRIS, Kind.DEBRIS, Kind.QUAKE, Kind.QUAKE, Kind.QUAKE};

    /** Something other than the last time that goes with what is still going on; null if there is nothing. */
    private Kind pick(Vec3 at) {
        List<Kind> kinds = new ArrayList<>(List.of(USUAL));
        // A sweep is a sweep, whichever of the two it turns out to be.
        kinds.replaceAll(kind -> kind == Kind.REAP ? Kind.SWEEP : kind);
        Kind lastKind = last == Kind.REAP ? Kind.SWEEP : last;
        kinds.removeIf(kind -> kind == lastKind || kind != Kind.SWEEP && !fits(kind));
        return kinds.isEmpty() ? null : kinds.get(random.nextInt(kinds.size()));
    }

    /** Whether nothing going on rules it out ({@link Kind#goesWith}). */
    private boolean fits(Kind kind) {
        return strikes.stream().allMatch(running -> running.strike.kind().goesWith(kind)
                || !running.strike.kind().body() && !kind.body()
                && running.time > (running.caught ? running.strike.throwsAt() : running.strike.struck()) + CLEAR);
    }

    /** A limb that has no blow still to deal, this one if possible; -1 if there is none. */
    private int freeLimb(int wanted) {
        for (int limb : new int[] {wanted, 1 - wanted}) {
            if (strikes.stream().noneMatch(running -> running.strike.kind().limbed() && running.strike.limb() == limb && busy(running))) {
                return limb;
            }
        }
        return -1;
    }

    private static boolean busy(Running running) {
        int until = running.caught ? running.strike.throwsAt()
                : running.strike.kind().lasting() ? running.strike.lands() + 6 : running.strike.struck();
        return running.time <= until;
    }

    private void begin(ServerPlayer player, ColossusStrike strike) {
        // What the limb was doing is off; what goes on by itself goes on.
        strikes.removeIf(running -> strike.kind().limbed() && running.strike.limb() == strike.limb() && !running.strike.kind().lasting());
        strikes.add(new Running(strike));
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Strike(strike));
    }

    // ---- The second phase ----

    private boolean tickSecond(ServerPlayer player, RelicColossus colossus) {
        Vec3 at = watch(player);
        if (tickStrikes(player, at, colossus) == null) {
            return false;
        }
        place(colossus);
        moduleBox(cooling());
        throwWhileSpinning(player, at);
        if (wrecked) {
            leave(player, doom);
            return false;
        }
        untilNext--;
        if (player.isSpectator() || strikes.stream().anyMatch(running -> running.strike.kind().body()) || untilNext > 0) {
            return false;
        }
        if (sinceSpin >= spinAfter) {
            // With everything else done first.
            if (strikes.isEmpty()) {
                spin(player, at);
            } else {
                untilNext = 4;
            }
            return false;
        }
        boolean flying = at.y > REACH_UP - 1 && !player.onGround();
        boolean limbsBusy = strikes.stream().anyMatch(running -> running.strike.kind().limbed());
        double aside = Mth.wrapDegrees(Math.toDegrees(Math.atan2(at.x - stance.x(), at.z - stance.z()) - stance.facing())) * Mth.DEG_TO_RAD;
        boolean turn = turning ? Math.abs(aside) > TURN_DONE : last != Kind.TURN && Math.abs(aside) > TURN_FROM && random.nextFloat() < 0.55f;
        boolean starts = !turning;
        turning = turn && !flying && !limbsBusy;
        if (turning && starts && !strikes.stream().anyMatch(running -> running.strike.kind() == Kind.DEBRIS)) {
            // As it turns to face them, it flings rocks their way.
            Vec3 aim = aim(Kind.DEBRIS, at);
            begin(player, new ColossusStrike(nextId++, Kind.DEBRIS, 0, (float) aim.x, 0, (float) aim.z, random.nextInt(), stance));
        }
        if (turning) {
            // It has a mind to face them, a step at a time; the yaw goes against the way a Zone measures.
            begin(player, new ColossusStrike(nextId++, Kind.TURN, 0, (float) -Mth.clamp(aside, -TURN_STEP, TURN_STEP), 0, 0, 0, stance));
            last = Kind.TURN;
            untilNext = 2;
            return false;
        }
        // Out of its limbs' reach, it leaps after them (or reaches them otherwise).
        boolean far = Math.hypot(at.x - stance.x(), at.z - stance.z()) > ColossusStrike.ARM_REACH;
        Kind kind = flying && !far ? Kind.CATCH : pickSecond(at, far);
        int limb = kind == null || !kind.limbed() ? 0 : legFor(kind, at);
        if (kind == null || limb < 0) {
            untilNext = 4;
            return false;
        }
        Vec3 aim = aim(kind, at);
        ColossusStrike strike = new ColossusStrike(nextId++, kind, limb, (float) aim.x, flying ? (float) at.y : 0, (float) aim.z, random.nextInt(), stance);
        begin(player, strike);
        last = kind;
        sinceSpin++;
        untilNext = kind == Kind.SLAM || kind == Kind.JUMP ? strike.ends(false) + 10
                : random.nextFloat() < 0.35f ? 16 : strike.struck() + SECOND_GAP;
        return false;
    }

    /** What it does, as often as it is in here (its turning and spinning come by themselves); and to who is out of reach. */
    private static final Kind[] SECOND_USUAL = {Kind.STOMP, Kind.STOMP, Kind.STOMP, Kind.REAP, Kind.REAP, Kind.REAP,
            Kind.DEBRIS, Kind.DEBRIS, Kind.SLAM, Kind.SLAM, Kind.SLAM};
    private static final Kind[] SECOND_FAR = {Kind.JUMP, Kind.JUMP, Kind.JUMP, Kind.DEBRIS, Kind.SLAM};

    private Kind pickSecond(Vec3 at, boolean far) {
        List<Kind> kinds = new ArrayList<>(List.of(far ? SECOND_FAR : SECOND_USUAL));
        kinds.removeIf(kind -> kind == last && kind != Kind.JUMP || !fits(kind) || kind.limbed() && legFor(kind, at) < 0
                || (kind == Kind.SLAM || kind == Kind.JUMP) && !strikes.isEmpty());
        return kinds.isEmpty() ? null : kinds.get(random.nextInt(kinds.size()));
    }

    /**
     * The leg it does it with: the one nearest the player (for the sweep, the one whose side they are on), if it is free
     * and enough others stand; if it is busy, none: two limbs never go after them at once, but another may once they
     * are nearer it. -1 for none.
     */
    private int legFor(Kind kind, Vec3 at) {
        long off = strikes.stream().filter(running -> running.strike.kind().limbed() && !running.strike.home(running.time, running.caught)).count();
        double reach = kind == Kind.REAP ? ColossusStrike.OUT_REAP : ColossusStrike.ARM_REACH;
        if (off >= LEGS_OFF || Math.hypot(at.x - stance.x(), at.z - stance.z()) > reach) {
            return -1;
        }
        double toward = Math.atan2(at.x - stance.x(), at.z - stance.z());
        Comparator<Integer> nearest = kind == Kind.REAP
                ? Comparator.comparingDouble(leg -> Math.abs(Mth.wrapDegrees(Math.toDegrees(toward - stance.legAngle(leg)))))
                : Comparator.comparingDouble(leg -> stance.foot(leg).distanceToSqr(at.x, 0, at.z));
        int leg = IntStream.range(0, 4).boxed().min(nearest).orElseThrow();
        boolean busy = strikes.stream().anyMatch(running -> running.strike.kind().limbed() && running.strike.limb() == leg);
        boolean sideways = kind == Kind.REAP && Math.abs(Mth.wrapDegrees(Math.toDegrees(toward - stance.legAngle(leg)))) >= 55;
        return busy || sideways ? -1 : leg;
    }

    private void spin(ServerPlayer player, Vec3 at) {
        boolean doomed = moduleHits >= MODULE_HITS;
        double way = Math.atan2(at.x - stance.x(), at.z - stance.z());
        ColossusStrike strike = new ColossusStrike(nextId++, Kind.SPIN, 0, (float) way, doomed ? 1 : 0, 0, random.nextInt(), stance);
        begin(player, strike);
        last = Kind.SPIN;
        lastModuleHit = -1000;
        sinceSpin = 0;
        spinAfter = SPIN_AFTER + random.nextInt(SPIN_MORE + 1);
        untilNext = strike.ends(false) + SECOND_QUIET;
    }

    /** Keeps the colossus where it is seen to be, for what hits it. */
    private void place(RelicColossus colossus) {
        if (colossus == null) {
            return;
        }
        ColossusStrike.Body body = body();
        Vec3 at = Vec3.atBottomCenterOf(middle).add(within(body.at()));
        float yaw = (float) body.yaw() * Mth.RAD_TO_DEG;
        colossus.moveTo(at.x, at.y, at.z, yaw, 0);
        colossus.setYBodyRot(yaw);
        colossus.setYHeadRot(yaw);
        colossus.setDeltaMovement(Vec3.ZERO);
    }

    private ColossusStrike.Body body() {
        for (Running running : strikes) {
            if (running.strike.kind().body()) {
                return running.strike.body(running.time);
            }
        }
        return new ColossusStrike.Body(stance.at(), stance.yaw());
    }

    // ---- The cooling module ----

    /** The spin, while its module is out to be hit; or null. */
    private Running cooling() {
        if (player == null || moduleHits >= MODULE_HITS) {
            return null;
        }
        for (Running running : strikes) {
            ColossusStrike strike = running.strike;
            if (strike.kind() == Kind.SPIN && !strike.doomed() && running.time >= ColossusStrike.MODULE_OUT && running.time <= ColossusStrike.MODULE_IN) {
                return running;
            }
        }
        return null;
    }

    /**
     * What is hit for the module, while it is out: an invisible box round it (an Interaction, as the colossus' own box
     * is all of it), kept where it is; gone when it is not out.
     */
    private void moduleBox(Running spin) {
        if (spin == null) {
            if (moduleBox != null) {
                moduleBox.discard();
                moduleBox = null;
            }
            return;
        }
        Vec3 at = Vec3.atBottomCenterOf(middle).add(spin.strike.modulePoint(spin.time)).subtract(0, MODULE_BOX / 2, 0);
        if (moduleBox == null || moduleBox.isRemoved()) {
            moduleBox = box(at, MODULE_BOX, MODULE_TAG);
        }
        if (moduleBox != null) {
            moduleBox.setPos(at);
        }
    }

    /** An invisible box to be struck or clicked on, its bottom's middle there, with that tag. */
    Interaction box(Vec3 at, double size, String name) {
        return box(sky, at, size, name);
    }

    static Interaction box(ServerLevel sky, Vec3 at, double size, String name) {
        Interaction box = EntityType.INTERACTION.create(sky);
        if (box == null) {
            return null;
        }
        net.minecraft.nbt.CompoundTag tag = box.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        tag.putFloat("width", (float) size);
        tag.putFloat("height", (float) size);
        box.load(tag);
        box.addTag(name);
        box.setPos(at);
        sky.addFreshEntity(box);
        return box;
    }

    /** The size of the box round the module (blocks), and the tag it has. */
    private static final double MODULE_BOX = 3.2;
    static final String MODULE_TAG = ShatteredIslands.MOD_ID + "_module", MANIPULATOR_TAG = ShatteredIslands.MOD_ID + "_manipulator";
    private Interaction moduleBox;

    /** Someone has struck at the box round the module: whether it was this fight's. */
    boolean moduleStruck(net.minecraft.world.entity.Entity box) {
        Running spin = cooling();
        return box == moduleBox && spin != null && strikeModule(spin);
    }

    /** Something has hit the colossus there (in the world), as a shot does: whether that was its cooling module, out. */
    boolean moduleHit(RelicColossus hit, Vec3 at) {
        Running spin = cooling();
        if (hit != colossus || spin == null) {
            return false;
        }
        Vec3 module = Vec3.atBottomCenterOf(middle).add(spin.strike.modulePoint(spin.time));
        return at.distanceTo(module) < MODULE_BOX && strikeModule(spin);
    }

    /** The module is hit, if not just now (on the server, but for the time on the client): sparks, it goes in, cooling over. */
    private boolean strikeModule(Running running) {
        ColossusStrike strike = running.strike;
        if (running.time - lastModuleHit < MODULE_AGAIN) {
            return false;
        }
        Vec3 module = Vec3.atBottomCenterOf(middle).add(strike.modulePoint(running.time));
        lastModuleHit = running.time;
        // Once only: it draws the module in and shuts the lid over it, done cooling (the client does the same).
        // The wait for what follows the spin was counted from its start: shortened as much as the spin is.
        untilNext -= Math.max(0, ColossusStrike.MODULE_IN - running.time);
        running.time = Math.max(running.time, ColossusStrike.MODULE_IN);
        moduleHits++;
        boolean broken = moduleHits >= MODULE_HITS;
        sky.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, true, module.x, module.y, module.z, broken ? 80 : 30, 0.7, 0.7, 0.7, 0.4);
        sky.sendParticles(player, ParticleTypes.LAVA, true, module.x, module.y, module.z, broken ? 20 : 6, 0.4, 0.4, 0.4, 0);
        sky.sendParticles(player, ParticleTypes.LARGE_SMOKE, true, module.x, module.y, module.z, broken ? 30 : 8, 0.5, 0.5, 0.5, 0.05);
        sky.playSound(null, module.x, module.y, module.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.4f, 1.3f);
        sky.playSound(null, module.x, module.y, module.z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.6f, 0.6f);
        if (broken) {
            // The next spin will be its last.
            ColossusStorm.say(player, "cooling");
            sky.playSound(null, module.x, module.y, module.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2.5f, 0.8f);
        }
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.MODULE, moduleHits));
        moduleBox(null);
        return true;
    }

    // ---- Rocks while it spins ----

    /** How long between the rocks it tears up and flings while it spins, and until the next. */
    private static final int SPIN_ROCKS_EVERY = 70;
    private int untilSpinRocks;

    /** While the disc spins, it flings rocks at the player now and then, torn up round it as it goes. */
    private void throwWhileSpinning(ServerPlayer player, Vec3 at) {
        Running spin = strikes.stream().filter(running -> running.strike.kind() == Kind.SPIN).findFirst().orElse(null);
        if (spin == null || player.isSpectator()) {
            untilSpinRocks = SPIN_ROCKS_EVERY / 2;
            return;
        }
        ColossusStrike strike = spin.strike;
        int until = strike.doomed() ? strike.burstsAt() - 30 : ColossusStrike.SPUN - 30;
        if (spin.time < ColossusStrike.FOLD + 20 || spin.time > until || --untilSpinRocks > 0) {
            return;
        }
        untilSpinRocks = SPIN_ROCKS_EVERY;
        ColossusStrike.Body body = strike.body(spin.time);
        Stance now = Stance.standing(body.at().x, body.at().z, body.yaw());
        Vec3 aim = aim(Kind.DEBRIS, at);
        begin(player, new ColossusStrike(nextId++, Kind.DEBRIS, 0, (float) aim.x, 0, (float) aim.z, random.nextInt(), now));
    }

    // ---- Blows ----

    private void tickStrike(ServerPlayer player, Vec3 at, Running running, RelicColossus colossus) {
        ColossusStrike strike = running.strike;
        int time = running.time;
        switch (strike.kind()) {
            case STOMP -> {
                if (time == strike.lands() && at.y < REACH_UP && strike.zone().has(at.x, at.z)) {
                    hit(player, colossus, 0.3f, away(at, strike.x(), strike.z(), 0.9, 0.5));
                }
            }
            case SWEEP, REAP -> {
                if (at.y < REACH_UP && strike.swungOver(time, at.x, at.z)) {
                    // Swept along with it.
                    double way = strike.startSide() * (strike.stance().out() ? -1 : 1);
                    Vec3 push = strike.stance().out()
                            ? sideways(at, strike.stance(), way)
                            : new Vec3(strike.limb() == 0 ? -1.3 : 1.3, 0.55, 0.3);
                    hit(player, colossus, 0.25f, push);
                }
            }
            case QUAKE -> {
                if (time == strike.lands() && at.y < REACH_UP && strike.zone().has(at.x, at.z)) {
                    running.hit = true;
                    hit(player, colossus, 0.3f, away(at, strike.zone().x(), strike.zone().z(), 0.9, 0.5));
                } else if (!running.hit && at.y < EARTH_UP && strike.raised(time, at.x, at.z)) {
                    running.hit = true;  // one row is enough
                    hit(player, colossus, 0.2f, away(at, strike.zone().x(), strike.zone().z(), 0.35, 0.65));
                }
            }
            case SWAT -> {
                if (at.y < REACH_UP && strike.swungOver(time, at.x, at.z)) {
                    hit(player, colossus, 0.2f, away(at, 0, ColossusStrike.MOUTH_Z - 10, 2.1, 0.55));
                }
            }
            case DEBRIS -> {
                for (ColossusStrike.Rock rock : strike.rocks()) {
                    boolean landed = time == rock.lands() && at.y < 4
                            && Math.hypot(at.x - rock.end().x, at.z - rock.end().z) < ColossusStrike.ROCK_RADIUS;
                    boolean struck = time > rock.leaves() + 8 && time < rock.lands() && at.y > 4 && rock.at(time).distanceTo(at.add(0, 1, 0)) < 2.6;
                    if (landed || struck) {
                        hit(player, colossus, 0.18f, away(at, rock.end().x, rock.end().z, 0.5, 0.35));
                        return;
                    }
                }
            }
            case CATCH -> {
                if (!running.caught && Math.abs(at.y - strike.y()) < REACH_UP && strike.grabs(time, at.x, at.z)
                        && strikes.stream().noneMatch(other -> other.caught && other.time < other.strike.throwsAt())
                        && hit(player, colossus, 0.08f, null)) {
                    running.caught = true;
                    player.stopRiding();
                    player.stopFallFlying();
                    PacketDistributor.sendToPlayer(player, new DescentPayloads.Caught(strike.id(), time));
                } else if (running.caught && time == strike.throwsAt()) {
                    hit(player, colossus, 0.12f, null);  // the client lets them fly
                }
            }
            case SLAM -> {
                Vec3 on = strike.stance().at();
                double out = Math.hypot(at.x - on.x, at.z - on.z);
                if (time == strike.lands() && at.y < REACH_UP && out < ColossusStrike.SLAM_RADIUS) {
                    running.hit = true;
                    hit(player, colossus, 0.35f, away(at, on.x, on.z, 1.2, 0.6));
                } else if (!running.hit && at.y < EARTH_UP && strike.raised(time, at.x, at.z)) {
                    running.hit = true;  // one row is enough
                    hit(player, colossus, 0.2f, away(at, on.x, on.z, 0.35, 0.65));
                }
            }
            case SPIN -> {
                Vec3 body = strike.body(time).at();
                double out = Math.hypot(at.x - body.x, at.z - body.z);
                int whirls = strike.doomed() ? strike.burstsAt() : ColossusStrike.SPUN;
                double heat = strike.heat(time);
                if (time > ColossusStrike.FOLD - 4 && time <= whirls && out < ColossusStrike.DISC + 0.6 && at.y < 3.5 && time - running.lastHit >= 10) {
                    running.lastHit = time;
                    if (hit(player, colossus, 0.25f, away(at, body.x, body.z, 1.3, 0.5))) {
                        burn(player, heat);
                    }
                }
                if (strike.doomed() && time == strike.burstsAt() && out < 14 && hit(player, colossus, 0.25f, away(at, body.x, body.z, 1.5, 0.7))) {
                    burn(player, heat);
                }
            }
            case JUMP -> {
                Vec3 on = new Vec3(strike.x(), 0, strike.z());
                if (time == strike.lands() && at.y < REACH_UP && Math.hypot(at.x - on.x, at.z - on.z) < ColossusStrike.JUMP_RADIUS) {
                    hit(player, colossus, 0.35f, away(at, on.x, on.z, 1.4, 0.6));
                }
            }
            case TURN -> { }
        }
    }

    /** Hot enough, its edge sets who it hits on fire: the hotter, the longer they burn. */
    private static void burn(ServerPlayer player, double heat) {
        if (heat > 0.35) {
            player.igniteForSeconds((float) (2 + 6 * Math.min(1, heat)));
        }
    }

    static Vec3 away(Vec3 at, double x, double z, double speed, double up) {
        Vec3 way = new Vec3(at.x - x, 0, at.z - z);
        way = way.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : way.normalize();
        return way.scale(speed).add(0, up, 0);
    }

    /** Swept round the colossus with the leg: along the way it swings ({@code way} 1 for toward +x of where it is), and a little out. */
    private static Vec3 sideways(Vec3 at, Stance stance, double way) {
        Vec3 out = new Vec3(at.x - stance.x(), 0, at.z - stance.z());
        out = out.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : out.normalize();
        Vec3 round = new Vec3(out.z, 0, -out.x).scale(way);
        return round.scale(1.3).add(out.scale(0.4)).add(0, 0.55, 0);
    }

    /** A blow of the colossus; null if it is not there. */
    static DamageSource damage(ServerLevel sky, RelicColossus colossus) {
        var type = sky.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE);
        return colossus == null ? new DamageSource(type) : new DamageSource(type, colossus);
    }

    /**
     * @param share how much of the player's greatest health it takes (through armour: see the damage type's tags)
     * @param push  the speed it gives them; null for none
     * @return whether it can touch them at all
     */
    boolean hit(ServerPlayer player, RelicColossus colossus, float share, Vec3 push) {
        // A blow from the second limb, or a second rock, counts as well as the first.
        player.invulnerableTime = Math.min(player.invulnerableTime, 10);
        player.hurt(damage(sky, colossus), share * player.getMaxHealth());
        if (stopped || !player.isAlive()) {
            return false;
        }
        if (push != null) {
            player.setDeltaMovement(push);
        }
        // Without a push the client is told no speed at all: it is busy holding or throwing them.
        player.hurtMarked = push != null;
        return true;
    }
}
