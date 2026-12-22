package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.DescentPayloads.Arrived;
import com.example.shatteredislands.world.depths.HuntStrike.Kind;
import com.example.shatteredislands.world.depths.HuntStrike.Piece;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The third phase of a ColossusFight. The colossus has gone far out into the city, where the fog hides all of it but its
 * lights, and flings the city at the player from there (see HuntStrike). The player, still in the second phase's arena,
 * has its manipulator (see Manipulator): with it they catch the small debris there is, off a throw or from something that
 * has burst, and send it back. Every piece that gets there is a hit, and {@link #HITS} end the phase.
 *
 * <p>While it strikes, and a moment after ({@link HuntStrike#busy}), it can be hit. In between it catches whatever comes
 * its way. Now and then, with nothing going on, it walks to another place round the arena, or puts its lights out and
 * comes out of the fog elsewhere: hidden, it neither strikes nor can be hit.
 */
final class ColossusHunt {
    /** How many pieces of debris must hit it. */
    static final int HITS = ColossusFight.HUNT_HITS;
    /** Quiet at first, and between its strikes once it is done straining: at the start, and near the end. */
    private static final int QUIET = 70, GAP_AT_FIRST = 48, GAP_AT_LAST = 22;
    /** How often it strikes again at once, still busy with the last. */
    private static final float AT_ONCE = 0.35f;
    /** How many strikes between one move and the next, at least, and how many more at most. */
    private static final int MOVES_AFTER = 3, MOVES_MORE = 2;
    /** How many places it looks at for a better one. */
    private static final int TRIES = 40;
    /** How long it stays hidden, at least, and how much longer at most. */
    private static final int HIDES = 110, HIDES_MORE = 80;
    /**
     * After how many hits which of its systems gives out, each said in the chat: it aims worse; it can no longer hide;
     * its magnetism fails it now and then, so that a strike comes to nothing, and it stands open for so many ticks.
     */
    private static final int[] BREAKS_DOWN = {8, 16, 23};
    private static final float FAILS_OFTEN = 0.3f;
    private static final int FAILS_FOR = 44;
    /** How long it takes to go down in the end. */
    static final int FALLING = 130;
    /** Between two bites of the storm past the wall. */
    private static final int BITES = 10;

    private static final class Running {
        final HuntStrike strike;
        final List<Piece> pieces;
        final boolean[] caught;
        int time, lastHit = -100;

        Running(HuntStrike strike) {
            this.strike = strike;
            this.pieces = strike.pieces();
            this.caught = new boolean[pieces.size()];
        }
    }

    /** What the player has sent, on its way: from where (in the world), which way, for how long. */
    private static final class Volley {
        final int id, count;
        final Vec3 from, look;
        int time;

        Volley(int id, int count, Vec3 from, Vec3 look) {
            this.id = id;
            this.count = count;
            this.from = from;
            this.look = look;
        }
    }

    private final ColossusFight fight;
    private final RandomSource random;
    private final List<Running> strikes = new ArrayList<>();
    private final List<Volley> volleys = new ArrayList<>();
    private final Manipulator manipulator = new Manipulator();
    private HuntPlace place = HuntPlace.FIRST;
    private int placeTime, nextId, untilNext = QUIET, untilMove = MOVES_AFTER, held, hits, falling = -1;
    /** How many of its systems have given out; ticks left of a strike that came to nothing, and whether the last did. */
    private int broken, failing;
    private boolean failed;
    /** How many strikes in a row have left nothing to catch. */
    private int barren;
    private Kind last;

    ColossusHunt(ColossusFight fight, RandomSource random) {
        this.fight = fight;
        this.random = random;
    }

    /** For the command: as if it had been hit often enough. */
    void end(ServerPlayer player) {
        hits = HITS;
        fall(player);
    }

    /** Where it stood as it went down: there the storm rises. */
    HuntPlace fell() {
        return place.there();
    }

    /** @return true once it is all over */
    boolean tick(ServerPlayer player, RelicColossus colossus, Vec3 at, Vec3 moving) {
        if (falling >= 0) {
            return ++falling >= FALLING;
        }
        placeTime++;
        failing--;
        if (place.ticks() > 0 && placeTime >= place.ticks()) {
            place = place.there();
            placeTime = 0;
        }
        if (manipulator.tick()) {
            // Run out: what it held drops.
            held = 0;
            tell(player, List.of());
        }
        if (!player.isSpectator()) {
            catching(player, at);
        }
        List<HuntStrike> next = new ArrayList<>();
        for (Iterator<Running> it = strikes.iterator(); it.hasNext(); ) {
            Running running = it.next();
            running.time++;
            blows(player, colossus, at, running);
            if (fight.stopped() || !player.isAlive()) {
                return false;
            }
            if (running.time == running.strike.next()) {
                next.add(again(running.strike, at, moving));
            }
            if (running.time >= running.strike.ends()) {
                it.remove();
            }
        }
        next.forEach(strike -> begin(player, strike));
        arriving(player);
        if (falling < 0 && --untilNext <= 0 && !player.isSpectator()) {
            decide(player, at, moving);
        }
        return false;
    }

    // ---- The player's part ----

    /** They hold the manipulator on, or let it go. */
    void grip(ServerPlayer player, boolean hold) {
        if (falling >= 0 || player.isSpectator()) {
            return;
        }
        if (hold) {
            manipulator.start();
        } else if (manipulator.on()) {
            manipulator.stop(held > 0);
            send(player);
        }
        tell(player, List.of());
    }

    private void tell(ServerPlayer player, List<Integer> caught) {
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Grip(manipulator.on(), manipulator.spent(), manipulator.charge(), manipulator.waiting(), caught));
    }

    /** Whatever small debris is in the field, as much as it holds. */
    private void catching(ServerPlayer player, Vec3 at) {
        if (!manipulator.on() || held >= Manipulator.HOLDS) {
            return;
        }
        Vec3 eyes = at.add(0, player.getEyeHeight(), 0), look = player.getLookAngle();
        List<Integer> caught = new ArrayList<>();
        for (Running running : strikes) {
            for (Piece piece : running.pieces) {
                // Where it is this tick, not yet counted; and half way there, fast as it is.
                double t = running.time + 1;
                if (held < Manipulator.HOLDS && !running.caught[piece.index()] && piece.catchable(t)
                        && (Manipulator.reaches(eyes, look, piece.at(t)) || Manipulator.reaches(eyes, look, piece.at(t - 0.5)))) {
                    running.caught[piece.index()] = true;
                    held++;
                    caught.add(running.strike.id());
                    caught.add(piece.index());
                }
            }
        }
        if (!caught.isEmpty()) {
            tell(player, caught);
        }
    }

    private void send(ServerPlayer player) {
        if (held == 0) {
            return;
        }
        Vec3 look = player.getLookAngle(), from = Manipulator.leaves(player.getEyePosition(), look);
        Volley volley = new Volley(nextId++, held, from, look);
        volleys.add(volley);
        held = 0;
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Volley(volley.id, from.subtract(fight.origin()).toVector3f(), look.toVector3f()));
    }

    /** What was sent flies on. Where it gets to the colossus: a hit for every piece, unless that has its hands free to catch them, or hides. */
    private void arriving(ServerPlayer player) {
        for (Iterator<Volley> it = volleys.iterator(); it.hasNext(); ) {
            Volley volley = it.next();
            Vec3 was = Manipulator.flown(volley.from, volley.look, volley.time++), is = Manipulator.flown(volley.from, volley.look, volley.time);
            boolean there = !place.hidden() && Manipulator.near(place.ball(placeTime).add(fight.origin()), was, is) < Manipulator.REACHES;
            if (!there && volley.time < Manipulator.FLIES && Manipulator.stopped(player, was, is) == null) {
                continue;
            }
            it.remove();
            int what = !there ? Arrived.MISSED : busy() ? Arrived.HIT : Arrived.FENDED;
            if (what == Arrived.HIT) {
                hits = Math.min(HITS, hits + volley.count);
                while (hits < HITS && broken < BREAKS_DOWN.length && hits >= BREAKS_DOWN[broken]) {
                    ColossusStorm.say(player, "hunt." + ++broken);
                }
            }
            PacketDistributor.sendToPlayer(player, new Arrived(volley.id, what, hits));
            if (hits >= HITS) {
                fall(player);
                return;
            }
        }
    }

    private void fall(ServerPlayer player) {
        if (falling < 0) {
            falling = 0;
            strikes.clear();
            volleys.clear();
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.FALLS, 0));
        }
    }

    // ---- The colossus' part ----

    /** Whether it is striking, or has only just. */
    private boolean busy() {
        return failing > 0 || strikes.stream().anyMatch(running -> running.time <= running.strike.busy());
    }

    private void decide(ServerPlayer player, Vec3 at, Vec3 moving) {
        if (untilMove <= 0) {
            // With nothing of its going on.
            if (busy()) {
                untilNext = 3;
                return;
            }
            move(player, at);
            return;
        }
        if (broken >= 3 && !failed && random.nextFloat() < FAILS_OFTEN) {
            // It strains, and nothing comes.
            failed = true;
            failing = FAILS_FOR;
            untilNext = FAILS_FOR + GAP_AT_LAST;
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Fight(DescentPayloads.Fight.FAILS, FAILS_FOR));
            return;
        }
        failed = false;
        Kind kind = pick();
        Vec3 from = place.at(placeTime);
        float x, z;
        if (kind == Kind.CUT) {
            // Off from a side of the arena; as often as not the one the player is on.
            Vec3 off = at.subtract(ColossusStrike.arenaMiddle(true));
            x = (float) (random.nextBoolean() ? Math.atan2(off.x, off.z) + (random.nextDouble() - 0.5) : random.nextDouble() * 2 * Math.PI);
            z = 4 + random.nextInt(22);
        } else {
            Vec3 aim = aim(at, moving, switch (kind) {
                case STONES -> 26;
                case CHUNKS, HAMMER -> 34;
                case DRILL -> 20;
                default -> 12;
            });
            if (broken >= 1 && random.nextFloat() < 0.4f) {
                aim = aim.add(random.nextGaussian() * 4, 0, random.nextGaussian() * 4);
            }
            x = (float) aim.x;
            z = (float) aim.z;
        }
        HuntStrike strike = new HuntStrike(nextId++, kind, 0, x, z, (float) from.x, (float) from.z, random.nextInt());
        begin(player, strike);
        last = kind;
        barren = feeds(kind) ? 0 : barren + 1;
        // Sooner, if they no longer see it from where they are.
        untilMove -= seen(player, at, place.there()) == 0 ? 2 : 1;
        float done = hits / (float) HITS;
        untilNext = strike.whole() + (random.nextFloat() < AT_ONCE ? 10 : HuntStrike.STRAINS + Mth.lerpInt(done, GAP_AT_FIRST, GAP_AT_LAST));
        if (kind == Kind.CUT) {
            untilNext = strike.whole() + 12;  // something else to go with it
        }
    }

    /** How often it does what: the limb far more rarely than the rest. */
    private static final Kind[] USUAL = {Kind.STONES, Kind.STONES, Kind.STONES, Kind.STONES, Kind.STONES, Kind.CHUNKS, Kind.CHUNKS, Kind.CHUNKS, Kind.CHUNKS,
            Kind.HAMMER, Kind.HAMMER, Kind.HAMMER, Kind.DRILL, Kind.DRILL, Kind.DRILL, Kind.CUT, Kind.CUT, Kind.LIMB};

    /** Whether it leaves small debris to catch. */
    private static boolean feeds(Kind kind) {
        return kind == Kind.STONES || kind == Kind.CHUNKS || kind == Kind.HAMMER;
    }

    private Kind pick() {
        List<Kind> kinds = new ArrayList<>(List.of(USUAL));
        // Never long without anything to send back; and one wall at a time, and one limb, until all of it is gone.
        kinds.removeIf(kind -> kind == last || barren >= 2 && !feeds(kind)
                || (kind == Kind.CUT || kind == Kind.LIMB) && strikes.stream().anyMatch(running -> running.strike.kind() == kind));
        return kinds.get(random.nextInt(kinds.size()));
    }

    /** A little ahead of who runs, within the arena. */
    private Vec3 aim(Vec3 at, Vec3 moving, double ticks) {
        double ahead = ticks * (0.4 + random.nextDouble() * 0.6);
        Vec3 middle = ColossusStrike.arenaMiddle(true), off = at.add(moving.scale(ahead)).subtract(middle).multiply(1, 0, 1);
        double out = off.length(), most = ColossusStrike.OUT_BOUND - 2;
        return middle.add(out > most ? off.scale(most / out) : off);
    }

    /** The next blow of the hammer, from where it lies; or of the limb, as far as it reaches. */
    private HuntStrike again(HuntStrike before, Vec3 at, Vec3 moving) {
        Vec3 aim = aim(at, moving, 16);
        float fromX = before.x(), fromZ = before.z();
        if (before.kind() == Kind.LIMB) {
            Vec3 hole = before.hole(), off = aim.subtract(hole);
            double out = off.length();
            Vec3 way = out < 0.5 ? new Vec3(0, 0, 1) : off.scale(1 / out);
            aim = hole.add(way.scale(Mth.clamp(out, HuntStrike.LIMB_LEAST, HuntStrike.LIMB_MOST)));
            fromX = (float) hole.x;
            fromZ = (float) hole.z;
        }
        return new HuntStrike(nextId++, before.kind(), before.part() + 1, (float) aim.x, (float) aim.z, fromX, fromZ, before.seed());
    }

    private void begin(ServerPlayer player, HuntStrike strike) {
        strikes.add(new Running(strike));
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Hunt(strike));
    }

    /** How well the player, there, would see it at that place: from where they are, and from a few steps to all sides; 0 not at all, to 6. */
    private int seen(ServerPlayer player, Vec3 at, HuntPlace where) {
        Vec3 eyes = at.add(fight.origin()).add(0, player.getEyeHeight(), 0), ball = where.ball(0).add(fight.origin());
        int seen = 0;
        for (int i = 0; i < 5; i++) {
            Vec3 from = i == 0 ? eyes : eyes.add(i == 1 ? 9 : i == 2 ? -9 : 0, 0, i == 3 ? 9 : i == 4 ? -9 : 0);
            if (Manipulator.stopped(player, from, ball) == null) {
                seen += i == 0 ? 2 : 1;
            }
        }
        return seen;
    }

    /** To another place round the arena, on its feet or unseen: one where its lights show between the ruins, if it can. */
    private void move(ServerPlayer player, Vec3 at) {
        // Not while its wall stands: that is still its doing.
        boolean hides = broken < 2 && random.nextFloat() < 0.45f && strikes.stream().noneMatch(running -> running.strike.kind() == Kind.CUT);
        HuntPlace best = null;
        for (int i = 0, most = -1; i < TRIES && most < 6; i++) {
            float by = (float) Math.toRadians(hides ? 30 + random.nextInt(70) : 14 + random.nextInt(46)) * (random.nextBoolean() ? 1 : -1);
            // One of a few places, as the sky over it must be free for the storm (ColossusFight.Ground#open).
            float step = (float) Math.toRadians(8), angle = Math.round((place.toAngle() + by) / step) * step;
            if (Math.abs(angle) > HuntPlace.ROUND) {
                angle = Math.round((place.toAngle() - by) / step) * step;  // the other way, then
            }
            HuntPlace there = HuntPlace.stand(Mth.clamp(angle, -HuntPlace.ROUND, HuntPlace.ROUND), Mth.lerp(random.nextInt(3) / 2f, HuntPlace.LEAST, HuntPlace.MOST));
            int seen = seen(player, at, there);
            if (seen > most && fight.open(there)) {
                most = seen;
                best = there;
            }
        }
        if (best == null) {
            untilMove = MOVES_AFTER;
            return;
        }
        place = hides ? place.hide(best.angle(), best.out(), HIDES + random.nextInt(HIDES_MORE + 1)) : place.walk(best.angle(), best.out());
        placeTime = 0;
        untilMove = MOVES_AFTER + random.nextInt(MOVES_MORE + 1);
        untilNext = place.ticks() + 12;
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Moves(place));
    }

    // ---- Blows ----

    private void blows(ServerPlayer player, RelicColossus colossus, Vec3 at, Running running) {
        HuntStrike strike = running.strike;
        int t = running.time;
        for (Piece piece : running.pieces) {
            if (running.caught[piece.index()] || t < piece.leaves() || t > piece.lands()) {
                continue;
            }
            double off = Math.hypot(at.x - piece.end().x, at.z - piece.end().z);
            if (piece.shard()) {
                // Off to all sides: whoever is in its way.
                if (t > piece.leaves() && t - running.lastHit >= 5 && Manipulator.near(at.add(0, 0.9, 0), piece.at(t - 1), piece.at(t)) < 1.2) {
                    running.lastHit = t;
                    fight.hit(player, colossus, 0.07f, ColossusFight.away(at, piece.start().x, piece.start().z, 0.3, 0.25));
                }
            } else if (t == piece.lands() && at.y < 4 && off < (piece.small() ? HuntStrike.STONE_RADIUS : HuntStrike.CHUNK_RADIUS)) {
                fight.hit(player, colossus, piece.small() ? 0.1f : 0.25f, ColossusFight.away(at, piece.end().x, piece.end().z, piece.small() ? 0.3 : 0.9, 0.3));
            }
            if (fight.stopped()) {
                return;
            }
        }
        switch (strike.kind()) {
            case HAMMER -> {
                if (t == strike.lands() && at.y < 6 && strike.zone().has(at.x, at.z)) {
                    fight.hit(player, colossus, 0.35f, ColossusFight.away(at, strike.x(), strike.z(), 1.1, 0.5));
                }
            }
            case LIMB -> {
                if (t == strike.lands() && at.y < 6 && strike.zone().has(at.x, at.z)) {
                    // Breaking out, it throws them up; stomping, aside.
                    fight.hit(player, colossus, 0.3f, strike.part() == 0 ? ColossusFight.away(at, strike.x(), strike.z(), 0.5, 0.95)
                            : ColossusFight.away(at, strike.x(), strike.z(), 0.9, 0.5));
                }
            }
            case DRILL -> {
                if (t > strike.lands() && t <= strike.struck() + 2 && running.lastHit < 0 && at.y < 5.5) {
                    ColossusStrike.Row line = strike.line();
                    double along = line.along(at.x, at.z), tip = strike.drilled(t), aside = line.aside(at.x, at.z);
                    if (Math.abs(aside) < HuntStrike.DRILL_HALF && along <= tip + 1 && along > tip - 7) {
                        running.lastHit = t;
                        // Out of its way, to the side they are on.
                        double side = aside >= 0 ? 1 : -1;
                        fight.hit(player, colossus, 0.35f, new Vec3((line.dz() * side + line.dx() * 0.6) * 1.1, 0.5, (-line.dx() * side + line.dz() * 0.6) * 1.1));
                    }
                }
            }
            case CUT -> {
                if (strike.standing(t) && t - running.lastHit >= BITES && strike.past(at.x, at.z) > 1) {
                    running.lastHit = t;
                    fight.hit(player, colossus, 0.05f, null);
                }
            }
            default -> { }
        }
    }
}
