package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.boss.RelicColossusModel;
import com.example.shatteredislands.client.boss.RelicColossusRenderer;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.ColossusGrab;
import com.example.shatteredislands.world.depths.ColossusStrike;
import com.example.shatteredislands.world.depths.ColossusStrike.Stance;
import com.example.shatteredislands.world.depths.DescentPayloads;
import com.example.shatteredislands.world.depths.DescentPayloads.Tell;
import com.example.shatteredislands.world.depths.HuntPlace;
import com.example.shatteredislands.world.depths.HuntStrike;
import com.example.shatteredislands.world.depths.HuntStrike.Kind;
import com.example.shatteredislands.world.depths.HuntStrike.Piece;
import com.example.shatteredislands.world.depths.Manipulator;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The third phase of the fight as the player sees it (the server runs it: world/depths/ColossusHunt). Of the colossus,
 * far out in the fog, there is only its eye, the lights in its plates, and the violet of its magnetism as it strikes;
 * what it flings comes out of the fog. The manipulator is in the player's hand: what it has caught hangs before them.
 * What is held shows the way it would fly if it were let go now.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class HuntView {
    /** A strike on its way; for the limb, where its foot was when this part of it began. */
    private static final class Running {
        final HuntStrike strike;
        final List<Piece> pieces;
        final boolean[] caught;
        final Vec3 from;
        int time;

        Running(HuntStrike strike, Vec3 from) {
            this.strike = strike;
            this.pieces = strike.pieces();
            this.caught = new boolean[pieces.size()];
            this.from = from;
        }

        double time(float partial) {
            return Math.max(0, time - 1 + partial);
        }
    }

    /** A piece the manipulator holds, now and a tick ago, in the arena. */
    private static final class Held {
        final int look;
        Vec3 at, before;

        Held(int look, Vec3 at) {
            this.look = look;
            this.at = this.before = at;
        }
    }

    /** A piece sent off, from there that way (Manipulator#flown), at first as far beside that as it was held. */
    private record Sent(int volley, int look, Vec3 beside, Vec3 from, Vec3 way, int began) {}

    private enum Drawing { NOTHING, LIGHTS, LIMB }

    /** How far one sees in this phase, at most; and of the way to the colossus, so that it stays in the fog. */
    private static final float SIGHT = 112, SIGHT_TO_IT = 0.95f;
    private static final float R = 0.6f, G = 0.32f, B = 1;
    private static final BlockState[] STONES = {Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.TUFF.defaultBlockState(),
            Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.RAW_IRON_BLOCK.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState()};
    private static final BlockState[] WALLS = {Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(),
            Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), Blocks.DEEPSLATE_TILES.defaultBlockState()};
    private static final BlockState IRON = Blocks.IRON_BLOCK.defaultBlockState(), DARK = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    /** Where its hip is, out from its middle and up, of the limb it sends under the ground (blocks; RelicColossusModel). */
    private static final double HIP_OUT = 92 / 16.0, HIP_UP = 260 / 16.0, HIP_DEEP = 5;

    /** Whether the colossus is out there; whether the player has the manipulator and is fighting. */
    private static boolean on, hunting;
    private static int ticks;
    private static HuntPlace place = HuntPlace.FIRST;
    private static int placeTime;
    private static final List<Running> strikes = new ArrayList<>();
    private static final List<Held> held = new ArrayList<>();
    private static final List<Sent> sent = new ArrayList<>();
    private static final Manipulator manipulator = new Manipulator();
    private static int hits, falling = -1;
    /** Ticks left of a strike of its that has come to nothing. */
    private static int failing;
    /** When it was last hit, and last fended something off (in {@link #ticks}). */
    private static int hitAt = -1000, fendedAt = -1000;
    /** Whether the server last said it was on: here it may run out a moment sooner. */
    private static boolean gripped;
    /** Whether the key must be let go before it counts again; when the server was last asked to hold. */
    private static boolean letGo;
    private static int askedAt = -1000;
    /** How far the fog has closed in, how bright the colossus' lights are, how strong the field is; now and a tick ago. */
    private static float fog, fogBefore, flare, flareBefore, field, fieldBefore;
    private static Drawing drawing = Drawing.NOTHING;
    private static float drawnPartial;
    private static Running drawnLimb;

    private HuntView() {}

    // ---- From the server ----

    /** The player reaches for the manipulator. */
    static void begin() {
        clear();
        on = true;
    }

    static void hunt() {
        on = hunting = true;
        letGo = true;
        ticks = 0;
    }

    static void clear() {
        on = hunting = false;
        ticks = 0;
        place = HuntPlace.FIRST;
        placeTime = 0;
        strikes.clear();
        held.clear();
        sent.clear();
        manipulator.set(false, false, Manipulator.CHARGE, 0);
        gripped = false;
        hits = failing = 0;
        falling = -1;
        hitAt = fendedAt = askedAt = -1000;
        fog = fogBefore = flare = flareBefore = field = fieldBefore = 0;
    }

    /** It is over: only the fog has yet to thin again. */
    static void done() {
        float was = fog;
        clear();
        fog = fogBefore = was;
    }

    /** The player is down: it only watches. */
    static void lost() {
        hunting = false;
        strikes.clear();
        held.clear();
        sent.clear();
        manipulator.set(false, false, Manipulator.CHARGE, 0);
    }

    /** It has been hit often enough. */
    static void falls() {
        falling = 0;
        strikes.clear();
        held.clear();
        sent.clear();
        manipulator.set(false, false, Manipulator.CHARGE, 0);
        ColossusFightView.sound(ball(1), ModSounds.COLOSSUS_ROAR.get(), 16, 0.6f);
    }

    /** It strains, and its magnetism fails it: sparks, a groan, and nothing comes. */
    static void fails(int left) {
        failing = left;
        Vec3 ball = ball(1);
        ColossusFightView.sound(ball, SoundEvents.BEACON_POWER_SELECT, 16, 0.5f);
        ColossusFightView.sound(ball, SoundEvents.BEACON_DEACTIVATE, 16, 1.3f);
        ColossusFightView.sound(ball, SoundEvents.IRON_GOLEM_DAMAGE, 14, 0.4f);
    }

    public static void strike(HuntStrike strike) {
        if (!hunting) {
            return;
        }
        Vec3 from = strike.hole().add(0, 13, 0);
        if (strike.part() > 0) {
            // It goes on from where the last blow has left it.
            for (Iterator<Running> it = strikes.iterator(); it.hasNext(); ) {
                Running before = it.next();
                if (before.strike.kind() == strike.kind()) {
                    if (strike.kind() == Kind.LIMB) {
                        Vec3 foot = before.strike.limb(before.time, before.from);
                        from = foot == null ? from : foot;
                    }
                    it.remove();
                }
            }
        }
        strikes.add(new Running(strike, from));
        Vec3 ball = ball(1);
        if (strike.part() == 0) {
            ColossusFightView.sound(ball, SoundEvents.BEACON_POWER_SELECT, 16, 0.5f);
            ColossusFightView.sound(ball, strike.kind() == Kind.LIMB ? SoundEvents.WARDEN_DIG : SoundEvents.IRON_GOLEM_REPAIR, 14, 0.45f);
        } else {
            ColossusFightView.sound(from, strike.kind() == Kind.LIMB ? SoundEvents.PISTON_EXTEND : SoundEvents.CHAIN_PLACE, 4, 0.5f);
        }
    }

    public static void moves(HuntPlace to) {
        place = to;
        placeTime = 0;
        if (to.hidden()) {
            ColossusFightView.sound(ball(1), SoundEvents.BEACON_DEACTIVATE, 16, 0.5f);
        }
    }

    public static void grip(DescentPayloads.Grip payload) {
        boolean was = gripped;
        gripped = payload.on();
        manipulator.set(payload.on(), payload.spent(), payload.charge(), payload.waiting());
        askedAt = -1000;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !hunting) {
            return;
        }
        for (int i = 0; i + 1 < payload.caught().size(); i += 2) {
            int id = payload.caught().get(i), index = payload.caught().get(i + 1);
            for (Running running : strikes) {
                if (running.strike.id() == id && index >= 0 && index < running.caught.length && !running.caught[index]) {
                    running.caught[index] = true;
                    held.add(new Held(id * 7 + index, running.pieces.get(index).at(running.time)));
                    player.level().playLocalSound(player, SoundEvents.CHAIN_PLACE, player.getSoundSource(), 0.8f, 1.2f + 0.08f * held.size());
                }
            }
        }
        if (payload.on() && !was) {
            player.level().playLocalSound(player, SoundEvents.BEACON_POWER_SELECT, player.getSoundSource(), 0.5f, 1.8f);
        } else if (!payload.on() && was) {
            player.level().playLocalSound(player, SoundEvents.BEACON_DEACTIVATE, player.getSoundSource(), 0.5f, payload.spent() ? 0.9f : 1.7f);
            if (!held.isEmpty()) {
                // Not sent (that is told first): it has run out, and they drop.
                held.forEach(piece -> crumbs(piece.at, 8));
                held.clear();
                player.level().playLocalSound(player, SoundEvents.DEEPSLATE_BREAK, player.getSoundSource(), 1, 0.7f);
            }
        }
    }

    public static void volley(DescentPayloads.Volley payload) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || DepthsView.middle() == null) {
            return;
        }
        Vec3 from = new Vec3(payload.from()), way = new Vec3(payload.look());
        for (Held piece : held) {
            sent.add(new Sent(payload.id(), piece.look, piece.at.subtract(from), from, way, ticks));
        }
        held.clear();
        // All the power there is left in it, at once.
        for (int i = 0; i < 26; i++) {
            double wild = 0.35;
            player.level().addParticle(i % 3 == 0 ? ParticleTypes.WITCH : ParticleTypes.ELECTRIC_SPARK, true, from.x + DepthsView.middle().getX() + 0.5 + way.x, from.y + DepthsView.middle().getY() + way.y,
                    from.z + DepthsView.middle().getZ() + 0.5 + way.z, way.x * 0.9 + player.getRandom().nextGaussian() * wild, way.y * 0.9 + player.getRandom().nextGaussian() * wild,
                    way.z * 0.9 + player.getRandom().nextGaussian() * wild);
        }
        ColossusFightView.rumble(0.45f);
        player.level().playLocalSound(player, SoundEvents.TRIDENT_THUNDER.value(), player.getSoundSource(), 0.5f, 1.7f);
        player.level().playLocalSound(player, SoundEvents.WITHER_SHOOT, player.getSoundSource(), 0.5f, 1.3f);
        player.level().playLocalSound(player, SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 1, 0.6f);
    }

    public static void arrived(DescentPayloads.Arrived payload) {
        hits = payload.hits();
        if (payload.what() == DescentPayloads.Arrived.MISSED) {
            // Down somewhere in the city.
            Vec3 down = null;
            for (Sent piece : sent) {
                if (piece.volley == payload.id()) {
                    down = sentAt(piece, 1);
                }
            }
            if (down != null) {
                ColossusFightView.sound(down, SoundEvents.DEEPSLATE_BREAK, 5, 0.6f);
                ColossusFightView.burst(Minecraft.getInstance().level, down, 30, 0.3);
            }
            sent.removeIf(piece -> piece.volley == payload.id());
            return;
        }
        sent.removeIf(piece -> piece.volley == payload.id());
        Vec3 ball = ball(1);
        if (payload.what() == DescentPayloads.Arrived.HIT) {
            hitAt = ticks;
            ColossusFightView.sound(ball, SoundEvents.GENERIC_EXPLODE.value(), 14, 0.7f);
            ColossusFightView.sound(ball, SoundEvents.ANVIL_LAND, 14, 0.5f);
        } else {
            fendedAt = ticks;
            ColossusFightView.sound(ball, SoundEvents.BEACON_POWER_SELECT, 16, 0.8f);
            ColossusFightView.sound(ball, SoundEvents.CHAIN_PLACE, 14, 0.5f);
        }
    }

    // ---- What others ask ----

    /** Whether the colossus is out in the fog, drawn here and not as in the other phases. */
    static boolean on() {
        return on;
    }

    /** Whether the player has their hands full with the manipulator. */
    static boolean carrying() {
        LocalPlayer player = Minecraft.getInstance().player;
        return (hunting || StormView.carrying()) && player != null && !player.isSpectator();
    }

    static boolean hunting() {
        return hunting;
    }

    static boolean falling() {
        return falling >= 0;
    }

    static int hits() {
        return hits;
    }

    static int holding() {
        return held.size();
    }

    static Manipulator manipulator() {
        return manipulator;
    }

    /** Whether it is striking, so that it can be hit: as the server has it. */
    static boolean busy() {
        return failing > 0 || strikes.stream().anyMatch(running -> running.time <= running.strike.busy());
    }

    static boolean hidden() {
        return place.hidden();
    }

    static float sight(float partial, float far, Vec3 camera) {
        float strong = (float) smooth(Mth.lerp(partial, fogBefore, fog));
        if (strong <= 0 || DepthsView.middle() == null) {
            return far;
        }
        double off = ball(partial).add(Vec3.atBottomCenterOf(DepthsView.middle())).distanceTo(camera);
        return Mth.lerp(strong, far, Math.min(far, Math.min(SIGHT, (float) off * SIGHT_TO_IT)));
    }

    /** Pushes the player back from behind the wall that has cut a part of the arena off. */
    static Vec3 push(double x, double z) {
        for (Running running : strikes) {
            double past = running.strike.standing(running.time) ? running.strike.past(x, z) : 0;
            if (past > 0) {
                return new Vec3(-Math.sin(running.strike.x()), 0, -Math.cos(running.strike.x())).scale(Math.min(0.42, 0.1 + past * 0.05));
            }
        }
        return Vec3.ZERO;
    }

    private static Vec3 ball(float partial) {
        return place.ball(Math.max(0, placeTime - 1 + partial));
    }

    // ---- Going on ----

    static void tick(ClientLevel level, LocalPlayer player, int since) {
        ticks++;
        fogBefore = fog;
        flareBefore = flare;
        fieldBefore = field;
        fog = Mth.clamp(fog + (on ? 0.025f : -0.01f), 0, 1);
        // Nothing of it shows till the player has the manipulator, and the hunt is on.
        float bright = !on || falling > 86 || ColossusFightView.grabbing() ? 0 : busy() ? 1 : 0.55f;
        if (falling > 0 && falling <= 86) {
            // Guttering out.
            bright = level.random.nextInt(3) == 0 ? 0.1f : 0.9f - falling * 0.007f;
        }
        if (hits >= 16 && bright > 0 && falling < 0 && level.random.nextInt(hits >= 23 ? 7 : 12) == 0) {
            bright = 0.05f;  // its power fails it
        }
        flare += (bright - flare) * (falling >= 0 ? 0.6f : 0.16f);
        field += ((manipulator.on() ? 1 : 0) - field) * 0.4f;
        if (falling >= 0) {
            fall(level, player, ++falling);
        }
        if (!hunting) {
            return;
        }
        placeTime++;
        failing--;
        for (int leg = 0; leg < 4; leg++) {
            if (place.treads(leg, placeTime)) {
                ColossusFightView.sound(place.foot(leg, placeTime), SoundEvents.MACE_SMASH_GROUND_HEAVY, 13, 0.4f);
            }
        }
        if (place.hidden() && placeTime == place.ticks() - HuntPlace.DIMS) {
            ColossusFightView.sound(ball(1), SoundEvents.BEACON_ACTIVATE, 16, 0.5f);
        }
        if (place.ticks() > 0 && placeTime >= place.ticks()) {
            place = place.there();
            placeTime = 0;
        }
        for (Iterator<Running> it = strikes.iterator(); it.hasNext(); ) {
            Running running = it.next();
            running.time++;
            happen(level, player, running);
            if (running.time >= running.strike.ends()) {
                it.remove();
            }
        }
        sent.removeIf(piece -> ticks - piece.began > Manipulator.FLIES + 20);
        manipulator.tick();
        hold(level, player);
        use(player);
    }

    /** The pieces hang before the player, turning round each other. */
    private static void hold(ClientLevel level, LocalPlayer player) {
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle()), look = player.getLookAngle();
        Vec3 before = player.getEyePosition().add(look.scale(3.4)).subtract(middle);
        Vec3 side = look.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = side.cross(look);
        for (int i = 0; i < held.size(); i++) {
            Held piece = held.get(i);
            double angle = ticks * 0.13 + i * 2 * Math.PI / held.size(), out = held.size() == 1 ? 0.4 : 1.55;
            piece.before = piece.at;
            piece.at = piece.at.lerp(before.add(side.scale(Math.cos(angle) * out)).add(up.scale(Math.sin(angle) * out * 0.8)), 0.45);
        }
        if (manipulator.on()) {
            Vec3 at = middle.add(before);
            for (int i = 0; i < 2; i++) {
                double x = level.random.nextGaussian() * 1.6, y = level.random.nextGaussian() * 1.3, z = level.random.nextGaussian() * 1.6;
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, at.x + x, at.y + y, at.z + z, -x * 0.3, -y * 0.3, -z * 0.3);
            }
            if (ticks % 12 == 0) {
                level.playLocalSound(player, SoundEvents.BEACON_AMBIENT, player.getSoundSource(), 0.6f, 1.6f + 0.05f * held.size());
            }
        }
    }

    /** The use key held on, or let go; the server decides. After the player's own tick, so that it knows where they look. */
    private static void use(LocalPlayer player) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean down = minecraft.options.keyUse.isDown() && minecraft.screen == null && carrying() && falling < 0 && player.isAlive();
        boolean asked = ticks - askedAt < 10;
        if (!down) {
            letGo = false;
            if (manipulator.on() || asked) {
                askedAt = -1000;
                PacketDistributor.sendToServer(new Tell(Tell.RELEASE));
            }
        } else if (!letGo && !asked && manipulator.ready()) {
            letGo = true;
            askedAt = ticks;
            PacketDistributor.sendToServer(new Tell(Tell.HOLD));
        } else if (!letGo && ticks % 8 == 0 && !manipulator.on()) {
            player.level().playLocalSound(player, SoundEvents.DISPENSER_FAIL, player.getSoundSource(), 0.4f, 1.5f);  // not charged yet
        }
    }

    /** What is seen and heard of a strike at this tick. */
    private static void happen(ClientLevel level, LocalPlayer player, Running running) {
        HuntStrike strike = running.strike;
        int t = running.time;
        for (Piece piece : running.pieces) {
            if (running.caught[piece.index()]) {
                continue;
            }
            if (!piece.shard() && t == piece.leaves()) {
                ColossusFightView.sound(piece.start(), SoundEvents.WITHER_SHOOT, 12, piece.small() ? 0.7f : 0.45f);
            }
            if (t == piece.lands()) {
                if (piece.small()) {
                    ColossusFightView.sound(piece.end(), SoundEvents.DEEPSLATE_BREAK, 1.6f, 0.8f);
                    ColossusFightView.burst(level, piece.end(), 7, 0.16);
                } else {
                    ColossusFightView.sound(piece.end(), SoundEvents.GENERIC_EXPLODE.value(), 4, 0.7f);
                    ColossusFightView.burst(level, piece.end(), 60, 0.45);
                    ColossusFightView.shake(player, piece.end(), 1);
                }
            }
            if (piece.small() && t > piece.lands() && t < piece.gone() && level.random.nextInt(14) == 0) {
                Vec3 at = Vec3.atBottomCenterOf(DepthsView.middle()).add(piece.end());
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, at.x, at.y + 0.6, at.z, level.random.nextGaussian() * 0.1, 0.15, level.random.nextGaussian() * 0.1);
            }
            if (piece.small() && t == piece.gone()) {
                crumbs(piece.end(), 5);
            }
        }
        switch (strike.kind()) {
            case HAMMER -> {
                Vec3 at = new Vec3(strike.x(), 0, strike.z());
                if (t == strike.lands() - 6) {
                    ColossusFightView.sound(at.add(0, 14, 0), SoundEvents.PLAYER_ATTACK_SWEEP, 5, 0.4f);
                }
                if (t == strike.lands()) {
                    boolean last = strike.part() == HuntStrike.PARTS - 1;
                    ColossusFightView.sound(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 7, 0.5f);
                    ColossusFightView.sound(at, last ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.ANVIL_LAND, last ? 6 : 3, 0.5f);
                    ColossusFightView.burst(level, at, last ? 150 : 90, last ? 0.8 : 0.5);
                    ColossusFightView.shake(player, at, last ? 2 : 1.5f);
                }
            }
            case DRILL -> {
                if (t > 4 && t < HuntStrike.DRILL_FORMED && t % 3 == 0) {
                    // Torn out of the ground, piece by piece.
                    Vec3 under = strike.drill(t).add(level.random.nextGaussian() * 5, 0, level.random.nextGaussian() * 5).multiply(1, 0, 1);
                    ColossusFightView.sound(under, SoundEvents.DEEPSLATE_BREAK, 4, 0.5f + 0.01f * t);
                    ColossusFightView.burst(level, under, 9, 0.25);
                }
                if (t > HuntStrike.DRILL_FORMED && t < strike.struck()) {
                    if (t % 4 == 0) {
                        ColossusFightView.sound(strike.drill(t), SoundEvents.GRINDSTONE_USE, 6, 0.5f);
                    }
                    if (t > strike.lands()) {
                        Vec3 at = strike.drill(t).multiply(1, 0, 1);
                        ColossusFightView.burst(level, at, 22, 0.4);
                        ColossusFightView.shake(player, at, 0.7f);
                    }
                } else if (t == strike.struck()) {
                    Vec3 at = strike.drill(t).multiply(1, 0, 1);
                    ColossusFightView.sound(at, SoundEvents.GENERIC_EXPLODE.value(), 6, 0.6f);
                    ColossusFightView.burst(level, at, 120, 0.6);
                }
            }
            case LIMB -> {
                Vec3 hole = strike.hole(), at = new Vec3(strike.x(), 0, strike.z());
                if (strike.part() == 0 && t < HuntStrike.BREAKS) {
                    // The ground heaves along the way it comes.
                    Vec3 under = strike.burrowed(t / (double) HuntStrike.BREAKS);
                    ColossusFightView.burst(level, under, 10, 0.2);
                    if (t % 5 == 0) {
                        ColossusFightView.sound(under, SoundEvents.WARDEN_DIG, 3, 0.5f);
                    }
                    ColossusFightView.shake(player, under, 0.25f);
                }
                if (t == strike.lands()) {
                    ColossusFightView.sound(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 7, 0.5f);
                    ColossusFightView.sound(at, SoundEvents.GENERIC_EXPLODE.value(), 4, 0.5f);
                    ColossusFightView.burst(level, at, 100, 0.55);
                    ColossusFightView.shake(player, at, 1.5f);
                }
                if (strike.dives(t) > 3) {
                    ColossusFightView.burst(level, hole, 8, 0.2);
                }
            }
            case CUT -> {
                if (t == strike.lands()) {
                    ColossusFightView.sound(wall(strike, 0, 0), SoundEvents.TRIDENT_THUNDER.value(), 6, 0.6f);
                    ColossusFightView.sound(wall(strike, 0, 0), SoundEvents.CHAIN_PLACE, 6, 0.4f);
                    ColossusFightView.shake(player, wall(strike, 0, 0), 0.6f);
                } else if (strike.standing(t) && t % 16 == 0) {
                    ColossusFightView.sound(wall(strike, 0, 0), SoundEvents.BEACON_AMBIENT, 5, 0.6f);
                } else if (t == strike.ends() - 1) {
                    ColossusFightView.sound(wall(strike, 0, 0), SoundEvents.BEACON_DEACTIVATE, 5, 0.7f);
                }
            }
            default -> { }
        }
    }

    /** Going down, out there: burst upon burst, its lights guttering, and out. */
    private static void fall(ClientLevel level, LocalPlayer player, int t) {
        if (t == 14 || t == 34 || t == 50 || t == 62 || t == 86) {
            boolean last = t == 86;
            hitAt = ticks;
            Vec3 ball = ball(1);
            ColossusFightView.sound(ball, SoundEvents.GENERIC_EXPLODE.value(), 16, last ? 0.35f : 0.6f);
            ColossusFightView.sound(ball, last ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.ANVIL_DESTROY, 16, last ? 0.3f : 0.5f);
            ColossusFightView.shake(player, player.position().subtract(Vec3.atBottomCenterOf(DepthsView.middle())), last ? 2.2f : 0.9f);
        }
        if (t == 90) {
            ColossusFightView.sound(ball(1), SoundEvents.BEACON_DEACTIVATE, 16, 0.4f);
        }
    }

    private static void crumbs(Vec3 at, int count) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && DepthsView.middle() != null) {
            Vec3 from = Vec3.atBottomCenterOf(DepthsView.middle()).add(at);
            for (int i = 0; i < count; i++) {
                level.addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, STONES[0]), from.x, from.y + 0.3, from.z,
                        level.random.nextGaussian() * 0.1, 0.05, level.random.nextGaussian() * 0.1);
            }
        }
    }

    // ---- The colossus' lights ----

    /** Its eye and the lights in its plates, through the fog. Called by DepthsView, after everything else down there. */
    static void renderLights(Vec3 camera, float partial) {
        BlockPos middle = DepthsView.middle();
        Minecraft minecraft = Minecraft.getInstance();
        RelicColossus colossus = ColossusFightView.shown();
        float bright = bright(partial);
        if (!on || middle == null || colossus == null || bright <= 0.02f
                || !(minecraft.getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer)) {
            return;
        }
        double t = Math.max(0, placeTime - 1 + partial);
        Stance stance = place.stance(t);
        Vec3 at = Vec3.atBottomCenterOf(middle).add(place.at(t)).subtract(camera);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        pose.translate(at.x, at.y, at.z);
        ColossusFightView.turn(colossus, stance.yaw() * Mth.RAD_TO_DEG);
        // White-hot for a moment, struck.
        float struck = (float) Mth.clamp(1 - (ticks + partial - hitAt) / 10, 0, 1);
        int full = (int) (255 * bright), other = (int) (255 * Math.min(1, bright * (1 - 0.35f * struck)));
        drawing = Drawing.LIGHTS;
        drawnPartial = partial;
        try {
            renderer.renderLights(colossus, partial, pose, buffers, 0xFF000000 | full << 16 | other << 8 | other);
        } finally {
            drawing = Drawing.NOTHING;
        }
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(1000);
        RenderSystem.setShaderFogEnd(2000);
        buffers.endBatch(RelicColossusRenderer.GLOW);
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
    }

    private static float bright(float partial) {
        return Mth.lerp(partial, flareBefore, flare) * (float) place.lit(Math.max(0, placeTime - 1 + partial));
    }

    /** Poses the model, when it is drawn from here. @return whether it is */
    static boolean poses(RelicColossusModel model) {
        if (drawing == Drawing.NOTHING) {
            return false;
        }
        model.openVent(0);
        model.setModule(0, 0, 0, false);
        model.setLost(false);
        model.setGround(0);
        model.setLean(0);
        model.hideLegs(false);
        if (drawing == Drawing.LIMB) {
            poseLimb(model);
            return true;
        }
        model.hideBody(false);
        double t = Math.max(0, placeTime - 1 + drawnPartial);
        Stance now = place.stance(t);
        Vec3 lift = place.at(t).subtract(now.at());
        LocalPlayer player = Minecraft.getInstance().player;
        model.setLids(falling >= 0 ? 0.4f : place.hidden() ? (float) place.lit(t) : busy() || ColossusFightView.grabbing() ? 1 : 0.62f);
        model.lookAt(player == null ? null
                : ColossusFightView.inModel(now.local(player.getEyePosition(drawnPartial).subtract(Vec3.atBottomCenterOf(DepthsView.middle())).subtract(lift))));
        // Its front feet go up as it tears the city out of the ground; one is under the ground while it reaches through it.
        double raised = 0, sunk = 0;
        for (Running running : strikes) {
            double s = running.time(drawnPartial);
            if (running.strike.kind() == Kind.LIMB) {
                sunk = 14;
            } else if (running.strike.part() == 0) {
                raised = Math.max(raised, 8 * smooth(s / 16) * (1 - smooth((s - 28) / 9)));
            }
        }
        for (int limb = 0; limb < 4; limb++) {
            Vec3 foot = place.foot(limb, t).subtract(lift).add(0, limb == 0 && sunk > 0 ? -sunk : limb < 2 ? raised : 0, 0);
            model.setFoot(limb, ColossusFightView.inModel(now.local(foot)), new Vector3f(0, 1, 0), 0, 0);
        }
        model.setLighting(null);
        return true;
    }

    /** Where the model stands for the limb to come out of the ground there: its hip deep under the hole. */
    private static Vec3 limbStands(HuntStrike strike) {
        Vec3 out = ColossusStrike.built(0).normalize().scale(HIP_OUT);
        return strike.hole().subtract(out).add(0, -HIP_DEEP - HIP_UP, 0);
    }

    private static void poseLimb(RelicColossusModel model) {
        model.hideBody(true);
        model.setLids(1);
        model.lookAt(null);
        model.resetFeet();
        HuntStrike strike = drawnLimb.strike;
        double t = drawnLimb.time(drawnPartial), unfolds = strike.unfolds(t);
        Vec3 stands = limbStands(strike).add(0, -strike.dives(t), 0), foot = strike.limb(t, drawnLimb.from);
        if (foot != null) {
            // Going back it straightens up out of its stomp, and closes its claw, that going in last.
            model.setFoot(0, ColossusFightView.inModel(foot.subtract(stands)), new Vector3f(0, 1, 0), (float) (1.3 * smooth((unfolds - 0.5) / 0.5)), 0);
            model.setUnfolded(0, (float) smooth(unfolds));
        }
        ClientLevel level = Minecraft.getInstance().level;
        Vec3 from = Vec3.atBottomCenterOf(DepthsView.middle()).add(stands);
        double ground = DepthsView.middle().getY() + 0.5;
        model.setLighting(point -> LevelRenderer.getLightColor(level, BlockPos.containing(from.x + point.x / 16, Math.max(ground, from.y - point.y / 16), from.z - point.z / 16)));
    }

    // ---- What flies ----

    /** The debris in all its shapes, and the limb. Called by ColossusFightView, with the entities. */
    static void renderSolid(Minecraft minecraft, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, float partial) {
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle());
        int number = 0;
        double scene = ColossusFightView.since(partial);
        for (ColossusGrab.Rock rock : GrabScene.rocks()) {
            if (scene > rock.leaves() && scene < rock.down()) {
                double turned = scene < ColossusGrab.WAKES ? scene * 14 : ColossusGrab.WAKES * 14 + (scene - ColossusGrab.WAKES) * (scene < ColossusGrab.TOSSED ? 1 : 9);
                stone(minecraft, pose, buffers, middle.add(rock.at(scene)), camera, number, turned, 1.25f);
            }
            number++;
        }
        for (Running running : strikes) {
            HuntStrike strike = running.strike;
            double t = running.time(partial);
            for (Piece piece : running.pieces) {
                if (running.caught[piece.index()] || t < Math.max(piece.rises(), piece.shard() ? piece.leaves() : 0) || t >= piece.gone()) {
                    continue;
                }
                Vec3 at = middle.add(piece.at(t));
                double turned = Math.max(0, Math.min(t, piece.lands()) - piece.leaves()) * 13 + piece.index() * 40;
                if (piece.small()) {
                    float size = 1.05f * (float) (1 - smooth((t - piece.gone() + HuntStrike.FADES) / HuntStrike.FADES));
                    stone(minecraft, pose, buffers, at.add(0, 0.45, 0), camera, piece.index() + strike.id(), turned, size);
                } else {
                    chunk(minecraft, pose, buffers, at.add(0, 2, 0), camera, piece.index() + strike.id(), turned * 0.5);
                }
            }
            switch (strike.kind()) {
                case HAMMER -> hammer(minecraft, pose, buffers, middle, camera, strike, t);
                case DRILL -> drill(minecraft, pose, buffers, middle, camera, strike, t);
                case LIMB -> limb(minecraft, pose, buffers, middle, camera, running, t, partial);
                case CUT -> posts(minecraft, pose, buffers, middle, camera, strike, t);
                default -> { }
            }
        }
        for (Held piece : held) {
            stone(minecraft, pose, buffers, middle.add(piece.before.lerp(piece.at, partial)), camera, piece.look, (ticks + partial) * 3 + piece.look * 50, 0.6f);
        }
        for (Sent piece : sent) {
            stone(minecraft, pose, buffers, middle.add(sentAt(piece, partial)), camera, piece.look, (ticks + partial) * 19, 0.75f);
        }
        buffers.endBatch();
    }

    private static Vec3 sentAt(Sent piece, float partial) {
        double t = Math.max(0, ticks - 1 + partial - piece.began);
        return Manipulator.flown(piece.from, piece.way, t).add(piece.beside.scale(0.45 + 0.55 / (1 + t * 0.4)));
    }

    private static int light(Minecraft minecraft, Vec3 at) {
        return LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.x, Math.max(at.y, DepthsView.middle().getY() + 0.5), at.z));
    }

    private static void stone(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 camera, int look, double turned, float size) {
        if (size <= 0.02f) {
            return;
        }
        int light = light(minecraft, at), kind = Math.floorMod(look, STONES.length);
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(Axis.XP.rotationDegrees((float) turned + look * 37));
        pose.mulPose(Axis.ZP.rotationDegrees((float) turned * 0.6f + look * 71));
        pose.scale(size, size, size);
        ColossusFightView.lump(minecraft, pose, buffers, STONES[kind], light, 0, 0, 0, 0.85f, 0);
        ColossusFightView.lump(minecraft, pose, buffers, STONES[(kind + 1) % STONES.length], light, 0.3f, 0.22f, 0.15f, 0.55f, 35);
        pose.popPose();
    }

    /** A piece of a building: a bit of wall, what is left of a corner, a floor's slab sticking out of it. */
    private static void chunk(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 camera, int look, double turned) {
        int light = light(minecraft, at);
        BlockState wall = WALLS[Math.floorMod(look, WALLS.length)], other = WALLS[Math.floorMod(look + 1, WALLS.length)];
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(Axis.YP.rotationDegrees(look * 63));
        pose.mulPose(Axis.XP.rotationDegrees((float) turned));
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                int pick = pick(look, i, j);
                if (i * j == 0 || pick > 350) {
                    ColossusFightView.lump(minecraft, pose, buffers, pick % 3 == 0 ? other : wall, light, i * 1.6f, j * 1.6f, 0, 1.62f, 0);
                }
                if (i == -1 && pick % 4 != 0) {
                    ColossusFightView.lump(minecraft, pose, buffers, wall, light, i * 1.6f, j * 1.6f, 1.6f, 1.6f, 0);
                }
            }
        }
        ColossusFightView.lump(minecraft, pose, buffers, Blocks.DARK_OAK_LOG.defaultBlockState(), light, 0.4f, 0, 1.4f, 1.1f, 0);
        pose.popPose();
    }

    private static int pick(int seed, int i, int j) {
        return Math.floorMod((seed * 31 + i * 17 + j * 101) * 7919, 1000);
    }

    /** A hammer's head with what is left of its shaft, upright; pieces of it are gone after each blow. */
    private static void hammer(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 middle, Vec3 camera, HuntStrike strike, double t) {
        boolean last = strike.part() == HuntStrike.PARTS - 1;
        if (last && t >= strike.lands()) {
            return;
        }
        Vec3 at = middle.add(strike.hammer(t));
        int light = light(minecraft, at);
        double swung = t < strike.lands() - 6 ? 1 : 1 - (t - strike.lands() + 6) / 6;
        float size = strike.part() == 0 ? (float) smooth(t / 20) : 1;
        if (size <= 0.02f) {
            return;
        }
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(Axis.YP.rotationDegrees(Math.floorMod(strike.seed(), 360) + (float) (strike.part() == 0 ? (1 - smooth(t / 50)) * 300 : 0)));
        pose.mulPose(Axis.ZP.rotationDegrees((float) (13 * Math.max(0, swung) * Math.sin(t * 0.25))));
        pose.scale(size, size, size);
        float step = 1.75f;
        for (int i = -2; i <= 2; i++) {
            for (int j = 0; j < 3; j++) {
                for (int k = -1; k <= 1; k++) {
                    int pick = pick(strike.seed() + k * 13, i, j);
                    boolean core = i == 0 && k == 0;
                    if (!core && pick < strike.part() * 270) {
                        continue;  // broken off
                    }
                    BlockState block = Math.abs(i) == 2 ? pick % 5 == 0 ? DARK : IRON : pick % 7 == 0 ? IRON : WALLS[pick % WALLS.length];
                    ColossusFightView.lump(minecraft, pose, buffers, block, light, i * step + (pick % 11 - 5) * 0.03f, (j + 0.5f) * step, k * step + (pick % 13 - 6) * 0.03f,
                            step * 1.03f, pick % 9 - 4);
                }
            }
        }
        for (int j = 0; j < 4 - strike.part(); j++) {
            ColossusFightView.lump(minecraft, pose, buffers, j % 2 == 0 ? DARK : Blocks.DARK_OAK_LOG.defaultBlockState(), light, 0, 3 * step + 0.6f + j * 1.15f, 0, 1.2f, j * 11);
        }
        pose.popPose();
    }

    /**
     * A cone of debris wound round the way it goes, turning. It is put together over the arena piece by piece, from its
     * tip back, each torn out of the ground all round and drawn in; then it turns faster and faster, and goes.
     */
    private static void drill(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 middle, Vec3 camera, HuntStrike strike, double t) {
        if (t >= strike.struck()) {
            return;
        }
        ColossusStrike.Row line = strike.line();
        Vec3 at = middle.add(strike.drill(t));
        int light = light(minecraft, at), number = 0;
        double fast = Mth.clamp(t - HuntStrike.DRILL_FORMED, 0, HuntStrike.DRILL_GOES - HuntStrike.DRILL_FORMED);
        double turned = 5 * t + 13 * fast * fast / (HuntStrike.DRILL_GOES - HuntStrike.DRILL_FORMED) + 26 * Math.max(0, t - HuntStrike.DRILL_GOES);
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        // Its tip toward +z here.
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(line.dx(), line.dz())));
        pose.mulPose(Axis.ZP.rotationDegrees((float) (turned % 360)));
        for (int ring = 0; ring <= 6; ring++) {
            float wide = ring * 0.4f, back = -ring * 1.15f, lump = 0.95f + ring * 0.1f;
            int around = ring == 0 ? 1 : 2 + ring;
            for (int i = 0; i < around; i++, number++) {
                float angle = i * Mth.TWO_PI / around + ring * 0.5f;
                int pick = pick(strike.seed(), ring, i);
                double in = smooth((t - 4 - number * 1.05) / 24);
                if (in <= 0) {
                    continue;
                }
                float out = (float) (wide + (1 - in) * (8 + pick % 7)), behind = (float) (back + (1 - in) * (pick % 13 - 6));
                ColossusFightView.lump(minecraft, pose, buffers, ring == 0 || pick % 4 == 0 ? IRON : pick % 4 == 1 ? DARK : STONES[pick % STONES.length], light,
                        Mth.cos(angle) * out, Mth.sin(angle) * out, behind, lump * (float) Math.min(1, in * 4), pick % 60 + (float) (1 - in) * 200);
            }
        }
        pose.popPose();
    }

    private static void limb(Minecraft minecraft, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 middle, Vec3 camera, Running running, double t, float partial) {
        HuntStrike strike = running.strike;
        if (strike.part() == 0 && t < HuntStrike.BREAKS) {
            return;
        }
        // Earth heaved up round where it comes out.
        Vec3 hole = middle.add(strike.hole());
        int light = light(minecraft, hole.add(0, 1, 0));
        double up = (strike.part() == 0 ? smooth((t - HuntStrike.BREAKS) / 3) : 1) * (strike.next() < 0 ? 1 - smooth((t - strike.ends() + 9) / 9) : 1);
        for (int i = 0; i < 13; i++) {
            double angle = i * 2 * Math.PI / 13;
            int pick = pick(strike.hole().hashCode(), i, 3);
            double out = 3.2 + pick % 10 * 0.12;
            pose.pushPose();
            pose.translate(hole.x + Math.sin(angle) * out - camera.x, hole.y - 0.9 + up * 0.9 - camera.y, hole.z + Math.cos(angle) * out - camera.z);
            pose.mulPose(Axis.YP.rotation((float) angle));
            pose.mulPose(Axis.XP.rotationDegrees(28 + pick % 20));
            ColossusFightView.lump(minecraft, pose, buffers, STONES[pick % STONES.length], light, 0, 0, 0, 1.6f + pick % 7 * 0.1f, 0);
            pose.popPose();
        }
        RelicColossus colossus = ColossusFightView.shown();
        if (colossus == null || !(minecraft.getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer)) {
            return;
        }
        Vec3 at = middle.add(limbStands(strike)).add(0, -strike.dives(t), 0).subtract(camera);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        ColossusFightView.turn(colossus, 0);
        drawing = Drawing.LIMB;
        drawnPartial = partial;
        drawnLimb = running;
        try {
            renderer.render(colossus, 0, partial, pose, buffers, light);
        } finally {
            drawing = Drawing.NOTHING;
            drawnLimb = null;
        }
        pose.popPose();
    }

    /** How far the wall reaches to either side of its middle. */
    private static double wide(double off) {
        return Math.sqrt(Math.max(0, ColossusStrike.OUT_BOUND * ColossusStrike.OUT_BOUND - off * off));
    }

    /** A point {@code past} the wall, and that far along it from its middle. */
    private static Vec3 wall(HuntStrike strike, double past, double along) {
        double s = Math.sin(strike.x()), c = Math.cos(strike.x()), off = strike.z() + past;
        return ColossusStrike.arenaMiddle(true).add(s * off + c * along, 0, c * off - s * along);
    }

    /** The debris the wall is made of, hanging one over another all along it. */
    private static void posts(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 middle, Vec3 camera, HuntStrike strike, double t) {
        double up = smooth((t - 12) / (strike.lands() - 12)) * (1 - smooth((t - strike.ends() + 10) / 10)), wide = wide(strike.z());
        if (up <= 0) {
            return;
        }
        int posts = (int) (wide / 1.7);
        for (int i = -posts; i <= posts; i++) {
            Vec3 at = middle.add(wall(strike, 0, i * 1.7));
            if (at.distanceToSqr(camera) > 75 * 75) {
                continue;
            }
            for (int j = 0; j < 3; j++) {
                int pick = pick(strike.seed(), i, j);
                double high = (0.6 + j * 1.9 + 0.25 * Math.sin(t * 0.12 + pick)) * up - 1.5 * (1 - up);
                stone(minecraft, pose, buffers, at.add((pick % 7 - 3) * 0.12, high, (pick % 5 - 2) * 0.12), camera, pick, t * (1 + pick % 3), 1.5f + pick % 5 * 0.1f);
            }
        }
    }

    // ---- The ground, and what shines ----

    /** An arc as the colossus' own, but thick enough to be seen so far off. */
    private static void farArc(BufferBuilder buffer, Matrix4f matrix, Vec3 from, Vec3 to, int number, int turn, float strong) {
        ColossusFightView.arc(buffer, matrix, from, to, number, turn, strong, true);
    }

    /**
     * The way what is held would fly, let go now: dashes running along it, violet; golden if it would get to the
     * colossus, whether or not that is there to be hit. It ends where it would run into the city.
     */
    private static void path(BufferBuilder buffer, Matrix4f matrix, Vec3 from, LocalPlayer player, float partial) {
        Vec3 look = player.getViewVector(partial), leaves = Manipulator.leaves(player.getEyePosition(partial), look);
        Vec3 origin = Vec3.atBottomCenterOf(DepthsView.middle());
        List<Vec3> points = new ArrayList<>(List.of(leaves));
        boolean reaches = false;
        for (int t = 1; t <= Manipulator.FLIES; t++) {
            Vec3 last = points.getLast(), next = Manipulator.flown(leaves, look, t);
            double then = place.ticks() == 0 ? 0 : Math.min(place.ticks(), placeTime + t);
            if (!place.hidden() && Manipulator.near(place.ball(then).add(origin), last, next) < Manipulator.REACHES) {
                reaches = true;
                points.add(next);
                break;
            }
            Vec3 stopped = Manipulator.stopped(player, last, next);
            points.add(stopped == null ? next : stopped);
            if (stopped != null) {
                break;
            }
        }
        float r = reaches ? 1 : 0.72f, g = reaches ? 0.72f : 0.5f, b = reaches ? 0.25f : 1;
        double run = (ticks + partial) * 0.16;
        // Drawn from beside the eyes, where the manipulator does not hide it, over to where it really goes: right from
        // the eyes it would be seen end on, as no more than a stroke.
        Vec3 side = look.cross(new Vec3(0, 1, 0));
        Vec3 beside = (side.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : side.normalize()).scale(-1.7).add(0, -0.9, 0);
        for (int i = 0; i < points.size(); i++) {
            double on = i / (double) (points.size() - 1);
            points.set(i, points.get(i).add(beside.scale((1 + 9 * on) * (1 - on) * (1 - on))));
        }
        for (int i = 1; i < points.size(); i++) {
            Vec3 a = points.get(i - 1).subtract(origin).add(from), c = points.get(i).subtract(origin).add(from), wide = c.subtract(a).cross(c);
            if (wide.lengthSqr() < 1e-6) {
                continue;
            }
            wide = wide.normalize();
            for (int half = 0; half < 2; half++) {
                double s = (half + run) % 2 / 2, e = Math.min(1, s + 0.32);
                Vec3 p = a.lerp(c, s), q = a.lerp(c, e), broad = wide.scale(Math.max(0.03, p.length() * 0.005));
                float alpha = (float) Mth.clamp((i - 1 + s) * 0.8, 0.15, 0.95);
                ColossusFightView.ribbon(buffer, matrix, p, q, broad.scale(2.4), r, g, b, alpha * 0.3f);
                ColossusFightView.ribbon(buffer, matrix, p, q, broad, r, g, b, alpha);
            }
        }
        Vec3 end = points.getLast().subtract(origin).add(from);
        halo(buffer, matrix, end, Math.max(0.6, end.length() * (reaches ? 0.045 : 0.018)), r, g, b, reaches ? 0.5f : 0.8f);
    }

    /** Called by ColossusFightView#renderGround: x, y, z is the arena's middle from the camera. */
    static void renderGround(Matrix4f matrix, float x, float y, float z, float partial) {
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Vec3 from = new Vec3(x, y, z), ball = from.add(ball(partial));
        for (Running running : strikes) {
            HuntStrike strike = running.strike;
            double t = running.time(partial);
            for (Piece piece : running.pieces) {
                if (running.caught[piece.index()]) {
                    continue;
                }
                if (!piece.shard() && t > 16 && t < piece.lands()) {
                    double radius = piece.small() ? HuntStrike.STONE_RADIUS : HuntStrike.CHUNK_RADIUS;
                    ColossusFightView.zone(buffer, matrix, x, y, z, new ColossusStrike.Zone(piece.end().x, piece.end().z, 0, radius, -Math.PI, Math.PI),
                            0, (t - 16) / (piece.lands() - 16), t - 16);
                }
                if (piece.small() && t >= piece.lands() && t < piece.gone()) {
                    // There to be caught.
                    float pulse = (0.4f + 0.2f * Mth.sin((float) t * 0.35f + piece.index())) * (float) (1 - smooth((t - piece.gone() + HuntStrike.FADES) / HuntStrike.FADES));
                    ColossusFightView.annulus(buffer, matrix, x + (float) piece.end().x, y + 0.08f, z + (float) piece.end().z, 0.55f, 1.05f, R, G, B, pulse, 0);
                }
                if (!piece.shard() && t < piece.leaves() + 4) {
                    float strong = (float) (smooth((t - piece.rises()) / 5) * (1 - smooth((t - piece.leaves()) / 4)));
                    if (strong > 0.01f && (piece.index() < 5 || (ticks + piece.index()) % 3 == 0)) {
                        farArc(buffer, matrix, ball, from.add(piece.at(t)), piece.index(), ticks / 2, strong);
                    }
                }
            }
            switch (strike.kind()) {
                case HAMMER, LIMB -> {
                    if (t < strike.lands() && (strike.part() > 0 || t > 8)) {
                        ColossusFightView.zone(buffer, matrix, x, y, z, strike.zone(), 0, t / strike.lands(), t);
                    }
                    if (strike.kind() == Kind.HAMMER && t < strike.lands()) {
                        Vec3 head = from.add(strike.hammer(t)).add(0, 3, 0);
                        farArc(buffer, matrix, ball, head, 3, ticks / 2, 0.8f);
                        farArc(buffer, matrix, ball, head, 53, (ticks + 1) / 2, 0.5f);
                    }
                }
                case DRILL -> {
                    if (t < strike.struck()) {
                        ColossusFightView.strip(buffer, matrix, x, y, z, strike.line(), HuntStrike.DRILL_HALF, Math.max(0, strike.drilled(t)), t / strike.lands(), t);
                        if (t < strike.lands()) {
                            farArc(buffer, matrix, ball, from.add(strike.drill(t)), 5, ticks / 2, 0.8f);
                        }
                    }
                }
                case CUT -> cut(buffer, matrix, from, strike, t);
                default -> { }
            }
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && !held.isEmpty()) {
            // From the manipulator to each thing it holds.
            Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle());
            Vec3 hand = hand(player, partial).subtract(middle).add(from);
            for (int i = 0; i < held.size(); i++) {
                Held piece = held.get(i);
                if ((ticks + i) % 3 != 0) {
                    beam(buffer, matrix, hand, from.add(piece.before.lerp(piece.at, partial)), 0.03f, 0.5f);
                }
            }
        }
        double scene = ColossusFightView.since(partial), stops = GrabScene.active() ? GrabScene.field(scene) : 0;
        if (stops > 0 && player != null) {
            Vec3 hand = from.add(GrabScene.head());
            int number = 0;
            for (ColossusGrab.Rock rock : GrabScene.rocks()) {
                beam(buffer, matrix, hand, from.add(rock.at(scene)), 0.05f, 0.6f * (float) stops * (0.5f + 0.5f * Mth.sin((float) scene * 1.7f + number++)));
            }
        }
        if (ColossusFightView.leftBehind() != null && !on) {
            pillar(buffer, matrix, from.add(ColossusFightView.leftBehind()), partial);
        }
        if (player != null && !held.isEmpty() && manipulator.on()) {
            path(buffer, matrix, from, player, partial);
        }
        ColossusFightView.draw(buffer);
        haze(matrix, from, ball, partial);
        shine(matrix, from, partial);
    }

    /** Where the manipulator's head is, roughly, seen from the player's own eyes or from outside. */
    private static Vec3 hand(LocalPlayer player, float partial) {
        Vec3 look = player.getViewVector(partial), side = look.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : side.normalize();
        return player.getEyePosition(partial).add(look.scale(1.1)).add(side.scale(0.3)).add(0, -0.3, 0);
    }

    /** The part cut off, dim on the ground; the wall a curtain of violet between the debris. */
    private static void cut(BufferBuilder buffer, Matrix4f matrix, Vec3 from, HuntStrike strike, double t) {
        boolean stands = strike.standing(t);
        float shown = (float) (smooth(t / 8) * (1 - smooth((t - strike.ends() + 10) / 10))), flash = stands ? 0 : 0.5f + 0.5f * Mth.sin((float) t * 0.5f);
        float r = stands ? R : 1, g = stands ? G : 0.25f, b = stands ? B : 0.08f, alpha = (stands ? 0.2f : 0.12f + 0.14f * flash) * shown;
        double most = ColossusStrike.OUT_BOUND - strike.z();
        int steps = 24;
        for (int i = 0; i < steps; i++) {
            double a = most * i / steps, c = most * (i + 1) / steps, wa = wide(strike.z() + a), wc = wide(strike.z() + c);
            Vec3[] corners = {wall(strike, a, -wa), wall(strike, a, wa), wall(strike, c, wc), wall(strike, c, -wc)};
            for (Vec3 corner : corners) {
                buffer.addVertex(matrix, (float) (from.x + corner.x), (float) from.y + 0.05f, (float) (from.z + corner.z)).setColor(r, g, b, alpha);
            }
        }
        double wide = wide(strike.z());
        float high = stands ? 6.5f : 0.4f + 2 * (float) (t / strike.lands());
        for (int i = 0; i < 32; i++) {
            double a = -wide + 2 * wide * i / 32, c = -wide + 2 * wide * (i + 1) / 32;
            Vec3 p = from.add(wall(strike, 0, a)), q = from.add(wall(strike, 0, c));
            float strong = (stands ? 0.5f + 0.12f * Mth.sin((float) t * 0.4f + i) : 0.7f) * shown;
            buffer.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, strong);
            buffer.addVertex(matrix, (float) q.x, (float) q.y, (float) q.z).setColor(r, g, b, strong);
            buffer.addVertex(matrix, (float) q.x, (float) q.y + high, (float) q.z).setColor(r, g, b, 0);
            buffer.addVertex(matrix, (float) p.x, (float) p.y + high, (float) p.z).setColor(r, g, b, 0);
        }
        if (stands) {
            for (int i = 0; i < 4; i++) {
                double along = wide * (((ticks / 3 * 37 + i * 61) % 100) / 50.0 - 1);
                ColossusFightView.arc(buffer, matrix, from.add(wall(strike, 0, along)).add(0, 1, 0),
                        from.add(wall(strike, 0, Mth.clamp(along + 9, -wide, wide))).add(0, 4, 0), i + 90, ticks / 2, 0.7f * shown);
            }
        }
    }

    private static void beam(BufferBuilder buffer, Matrix4f matrix, Vec3 from, Vec3 to, float half, float alpha) {
        Vec3 wide = to.subtract(from).cross(to);
        if (wide.lengthSqr() > 1e-6) {
            wide = wide.normalize();
            ColossusFightView.ribbon(buffer, matrix, from, to, wide.scale(half * 3), R, G, B, alpha * 0.35f);
            ColossusFightView.ribbon(buffer, matrix, from, to, wide.scale(half), 0.85f, 0.7f, 1, alpha);
        }
    }

    /** A pillar of faint light over the manipulator that waits to be picked up. */
    private static void pillar(BufferBuilder buffer, Matrix4f matrix, Vec3 at, float partial) {
        float beat = 0.8f + 0.2f * Mth.sin((ticks + partial) * 0.12f);
        Vec3 side = new Vec3(-at.z, 0, at.x);
        if (side.lengthSqr() < 1e-3) {
            return;
        }
        side = side.normalize();
        for (float wide : new float[] {0.9f, 0.35f}) {
            Vec3 half = side.scale(wide);
            float alpha = 0.3f * beat;
            for (int i = -1; i <= 1; i += 2) {
                Vec3 edge = half.scale(i);
                buffer.addVertex(matrix, (float) at.x, (float) at.y, (float) at.z).setColor(R, G, B, alpha);
                buffer.addVertex(matrix, (float) (at.x + edge.x), (float) at.y, (float) (at.z + edge.z)).setColor(R, G, B, 0);
                buffer.addVertex(matrix, (float) (at.x + edge.x), (float) at.y + 26, (float) (at.z + edge.z)).setColor(R, G, B, 0);
                buffer.addVertex(matrix, (float) at.x, (float) at.y + 26, (float) at.z).setColor(R, G, B, 0);
            }
        }
        ColossusFightView.annulus(buffer, matrix, (float) at.x, (float) at.y + 0.07f, (float) at.z, 1.1f, 1.6f, R, G, B, 0.6f * beat, 0);
    }

    /** What there is to see of the colossus besides its lights: a darkness in the fog, its eye burning in that, the violet as it pulls at things. */
    private static void haze(Matrix4f matrix, Vec3 from, Vec3 ball, float partial) {
        float bright = on ? bright(partial) : 0;
        double t = Math.max(0, placeTime - 1 + partial), struck = ticks + partial - hitAt, fended = ticks + partial - fendedAt;
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        if (bright > 0.02f) {
            halo(buffer, matrix, ball, 34, 0.13f, 0.09f, 0.08f, 0.62f * bright);
            Vec3 eye = ball.add(place.stance(t).world(0, 0, 7.5).subtract(place.stance(t).at()));
            halo(buffer, matrix, eye, 10, 1, 0.36f, 0.05f, 0.85f * bright);
        }
        ColossusFightView.draw(buffer);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        if (bright > 0.02f && strikes.stream().anyMatch(running -> running.strike.part() == 0 && running.time < running.strike.lands() + 6)) {
            halo(buffer, matrix, ball.add(0, 5, 0), 24, R, G, B, 0.3f + 0.07f * Mth.sin((ticks + partial) * 0.8f));
        }
        if (failing > 0) {
            // The violet flares up, and goes out, and flares up.
            float tries = (ticks / 3 * 7919 % 5 < 2 ? 0.1f : 0.5f) * Math.min(1, failing / 12f);
            halo(buffer, matrix, ball.add(0, 4, 0), 17, R, G, B, tries);
            for (int i = 0; i < 4 && tries > 0.2f; i++) {
                double angle = i * 1.6 + ticks / 3;
                farArc(buffer, matrix, ball, ball.add(Math.sin(angle) * 13, i * 3 - 3, Math.cos(angle) * 13), i, ticks / 2, 0.9f);
            }
        }
        if (struck >= 0 && struck < 16) {
            halo(buffer, matrix, ball, 12 + struck * (falling >= 0 ? 2.6 : 0.8), 1, 0.62f, 0.3f, (float) (0.95 * (1 - struck / 16)));
        }
        if (fended >= 0 && fended < 22) {
            halo(buffer, matrix, ball, 20, R, G, B, (float) (0.8 * (1 - fended / 22)));
        }
        ColossusFightView.draw(buffer);
        RenderSystem.defaultBlendFunc();
    }

    /** Light added to what is there: the violet on whatever flies. */
    private static void shine(Matrix4f matrix, Vec3 from, float partial) {
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (Running running : strikes) {
            double t = running.time(partial);
            for (Piece piece : running.pieces) {
                if (!running.caught[piece.index()] && t > piece.rises() + 3 && t < piece.lands()) {
                    halo(buffer, matrix, from.add(piece.at(t)).add(0, 0.5, 0), piece.small() ? 1.7 : 5, R, G, B, piece.small() ? 0.4f : 0.45f);
                }
            }
            if (running.strike.kind() == Kind.HAMMER && t < running.strike.lands()) {
                halo(buffer, matrix, from.add(running.strike.hammer(t)).add(0, 3, 0), 9, R, G, B, 0.32f);
            } else if (running.strike.kind() == Kind.DRILL && t < running.strike.struck()) {
                halo(buffer, matrix, from.add(running.strike.drill(t)), 6, R, G, B, 0.4f);
            }
        }
        for (Held piece : held) {
            halo(buffer, matrix, from.add(piece.before.lerp(piece.at, partial)), 0.8, R, G, B, 0.35f);
        }
        for (Sent piece : sent) {
            halo(buffer, matrix, from.add(sentAt(piece, partial)), 2.2, R, G, B, 0.55f);
        }
        double scene = ColossusFightView.since(partial);
        for (ColossusGrab.Rock rock : GrabScene.rocks()) {
            if (scene > rock.leaves() && scene < ColossusGrab.TOSSED + 6) {
                halo(buffer, matrix, from.add(rock.at(scene)), 1.6, R, G, B, 0.4f);
            }
        }
        ColossusFightView.draw(buffer);
        RenderSystem.defaultBlendFunc();
    }

    /** A soft round light, facing the camera, brightest in its middle. */
    static void halo(BufferBuilder buffer, Matrix4f matrix, Vec3 at, double radius, float r, float g, float b, float alpha) {
        double far = at.length();
        // Not all over the screen, close by.
        alpha *= (float) Mth.clamp((far - radius) / (4 * radius), 0, 1);
        if (far < 0.3 || alpha <= 0.004f) {
            return;
        }
        Vec3 way = at.normalize(), side = way.cross(new Vec3(0, 1, 0));
        side = (side.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : side.normalize()).scale(radius);
        Vec3 up = side.cross(way);
        int pieces = 20;
        for (int i = 0; i < pieces; i++) {
            double a0 = i * 2 * Math.PI / pieces, a1 = (i + 1) * 2 * Math.PI / pieces;
            for (int ring = 0; ring < 2; ring++) {
                double in = ring == 0 ? 0 : 0.4, out = ring == 0 ? 0.4 : 1;
                float inner = ring == 0 ? alpha : alpha * 0.36f, outer = ring == 0 ? alpha * 0.36f : 0;
                corner(buffer, matrix, at, side, up, a0, in, r, g, b, inner);
                corner(buffer, matrix, at, side, up, a0, out, r, g, b, outer);
                corner(buffer, matrix, at, side, up, a1, out, r, g, b, outer);
                corner(buffer, matrix, at, side, up, a1, in, r, g, b, inner);
            }
        }
    }

    private static void corner(BufferBuilder buffer, Matrix4f matrix, Vec3 at, Vec3 side, Vec3 up, double angle, double out, float r, float g, float b, float alpha) {
        double c = Math.cos(angle) * out, s = Math.sin(angle) * out;
        buffer.addVertex(matrix, (float) (at.x + side.x * c + up.x * s), (float) (at.y + side.y * c + up.y * s), (float) (at.z + side.z * c + up.z * s)).setColor(r, g, b, alpha);
    }

    // ---- In the player's hand ----

    /** Whether this one has the manipulator in their hand, seen from outside (ItemInHandLayerMixin): then it is drawn, and nothing else they hold. */
    public static boolean inHand(LivingEntity entity) {
        return entity == Minecraft.getInstance().player && (carrying() || GrabScene.active());
    }

    /** Draws it, the pose at the hand as for an item there. */
    public static void renderInHand(PoseStack pose, MultiBufferSource buffers, int light) {
        if (!carrying() && !GrabScene.taken()) {
            return;
        }
        pose.mulPose(Axis.XP.rotationDegrees(30));
        rod(pose, buffers, light, 0.62f);
    }

    /** The manipulator, its middle here and its head toward -z. */
    private static void rod(PoseStack pose, MultiBufferSource buffers, int light, float size) {
        Minecraft minecraft = Minecraft.getInstance();
        RelicColossus colossus = ColossusFightView.shown();
        if (colossus != null && minecraft.getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer) {
            pose.pushPose();
            pose.scale(size, size, size);
            // Drawn lying on the ground, its head toward -x (RelicColossusModel).
            pose.mulPose(Axis.YP.rotationDegrees(-90));
            pose.translate(0, -0.225, 0);
            renderer.renderManipulator(colossus, minecraft.getTimer().getGameTimeDeltaPartialTick(false), pose, buffers, light);
            pose.popPose();
        }
    }

    /** The arms of who holds it, seen from outside (HumanoidModelMixin). */
    public static void arms(HumanoidModel<?> model, LivingEntity entity) {
        if (!inHand(entity)) {
            return;
        }
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        if (GrabScene.active()) {
            GrabScene.arms(model, partial);
            return;
        }
        float strong = Mth.lerp(partial, fieldBefore, field);
        model.rightArm.xRot = Mth.lerp(strong, -0.6f, -1.5f + model.head.xRot);
        model.rightArm.yRot = Mth.lerp(strong, -0.1f, -0.1f + model.head.yRot);
        model.leftArm.xRot = Mth.lerp(strong, model.leftArm.xRot, -1.35f + model.head.xRot);
        model.leftArm.yRot = Mth.lerp(strong, model.leftArm.yRot, 0.5f + model.head.yRot);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onHand(RenderHandEvent event) {
        if (!carrying() || DescentCutscene.handsOff()) {
            return;
        }
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        float partial = event.getPartialTick(), strong = Mth.lerp(partial, fieldBefore, field), t = ticks + partial;
        float kick = Mth.clamp(1 - (Manipulator.WAIT_SENT - manipulator.waiting()) / 8f, 0, 1) * (manipulator.waiting() > Manipulator.WAIT ? 1 : 0);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(Mth.lerp(strong, 0.52f, 0.34f) + strong * 0.006f * Mth.sin(t * 2.7f), Mth.lerp(strong, -0.5f, -0.36f) + strong * 0.006f * Mth.sin(t * 3.3f),
                Mth.lerp(strong, -0.85f, -0.95f) + 0.25f * kick);
        pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(strong, 14, 7)));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(strong, 24, 9) + 16 * kick));
        rod(pose, event.getMultiBufferSource(), event.getPackedLight(), 0.4f);
        pose.popPose();
    }

    // ---- Nothing else in hand ----

    /** What is in the inventory stays there: it does not open, and the hotbar is put away. */
    @SubscribeEvent
    static void onScreen(ScreenEvent.Opening event) {
        if (carrying() && event.getNewScreen() instanceof AbstractContainerScreen) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (carrying() && (event.getName().equals(VanillaGuiLayers.HOTBAR) || event.getName().equals(VanillaGuiLayers.SELECTED_ITEM_NAME))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (carrying()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (carrying() && Minecraft.getInstance().screen == null) {
            event.setCanceled(true);
        }
    }

    /** Before the game acts on its keys: none to change, drop or swap what is in hand; and no flying, so heavy is it (but creative's). */
    @SubscribeEvent
    static void onTickBefore(ClientTickEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!carrying()) {
            return;
        }
        Options options = Minecraft.getInstance().options;
        for (KeyMapping key : options.keyHotbarSlots) {
            drain(key);
        }
        drain(options.keyDrop);
        drain(options.keySwapOffhand);
        drain(options.keyInventory);
        if (player.getAbilities().flying && !player.isCreative()) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    private static void drain(KeyMapping key) {
        while (key.consumeClick()) {
            // Nothing comes of it.
        }
    }

    private static double smooth(double t) {
        return DescentCutscene.smooth(t);
    }
}
