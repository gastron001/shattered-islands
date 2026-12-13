package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.mixin.ServerGamePacketListenerAccessor;
import com.example.shatteredislands.world.depths.ColossusStrike.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * One player's fight with the Relic Colossus, run by their Descent while they are in their arena.
 *
 * <p>So far it has one phase: the colossus stays in its cave, where nothing can hurt it, and strikes out
 * over the plaza with its limbs, with rocks and with the ground itself (see ColossusStrike). Where a
 * strike will land is shown on the ground before it does. While something sweeps over the ground, nothing
 * is stomped on or grabbed, nor the other way round. Whoever comes near the cave is swatted away at once.
 * After {@link #LENGTH} ticks survived it stops.
 */
public final class ColossusFight {
    /** How many phases there are so far, and how long the first is: three minutes. */
    static final int PHASES = 1;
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

    private static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "colossus"));

    private static final class Running {
        final ColossusStrike strike;
        int time;
        boolean caught, hit;

        Running(ColossusStrike strike) {
            this.strike = strike;
        }
    }

    private final ServerLevel sky;
    private final BlockPos middle;
    private final RandomSource random = RandomSource.create();
    private final List<Running> strikes = new ArrayList<>();
    private int survived, nextId, untilNext = QUIET, untilSwat, soft;
    private Kind last;
    /** Where the player was a tick ago, and how they move on average (blocks per tick). */
    private Vec3 before, moving = Vec3.ZERO;
    private boolean stopped;

    ColossusFight(ServerLevel sky, BlockPos middle, ServerPlayer player) {
        this.sky = sky;
        this.middle = middle;
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.ON, LENGTH));
    }

    /** For the command: goes on from where only {@code left} ticks are left of the phase; with 0, it is survived. */
    void skipTo(ServerPlayer player, int left) {
        survived = Mth.clamp(LENGTH - left, 0, LENGTH);
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.TIME, LENGTH - survived));
    }

    /** Ends it, won or not. */
    void stop() {
        stopped = true;
        strikes.clear();
    }

    /** @return true once the player has survived the phase */
    boolean tick(ServerPlayer player, RelicColossus colossus) {
        if (player.isSpectator() && survived < LENGTH) {
            return false;
        }
        Vec3 at = player.position().subtract(Vec3.atBottomCenterOf(middle));
        if (before != null) {
            Vec3 step = at.subtract(before);
            moving = moving.lerp(step.lengthSqr() > 9 ? Vec3.ZERO : step, 0.25);
        }
        before = at;

        survived++;
        if (survived % 20 == 0) {
            // The client counts for itself (client/depths/ColossusHud); this keeps it right.
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.TIME, Math.max(0, LENGTH - survived)));
        }
        boolean held = false;
        for (Iterator<Running> it = strikes.iterator(); it.hasNext(); ) {
            Running running = it.next();
            running.time++;
            tickStrike(player, at, running, colossus);
            if (stopped || !player.isAlive()) {
                return false;  // it was a deadly blow (see Descent#collapse)
            }
            held |= running.caught && running.time < running.strike.throwsAt();
            if (running.time >= running.strike.ends(running.caught)) {
                it.remove();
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
        if (survived >= LENGTH && !held) {
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.OVER, 0));
            stop();
            return true;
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

    // ---- Striking out ----

    /** Too near: at once, with whichever limb is free, or else with the one that has only begun something. */
    private void swat(ServerPlayer player, Vec3 at) {
        int limb = freeLimb(at.x >= 0 ? 0 : 1);
        if (limb < 0) {
            limb = at.x >= 0 ? 0 : 1;
        }
        begin(player, new ColossusStrike(nextId++, Kind.SWAT, limb, (float) at.x, 0, (float) at.z, 0));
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
        // A little ahead of who runs, so that running straight on does not always do.
        double ahead = switch (kind) {
            case STOMP -> 14;
            case CATCH -> 11;
            case DEBRIS -> 32;
            case QUAKE -> 24;
            default -> 0;
        } * (0.5 + random.nextDouble() * 0.6);
        Vec3 aim = at.add(moving.x * ahead, 0, moving.z * ahead);
        double out = Math.hypot(aim.x, aim.z);
        if (out > ColossusStrike.BOUND - 1) {
            aim = aim.scale((ColossusStrike.BOUND - 1) / out);
        }
        if (kind == Kind.REAP && !ColossusStrike.canReap(aim.x, aim.z)) {
            kind = Kind.SWEEP;
        }
        int limb = !kind.limbed() ? 0 : freeLimb(random.nextInt(5) == 0 ? random.nextInt(2) : aim.x >= 0 ? 0 : 1);
        if (limb < 0) {
            untilNext = 4;
            return;
        }
        ColossusStrike strike = new ColossusStrike(nextId++, kind, limb, (float) aim.x, flying ? (float) at.y : 0, (float) aim.z, random.nextInt());
        begin(player, strike);
        last = kind;
        float done = survived / (float) LENGTH;
        untilNext = done > TWO_FROM && random.nextFloat() < 0.2f + 0.3f * done ? 18
                : strike.struck() + Mth.lerpInt(done, GAP_AT_FIRST, GAP_AT_LAST);
    }

    /** What it does as a rule, as often as it is in here. */
    private static final Kind[] USUAL = {Kind.STOMP, Kind.STOMP, Kind.STOMP, Kind.SWEEP, Kind.SWEEP, Kind.REAP, Kind.REAP,
            Kind.CATCH, Kind.CATCH, Kind.DEBRIS, Kind.DEBRIS, Kind.DEBRIS, Kind.QUAKE, Kind.QUAKE, Kind.QUAKE};

    /** Something other than the last time that goes with what is still going on; null if there is nothing. */
    private Kind pick(Vec3 at) {
        List<Kind> kinds = new ArrayList<>(List.of(USUAL));
        kinds.removeIf(kind -> kind == last || !fits(kind) || kind == Kind.REAP && !ColossusStrike.canReap(at.x, at.z));
        return kinds.isEmpty() ? null : kinds.get(random.nextInt(kinds.size()));
    }

    /** Whether nothing going on rules it out ({@link Kind#goesWith}). */
    private boolean fits(Kind kind) {
        return strikes.stream().allMatch(running -> running.strike.kind().goesWith(kind)
                || running.time > (running.caught ? running.strike.throwsAt() : running.strike.struck()) + CLEAR);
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

    // ---- Blows ----

    private void tickStrike(ServerPlayer player, Vec3 at, Running running, RelicColossus colossus) {
        ColossusStrike strike = running.strike;
        int time = running.time;
        switch (strike.kind()) {
            case STOMP -> {
                if (time == strike.lands() && at.y < REACH_UP && strike.zone().has(at.x, at.z)) {
                    hit(player, colossus, 14, away(at, strike.x(), strike.z(), 0.9, 0.5));
                }
            }
            case SWEEP, REAP -> {
                if (at.y < REACH_UP && strike.swungOver(time, at.x, at.z)) {
                    // Swept along with it.
                    hit(player, colossus, 12, new Vec3(strike.limb() == 0 ? -1.3 : 1.3, 0.55, 0.3));
                }
            }
            case QUAKE -> {
                if (time == strike.lands() && at.y < REACH_UP && strike.zone().has(at.x, at.z)) {
                    running.hit = true;
                    hit(player, colossus, 14, away(at, strike.zone().x(), strike.zone().z(), 0.9, 0.5));
                } else if (!running.hit && at.y < EARTH_UP && strike.raised(time, at.x, at.z)) {
                    running.hit = true;  // one row is enough
                    hit(player, colossus, 11, away(at, strike.zone().x(), strike.zone().z(), 0.35, 0.65));
                }
            }
            case SWAT -> {
                if (at.y < REACH_UP && strike.swungOver(time, at.x, at.z)) {
                    hit(player, colossus, 10, away(at, 0, ColossusStrike.MOUTH_Z - 10, 2.1, 0.55));
                }
            }
            case DEBRIS -> {
                for (ColossusStrike.Rock rock : strike.rocks()) {
                    boolean landed = time == rock.lands() && at.y < 4
                            && Math.hypot(at.x - rock.end().x, at.z - rock.end().z) < ColossusStrike.ROCK_RADIUS;
                    boolean struck = time > rock.leaves() + 8 && time < rock.lands() && at.y > 4 && rock.at(time).distanceTo(at.add(0, 1, 0)) < 2.6;
                    if (landed || struck) {
                        hit(player, colossus, 9, away(at, rock.end().x, rock.end().z, 0.5, 0.35));
                        return;
                    }
                }
            }
            case CATCH -> {
                if (!running.caught && Math.abs(at.y - strike.y()) < REACH_UP && strike.grabs(time, at.x, at.z)
                        && strikes.stream().noneMatch(other -> other.caught && other.time < other.strike.throwsAt())
                        && hit(player, colossus, 5, null)) {
                    running.caught = true;
                    player.stopRiding();
                    player.stopFallFlying();
                    PacketDistributor.sendToPlayer(player, new DescentPayloads.Caught(strike.id(), time));
                } else if (running.caught && time == strike.throwsAt()) {
                    hit(player, colossus, 7, null);  // the client lets them fly
                }
            }
        }
    }

    private static Vec3 away(Vec3 at, double x, double z, double speed, double up) {
        Vec3 way = new Vec3(at.x - x, 0, at.z - z);
        way = way.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : way.normalize();
        return way.scale(speed).add(0, up, 0);
    }

    /** A blow of the colossus; null if it is not there. */
    static DamageSource damage(ServerLevel sky, RelicColossus colossus) {
        var type = sky.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE);
        return colossus == null ? new DamageSource(type) : new DamageSource(type, colossus);
    }

    /**
     * @param push the speed it gives them; null for none
     * @return whether it can touch them at all
     */
    private boolean hit(ServerPlayer player, RelicColossus colossus, float damage, Vec3 push) {
        // A blow from the second limb, or a second rock, counts as well as the first.
        player.invulnerableTime = Math.min(player.invulnerableTime, 10);
        player.hurt(damage(sky, colossus), damage);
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
