package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.boss.RelicColossusModel.Husk;
import com.example.shatteredislands.client.boss.RelicColossusRenderer;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.ColossusStrike;
import com.example.shatteredislands.world.depths.DescentPayloads.Crumbles;
import com.example.shatteredislands.world.depths.DescentPayloads.Storm;
import com.example.shatteredislands.world.depths.HuntPlace;
import com.example.shatteredislands.world.depths.StormShape;
import com.example.shatteredislands.world.depths.StormShape.Beam;
import com.example.shatteredislands.world.depths.StormShape.Pad;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

/**
 * The fourth phase as the player sees it (see ColossusStorm, StormShape): the storm, the rubble that hangs in it and
 * lifts them, what is left of the colossus in its eye, and, if they are too late, the end of it all from far off, with
 * time standing still for everything but them ({@code TickRateManager#setFrozen}, on this client only).
 *
 * <p>All of it is on both sides of the line between the Depths and the sky (Descent#DEPTHS_TOP), so it is drawn and
 * fogged here, not by DepthsView.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class StormView {
    private static final float R = 0.6f, G = 0.32f, B = 1;
    private static final BlockState[] RUBBLE = {Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.CRACKED_STONE_BRICKS.defaultBlockState(),
            Blocks.TUFF.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(), Blocks.DEEPSLATE_TILES.defaultBlockState(),
            Blocks.COBBLESTONE.defaultBlockState(), Blocks.RAW_IRON_BLOCK.defaultBlockState()};
    private static final BlockState IRON = Blocks.IRON_BLOCK.defaultBlockState(), DARK = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    /** What gives way once stepped on: darker than the rest, and cracked. */
    private static final BlockState[] ROTTEN = {Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(),
            Blocks.GILDED_BLACKSTONE.defaultBlockState()};
    /** How many pieces fly round in it; how far up and down from the camera any of it is drawn (blocks). */
    private static final int FLYING = 170;
    private static final double SEEN = 78;
    /** How wide the storm lifts, over a piece of rubble; and at the top, where it carries them across to the next. */
    private static final double LIFT_OUT = 1.7, LIFT_HOLDS = 3.2;
    /** How long the white stays before the eyes once time has run back, and how long it takes to go. */
    private static final int BLIND = 14, BLIND_GOES = 34;

    /** Where it stands; null if there is none. */
    private static StormShape shape;
    /** When each piece of rubble that gives way was stepped on (in {@link #ticks}); and the highest stretch of the way up they have stood on. */
    private static int[] steppedAt = new int[0];
    private static int stretch;
    /** What of Storm it is in, or 0; the storm's clock, or in the end the ticks since the time ran out; and of any part, since it began. */
    private static int part, time, since;
    private static int nodes, ticks, blind = 1000;
    private static final int[] brokenAt = new int[StormShape.NODES];
    private static boolean lost;
    /** Where the player was as the manipulator was torn from them. */
    private static Vec3 torn = Vec3.ZERO;
    /** Whether they have been up on the deck. */
    private static boolean up;

    private StormView() {}

    // ---- From the server ----

    public static void storm(Storm payload) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || DepthsView.middle() == null) {
            return;
        }
        if (part == 0) {
            clear();
            RemainsView.clear();
            shape = new StormShape(payload.x(), payload.z());
            steppedAt = new int[shape.pads.size()];
            java.util.Arrays.fill(steppedAt, -1000);
            ColossusFightView.stormBegins();
            sound(ground().add(0, HuntPlace.BALL, 0), SoundEvents.BEACON_ACTIVATE, 16, 0.4f);
        }
        if (part != payload.what()) {
            part = payload.what();
            since = 0;
            time = payload.time();
            if (part == Storm.BURSTS) {
                blind = BLIND;
            } else if (part == Storm.FALLS) {
                FallScene.begin(shape, player);
            } else if (part == Storm.CORE) {
                sound(shape.core, SoundEvents.BEACON_DEACTIVATE, 8, 0.4f);
                sound(shape.core, ModSounds.COLOSSUS_ROAR.get(), 6, 0.45f);
                ColossusFightView.rumble(1.6f);
            }
        } else if (Math.abs(time - payload.time()) > 2) {
            time = payload.time();
        }
        for (int node = 0; node < StormShape.NODES; node++) {
            if ((payload.nodes() >> node & 1) != 0 && (nodes >> node & 1) == 0) {
                brokenAt[node] = ticks;
                ColossusFightView.rumble(0.9f);
            }
        }
        nodes = payload.nodes();
    }

    /** The player has stepped on something that gives way. */
    public static void crumbles(Crumbles payload) {
        if (shape != null && payload.pad() >= 0 && payload.pad() < steppedAt.length) {
            steppedAt[payload.pad()] = ticks;
            sound(shape.pads.get(payload.pad()).top(), SoundEvents.DEEPSLATE_BREAK, 1.2f, 0.7f);
        }
    }

    /** All of it is over, or off; time goes on, if it stood still. */
    static void clear() {
        still(false);
        part = time = since = nodes = stretch = 0;
        shape = null;
        FallScene.stop();
        lost = up = false;
    }

    /** The third phase begins again: out of the white. */
    static void again() {
        clear();
        blind = 0;
    }

    /** The player has been dealt a deadly blow. */
    static void lost() {
        lost = true;
    }

    private static void still(boolean stands) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && part == Storm.BURSTS) {
            level.tickRateManager().setFrozen(stands);
        }
    }

    // ---- What others ask ----

    static boolean on() {
        return part != 0;
    }

    static StormShape shape() {
        return shape;
    }

    private static Vec3 ground() {
        return new Vec3(shape.x, 0, shape.z);
    }

    /** Whether the player still holds the manipulator. */
    static boolean carrying() {
        return part == Storm.ON && time < StormShape.PULLS && !lost;
    }

    /** How much of the fog under the islands is left there: none where the storm goes through it, nor where it all bursts. */
    public static float fog(double x, double z) {
        BlockPos middle = DepthsView.middle();
        if (part == 0 || middle == null) {
            return 1;
        }
        double out = Math.hypot(x - middle.getX() - 0.5 - shape.x, z - middle.getZ() - 0.5 - shape.z);
        double hole = 16 + (part == Storm.BURSTS ? blast(1) * 1.4 : 0);
        return (float) Mth.lerp(risen(1), 1, smooth((out - hole) / 22));
    }

    /** Ticks left until it destroys itself; below 0 if it does not count. */
    static double left(float partial) {
        return part == Storm.ON && time >= StormShape.OPENS && !lost ? Math.max(0, StormShape.OPENS + StormShape.LENGTH - now(partial)) : -1;
    }

    static int broken() {
        return Integer.bitCount(nodes);
    }

    /** Which hint there is to give: 0 none, 1 the way in, 2 the lift, 3 the nodes, 4 the core, 5 what gives way. And for how long it has been so. */
    static int hint() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (part == Storm.CORE) {
            return since > StormShape.SINKS ? 4 : 0;
        }
        if (part != Storm.ON || time < StormShape.OPENS + 10 || lost || player == null) {
            return 0;
        }
        if (up) {
            return broken() == 0 ? 3 : 0;
        }
        Vec3 at = local(player.position());
        if (stretch == 2 && at.y < shape.pads.get(3 * StormShape.EACH - 1).y()) {
            return 5;
        }
        Pad first = shape.pads.get(StormShape.EACH - 1);
        if (at.y > 2 && at.y < 12 && at.distanceTo(first.top()) < 9) {
            return 2;
        }
        return time < StormShape.OPENS + 260 ? 1 : 0;
    }

    private static double now(float partial) {
        return Math.max(0, time - 1 + partial);
    }

    private static double since(float partial) {
        return Math.max(0, since - 1 + partial);
    }

    /** The clock of the end: it stands from when time does, then runs back. */
    private static double end(float partial) {
        double t = since(partial);
        return t < StormShape.STOPS ? t : t < StormShape.BACKWARD ? StormShape.STOPS
                : StormShape.STOPS * (1 - smooth((t - StormShape.BACKWARD) / (StormShape.AGAIN - StormShape.BACKWARD)));
    }

    /** How far out the burst has got (blocks). */
    private static double blast(float partial) {
        double t = end(partial) - StormShape.BURSTS;
        return part != Storm.BURSTS || t <= 0 ? 0 : 5 + 52 * Math.pow(t / (StormShape.STOPS - StormShape.BURSTS), 0.7);
    }

    /** What makes the storm go round: as the clock does, but in the end as that one. */
    private static double whirl(float partial) {
        return part == Storm.BURSTS ? time + end(partial) : part == Storm.ON ? now(partial) : time + since(partial);
    }

    /** How far the storm has risen; it dies down once the core does. */
    private static double risen(float partial) {
        return switch (part) {
            case Storm.ON -> smooth((now(partial) - StormShape.RISES) / 110);
            case Storm.CORE -> 1 - 0.8 * smooth(since(partial) / 90);
            case Storm.TAKEN -> 0.2 * (1 - smooth(since(partial) / 60));
            case Storm.BURSTS -> 1;
            default -> 0;
        };
    }

    private static Vec3 local(Vec3 at) {
        return at.subtract(Vec3.atBottomCenterOf(DepthsView.middle()));
    }

    /** Where what is left of the colossus is: on its way up from where it stood into the storm's eye. */
    private static Vec3 husk(float partial) {
        return part != Storm.ON ? shape.core : ground().add(0, Mth.lerp(risenUp(partial), HuntPlace.BALL + 4, StormShape.CORE_Y), 0);
    }

    /** Whether they are on the way over from a lift to the next piece, and not above that yet. */
    private static boolean between(Vec3 at, Vec3 lift, Pad next) {
        Vec3 way = next.top().subtract(lift).multiply(1, 0, 1), from = at.subtract(lift).multiply(1, 0, 1);
        double reach = next.size() / 2.0 - 0.3;
        if (Math.abs(at.x - next.top().x) < reach && Math.abs(at.z - next.top().z) < reach) {
            return false;
        }
        double on = Mth.clamp(from.dot(way) / way.lengthSqr(), 0, 1);
        return from.distanceTo(way.scale(on)) < LIFT_OUT;
    }

    private static double risenUp(float partial) {
        return part != Storm.ON ? 1 : smooth((now(partial) - StormShape.COMES) / (StormShape.OPENS - 40 - StormShape.COMES));
    }

    /** How far it has opened, 0 to 1: once up there, the one half lifts off the other. */
    private static double opened(float partial) {
        return part != Storm.ON ? 1 : smooth((now(partial) - StormShape.OPENS + 50) / 60);
    }

    // ---- Going on ----

    static void tick(ClientLevel level, LocalPlayer player) {
        ticks++;
        blind++;
        if (part == 0) {
            return;
        }
        since++;
        if (part == Storm.ON && !lost) {
            time++;
        }
        if (part == Storm.FALLS) {
            FallScene.tick(level, player);
            return;
        }
        Vec3 at = local(player.position());
        up |= at.y >= StormShape.DECK && at.distanceTo(shape.core) < StormShape.SHELL;
        if (part == Storm.BURSTS) {
            end(level, player);
            return;
        }
        if (part == Storm.ON) {
            if (time == StormShape.RISES) {
                sound(ground().add(0, 6, 0), SoundEvents.WARDEN_ROAR, 10, 0.4f);
                sound(ground().add(0, 2, 0), SoundEvents.GENERIC_EXPLODE.value(), 8, 0.4f);
            }
            if (time > StormShape.RISES && time < StormShape.OPENS) {
                ColossusFightView.rumble(0.35f);
                ColossusFightView.burst(level, ground().add(level.random.nextGaussian() * 9, 0, level.random.nextGaussian() * 9), 6, 0.5);
                if (time > StormShape.RISES + 20) {
                    // It eats its way through the city, toward the arena.
                    double on = 20 + 50 * smooth((time - StormShape.RISES - 20) / 120.0);
                    ColossusFightView.burst(level, ground().add(shape.inward.scale(on)).add(level.random.nextGaussian() * 4, 0, level.random.nextGaussian() * 4), 8, 0.6);
                    if (time % 9 == 0) {
                        sound(ground().add(shape.inward.scale(on)), level.random.nextBoolean() ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.DEEPSLATE_BREAK, 6, 0.5f);
                    }
                }
            }
            if (time == StormShape.PULLS) {
                torn = at.add(0, 1.4, 0);
                level.playLocalSound(player, SoundEvents.CHAIN_BREAK, player.getSoundSource(), 1.4f, 0.6f);
                level.playLocalSound(player, SoundEvents.ENDER_DRAGON_FLAP, player.getSoundSource(), 1, 0.6f);
            }
            if (time == StormShape.OPENS) {
                sound(ground().add(shape.inward.scale(20)).add(0, 5, 0), SoundEvents.TRIDENT_THUNDER.value(), 10, 0.7f);
                ColossusFightView.rumble(1.4f);
                sound(shape.core, SoundEvents.PISTON_EXTEND, 12, 0.4f);
            }
            for (int i = 0; i < shape.pads.size(); i++) {
                Pad pad = shape.pads.get(i);
                if (player.onGround() && Math.abs(at.y - pad.top().y) < 0.3 && at.distanceTo(pad.top()) < 2.4) {
                    stretch = Math.max(stretch, i / StormShape.EACH);
                }
                if (pad.falls() && Math.abs(at.y - pad.y()) < 24 && (ticks - steppedAt[i] < StormShape.SHAKES || level.random.nextInt(24) == 0)) {
                    // Crumbs of it come off all the time, and more as it goes.
                    Vec3 under = Vec3.atBottomCenterOf(DepthsView.middle()).add(pad.top()).add(level.random.nextGaussian() * 0.3 * pad.size(), -1.05, level.random.nextGaussian() * 0.3 * pad.size());
                    level.addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ROTTEN[0]), under.x, under.y, under.z, 0, -0.1, 0);
                }
                if (ticks - steppedAt[i] == StormShape.SHAKES) {
                    sound(pad.top(), SoundEvents.DEEPSLATE_BRICKS_BREAK, 1.6f, 0.5f);
                }
            }
            double left = left(1);
            if (left > 0 && left <= 15 * 20 && left % 20 < 1 || left > 15 * 20 && left < 60 * 20 && left % 40 < 1) {
                level.playLocalSound(player, SoundEvents.WARDEN_HEARTBEAT, player.getSoundSource(), 1.2f, 0.8f);
            }
            for (Beam beam : shape.beams(time, broken())) {
                if (up && beam.burns() && level.random.nextInt(2) == 0) {
                    Vec3 on = Vec3.atBottomCenterOf(DepthsView.middle()).add(beam.to());
                    level.addParticle(ParticleTypes.LAVA, on.x, on.y + 0.1, on.z, 0, 0, 0);
                    level.addParticle(ParticleTypes.SMOKE, on.x, on.y + 0.1, on.z, 0, 0.05, 0);
                }
            }
            for (int node = 0; up && node < StormShape.NODES; node++) {
                if (level.random.nextInt(6) == 0) {
                    Vec3 on = Vec3.atBottomCenterOf(DepthsView.middle()).add(shape.node(node));
                    boolean gone = (nodes >> node & 1) != 0;
                    level.addParticle(gone ? ParticleTypes.LARGE_SMOKE : ParticleTypes.ELECTRIC_SPARK, on.x, on.y + 0.5, on.z,
                            level.random.nextGaussian() * 0.15, 0.1, level.random.nextGaussian() * 0.15);
                }
            }
        }
        double strong = risen(1);
        if (strong > 0.1 && ticks % 14 == 0) {
            // Always round the player, on whichever side.
            double angle = level.random.nextDouble() * Math.PI * 2;
            Vec3 on = new Vec3(shape.x + Math.sin(angle) * 20, Math.max(2, at.y), shape.z + Math.cos(angle) * 20);
            sound(on, SoundEvents.ELYTRA_FLYING, (float) (0.9 * strong), 0.5f);
            if (level.random.nextInt(3) == 0) {
                sound(on, SoundEvents.TRIDENT_THUNDER.value(), (float) (1.6 * strong), 1.2f);
            }
        }
    }

    private static void end(ClientLevel level, LocalPlayer player) {
        if (since < StormShape.STOPS && since % 12 == 0) {
            level.playLocalSound(player, SoundEvents.WARDEN_HEARTBEAT, player.getSoundSource(), 1.4f, 0.7f + since * 0.004f);
        }
        if (since == StormShape.BURSTS) {
            level.playLocalSound(player, SoundEvents.GENERIC_EXPLODE.value(), player.getSoundSource(), 4, 0.35f);
            level.playLocalSound(player, SoundEvents.WARDEN_SONIC_BOOM, player.getSoundSource(), 4, 0.4f);
            level.playLocalSound(player, SoundEvents.LIGHTNING_BOLT_THUNDER, player.getSoundSource(), 4, 0.5f);
        }
        if (since > StormShape.BURSTS && since < StormShape.STOPS) {
            ColossusFightView.rumble(2.2f);
        }
        if (since == StormShape.STOPS) {
            // Not a sound, and nothing moves.
            Minecraft.getInstance().getSoundManager().stop();
            ColossusFightView.stillShaking();
            still(true);
        }
        if (since == StormShape.WORDS) {
            Minecraft.getInstance().setScreen(new OverloadScreen());
        }
        if (since == StormShape.BACKWARD) {
            level.playLocalSound(player, SoundEvents.PORTAL_TRAVEL, player.getSoundSource(), 0.6f, 1.8f);
        }
    }

    /** Moves the player as the storm does: away while it is shut, up where it lifts, back in where they would leave it. Before their own tick. */
    static void hold(LocalPlayer player) {
        if (lost || part == Storm.FALLS || player.isSpectator()) {
            return;
        }
        Vec3 at = local(player.position()), speed = player.getDeltaMovement();
        if (part == Storm.BURSTS) {
            // On the rubble they watch from.
            double dx = at.x - shape.view.x, dz = at.z - shape.view.z, most = StormShape.VIEW_HALF + 0.2;
            player.setDeltaMovement(Math.abs(dx) > most ? -Math.signum(dx) * 0.15 : speed.x, speed.y, Math.abs(dz) > most ? -Math.signum(dz) * 0.15 : speed.z);
            return;
        }
        double dx = at.x - shape.x, dz = at.z - shape.z, out = Math.max(0.01, Math.hypot(dx, dz));
        double pushed = 0;
        if (part == Storm.ON && time > StormShape.RISES - 20 && time < StormShape.OPENS && out < 30) {
            pushed = 0.12 + (30 - out) * 0.03;  // shut
        } else if (at.y >= 22 && out > StormShape.wall(at.y) - 2) {
            pushed = -Math.min(0.6, 0.1 + (out - StormShape.wall(at.y) + 2) * 0.1);
        }
        speed = speed.add(dx / out * Math.min(0.5, pushed), 0, dz / out * Math.min(0.5, pushed));
        double past = at.y < 22 ? shape.past(at.x, at.z) : 0;
        if (past > 0) {
            // Out of the arena there is only the way the storm has torn.
            speed = speed.add(shape.onWay(at.x, at.z).subtract(at.x, 0, at.z).normalize().scale(Math.min(0.5, 0.1 + past * 0.12)));
        }
        boolean flying = player.getAbilities().flying;
        if (!flying && (part != Storm.ON || time >= StormShape.OPENS)) {
            for (int i = 0; i < shape.pads.size() - 1; i++) {
                Pad pad = shape.pads.get(i), next = shape.pads.get(i + 1);
                double top = pad.y() + 1 + pad.lift(), off = Math.hypot(at.x - pad.top().x, at.z - pad.top().z);
                boolean over = at.y > top + 0.3;
                if (pad.lift() > 0 && (over ? between(at, pad.top(), next) : off < (at.y > pad.y() + 2.5 ? LIFT_HOLDS : LIFT_OUT)) && at.y > pad.y() + 0.5 && at.y < top + 2.5 && !player.isShiftKeyDown()) {
                    // Up, and there across, a little over the next piece, till they can come down on that.
                    if (over) {
                        Vec3 across = new Vec3(next.top().x - at.x, 0, next.top().z - at.z).normalize().scale(0.025);
                        speed = speed.add(across);
                    } else {
                        // It holds them: whoever ran into it is not to be carried out at its other side halfway up.
                        speed = new Vec3(speed.x * 0.8 + (pad.top().x - at.x) * 0.03, speed.y, speed.z * 0.8 + (pad.top().z - at.z) * 0.03);
                    }
                    double up = Mth.clamp((top + 0.9 - at.y) * 0.2, -0.1, 0.95);
                    speed = new Vec3(speed.x, Mth.lerp(0.3, speed.y, up) + 0.05, speed.z);
                    if (ticks % 10 == 0) {
                        player.level().playLocalSound(player, SoundEvents.BEACON_AMBIENT, player.getSoundSource(), 0.7f, 1.7f);
                    }
                }
            }
            // Whoever falls does not fall all the way: the storm bears them to where the stretch before that began.
            int back = Math.max(0, stretch - 1) * StormShape.EACH;
            if (stretch > 0 && !player.onGround() && at.y < shape.pads.get(stretch * StormShape.EACH).y() - 5) {
                Pad to = shape.pads.get(back);
                double over = at.y - to.y() - 1, bx = to.top().x - at.x, bz = to.top().z - at.z, far = Math.hypot(bx, bz);
                if (over < -2) {
                    speed = new Vec3(speed.x, 0.5, speed.z);  // past it already: up again
                    stretch = over < -30 ? 0 : stretch;
                } else if (far > 0.6) {
                    double fast = Math.min(0.75, far * 0.16);
                    speed = new Vec3(Mth.lerp(0.35, speed.x, bx / far * fast), Math.max(speed.y, over < 5 ? 0.05 : -0.6), Mth.lerp(0.35, speed.z, bz / far * fast));
                } else {
                    speed = new Vec3(speed.x * 0.4, Math.max(speed.y, -0.5), speed.z * 0.4);
                    if (over < 1.2) {
                        stretch--;
                    }
                }
            }
            if (speed.y < -1.1) {
                speed = new Vec3(speed.x, -1.1, speed.z);  // it bears them up, a little
            }
        }
        player.setDeltaMovement(speed);
        player.resetFallDistance();
    }

    // ---- The fog ----

    /** The fog of the Depths, of the layer over them and of the sky, one going over into the other on the way up. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onFog(ViewportEvent.RenderFog event) {
        if (part == 0 || DepthsView.middle() == null || event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        double y = local(event.getCamera().getPosition()).y;
        if (y < 60 || y > 168) {
            return;  // as DepthsView and the sky have it
        }
        float below = DepthsView.sightAt(event.getCamera().getPosition()), above = event.getFarPlaneDistance(), thick = 32;
        float far = y < 104 ? (float) Mth.lerp(smooth((y - 60) / 40), below, thick) : (float) Mth.lerp(smooth((y - 140) / 28), thick, above);
        event.setNearPlaneDistance((float) Math.min(event.getNearPlaneDistance(), y < 140 ? 3 : Mth.lerp(smooth((y - 140) / 28), 3, event.getNearPlaneDistance())));
        event.setFarPlaneDistance(far);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    // ---- What is solid in it ----

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (part == 0 || DepthsView.middle() == null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            solid(event.getCamera().getPosition(), partial);
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            glow(event.getCamera().getPosition(), partial);
        }
    }

    private static void solid(Vec3 camera, float partial) {
        Minecraft minecraft = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        Vec3 middle = Vec3.atBottomCenterOf(DepthsView.middle());
        double t = whirl(partial), strong = risen(partial), burst = blast(partial);
        // The rubble that carries the player: up out of the ground, one piece after another; it stays while the storm dies down.
        double built = part == Storm.ON ? now(partial) - StormShape.RISES : 1000;
        int number = 0;
        for (Pad pad : shape.pads) {
            double there = smooth((built - 10 - number * 2.2) / 34);
            number++;
            Vec3 at = middle.add(pad.top()).add(0, -0.5, 0);
            double let = part == Storm.FALLS ? since(partial) : 0, sinks = let * let * 0.03 * (1 + number % 5 * 0.15);
            double stepped = pad.falls() ? ticks - 1 + partial - steppedAt[number - 1] : 1000;
            if (sinks > pad.y() || stepped > StormShape.SHAKES + 26 && stepped < StormShape.BACK - 10) {
                continue;
            }
            if (stepped < StormShape.SHAKES) {
                at = at.add(0.05 * Math.sin(stepped * 2.6), 0.03 * Math.sin(stepped * 3.4), 0.05 * Math.sin(stepped * 2.9 + 1));
            } else if (stepped < StormShape.SHAKES + 26) {
                sinks += 0.045 * (stepped - StormShape.SHAKES) * (stepped - StormShape.SHAKES);
            } else if (stepped < StormShape.BACK) {
                there = smooth((stepped - StormShape.BACK + 10) / 10);
            }
            if (there <= 0 || Math.abs(at.y - camera.y) > SEEN || eaten(at.subtract(middle), burst)) {
                continue;
            }
            pad(minecraft, pose, buffers, pad, at.add(0, (there - 1) * (stepped < 1000 ? 4 : 30) - sinks, 0), camera, t, number, (float) there);
        }
        if (part == Storm.BURSTS) {
            ledge(minecraft, pose, buffers, middle.add(shape.view), camera, t);
        }
        for (int i = 0; i < FLYING && strong > 0.02; i++) {
            Vec3 at = flying(i, t, strong);
            if (Math.abs(at.y + middle.y - camera.y) > SEEN || eaten(at, burst)) {
                continue;
            }
            int look = i * 7919 % 97;
            lumps(minecraft, pose, buffers, middle.add(at), camera, look, t * (3 + look % 5), (0.7f + look % 7 * 0.22f) * (float) Math.min(1, strong * 1.5));
        }
        if (part == Storm.FALLS) {
            FallScene.renderSolid(pose, buffers, camera, partial);
        } else if (burst <= 0) {
            Vec3 husk = husk(partial).add(middle);
            // As big as the ball was, at first; it grows on the way up, unseen in the storm. Shut it turns; then it opens.
            float size = (float) Mth.lerp(risenUp(partial), 0.65, 1);
            double open = opened(partial), lifted = (Mth.lerp(open, 0, StormShape.OPENED) - 6) * size + (open >= 1 ? 0.12 * Math.sin(t * 0.05) : 0);
            org.joml.Quaternionf turned = new org.joml.Quaternionf().rotateY((float) (shape.comesIn - (1 - risenUp(partial)) * 9));
            int light = light(minecraft, husk);
            RemainsView.part(Husk.LOWER, 4, husk, turned, size, camera, pose, buffers, partial, light);
            RemainsView.part(Husk.UPPER, 4, husk.add(0, lifted, 0), turned, size, camera, pose, buffers, partial, light);
            RemainsView.part(Husk.RAMS, (float) (lifted / size + 6.4), husk, turned, size, camera, pose, buffers, partial, light);
        }
        RelicColossus colossus = RemainsView.colossus();
        if (colossus != null && minecraft.getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer) {
            double pulled = part == Storm.ON ? now(partial) - StormShape.PULLS : -1;
            if (pulled >= 0 && pulled < 60) {
                // Torn away, up and round into the storm.
                double s = pulled / 60, angle = s * 5, out = 4 + 14 * (1 - s);
                Vec3 in = new Vec3(shape.x + Math.sin(shape.toArena + angle) * out, 4 + 40 * s * s, shape.z + Math.cos(shape.toArena + angle) * out);
                Vec3 at = middle.add(torn.lerp(in, smooth(pulled / 50)));
                pose.pushPose();
                pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
                pose.mulPose(Axis.YP.rotationDegrees((float) pulled * 33));
                pose.mulPose(Axis.ZP.rotationDegrees((float) pulled * 21));
                renderer.renderManipulator(colossus, partial, pose, buffers, light(minecraft, at));
                pose.popPose();
            }
        }
        if (burst <= 0 && part != Storm.FALLS && opened(partial) > 0.3) {
            for (int node = 0; node < StormShape.NODES; node++) {
                node(minecraft, pose, buffers, middle.add(shape.node(node)), camera, node, t);
            }
        }
        if (part != Storm.TAKEN && part != Storm.FALLS && burst <= 0) {
            cage(minecraft, pose, buffers, middle.add(part == Storm.CORE ? shape.core(since(partial)) : husk(partial)), camera, t);
        }
        buffers.endBatch();
    }

    /** Where a piece that flies round is: round and round, slowly up, and in again at the bottom. */
    private static Vec3 flying(int i, double t, double strong) {
        int pick = Math.floorMod(i * 7919 + 13, 1000), other = Math.floorMod(i * 104729 + 7, 1000);
        double y = (pick * 0.19 + t * (0.12 + other % 7 * 0.03)) % 186, out = StormShape.wall(y) + (other % 100) * 0.09 - 2.5;
        double angle = other * 0.01 * Math.PI * 2 + t * (0.034 + pick % 9 * 0.0025);
        out *= 0.5 + 0.5 * strong;
        return new Vec3(shape.x + Math.sin(angle) * out, y * strong, shape.z + Math.cos(angle) * out);
    }

    private static boolean eaten(Vec3 at, double burst) {
        return burst > 0 && at.distanceTo(shape.core) < burst;
    }

    private static int light(Minecraft minecraft, Vec3 at) {
        return LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.x, Math.max(at.y, DepthsView.middle().getY() + 0.5), at.z));
    }

    private static void pad(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Pad pad, Vec3 at, Vec3 camera, double t, int number, float there) {
        int light = light(minecraft, at.add(0, 1, 0));
        pose.pushPose();
        // Never quite still, though what one stands on is.
        pose.translate(at.x - camera.x, at.y - camera.y + 0.05 * Math.sin(t * 0.06 + number * 1.7), at.z - camera.z);
        pose.mulPose(Axis.YP.rotationDegrees((1 - there) * 300 + 2.2f * Mth.sin((float) t * 0.04f + number)));
        pose.mulPose(Axis.ZP.rotationDegrees(1.6f * Mth.sin((float) t * 0.05f + number * 2.1f)));
        BlockState[] made = pad.falls() ? ROTTEN : RUBBLE;
        float off = (pad.from() + pad.to()) / 2f;
        for (int dx = pad.from(); dx <= pad.to(); dx++) {
            for (int dz = pad.from(); dz <= pad.to(); dz++) {
                int pick = Math.floorMod((number * 31 + dx * 17 + dz * 101) * 7919, 1000);
                BlockState block = pad.lift() > 0 && dx == 0 && dz == 0 ? IRON : pad.falls() ? made[pick % 5 == 0 ? 2 : pick % 2] : made[pick % (made.length - 1)];
                ColossusFightView.lump(minecraft, pose, buffers, block, light, dx - off, -0.01f * (pick % 5), dz - off, 1.01f, 0);
                if (pick % 3 != 0 && !pad.falls()) {
                    ColossusFightView.lump(minecraft, pose, buffers, made[(pick + 2) % made.length], light, (dx - off) * 0.8f, -0.75f - pick % 4 * 0.1f, (dz - off) * 0.8f, 0.85f, pick % 90);
                }
            }
        }
        if (!pad.falls()) {
            ColossusFightView.lump(minecraft, pose, buffers, made[number % made.length], light, 0.1f, pad.size() == 1 ? -0.8f : -1.5f, 0, pad.size() == 1 ? 0.6f : 0.95f, number * 23);
        }
        pose.popPose();
    }

    /** The piece of an island the end is watched from. */
    private static void ledge(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 top, Vec3 camera, double t) {
        int light = light(minecraft, top.add(0, 1, 0));
        pose.pushPose();
        pose.translate(top.x - camera.x, top.y - camera.y, top.z - camera.z);
        for (int layer = 0; layer < 4; layer++) {
            int half = StormShape.VIEW_HALF - layer;
            for (int dx = -half; dx <= half; dx++) {
                for (int dz = -half; dz <= half; dz++) {
                    if (layer == 0 || Math.abs(dx) == half || Math.abs(dz) == half) {
                        ColossusFightView.lump(minecraft, pose, buffers, RUBBLE[Math.floorMod(dx * 31 + dz * 17 + layer * 7, 4)], light, dx, -0.5f - layer, dz, 1.01f, 0);
                    }
                }
            }
        }
        pose.popPose();
    }

    private static void lumps(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 camera, int look, double turned, float size) {
        int light = light(minecraft, at);
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(Axis.XP.rotationDegrees((float) (turned % 360) + look * 37));
        pose.mulPose(Axis.ZP.rotationDegrees((float) (turned * 0.6 % 360) + look * 71));
        pose.scale(size, size, size);
        ColossusFightView.lump(minecraft, pose, buffers, RUBBLE[look % RUBBLE.length], light, 0, 0, 0, 1, 0);
        if (look % 2 == 0) {
            ColossusFightView.lump(minecraft, pose, buffers, RUBBLE[(look + 3) % RUBBLE.length], light, 0.6f, 0.3f, 0.2f, 0.8f, 35);
        }
        pose.popPose();
    }

    /** A node: a post on the deck, its cell between two clamps; broken, the cell is gone and it leans. */
    private static void node(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 camera, int node, double t) {
        int light = light(minecraft, at);
        boolean gone = (nodes >> node & 1) != 0;
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - 1.3 - camera.y, at.z - camera.z);
        pose.mulPose(Axis.YP.rotationDegrees(node * 120 + 20));
        if (gone) {
            pose.mulPose(Axis.ZP.rotationDegrees(11));
        }
        ColossusFightView.lump(minecraft, pose, buffers, DARK, light, 0, 0.2f, 0, 1.3f, 0);
        ColossusFightView.lump(minecraft, pose, buffers, IRON, light, 0, 0.55f, 0, 0.8f, 45);
        for (int side = -1; side <= 1; side += 2) {
            ColossusFightView.lump(minecraft, pose, buffers, DARK, light, side * 0.62f, 1.1f, 0, 0.36f, 0);
            ColossusFightView.lump(minecraft, pose, buffers, DARK, light, side * 0.62f, 1.45f, 0, 0.36f, 0);
            if (!gone || side < 0) {
                ColossusFightView.lump(minecraft, pose, buffers, IRON, light, side * 0.5f, 1.8f, 0, 0.36f, 0);
            }
        }
        if (!gone) {
            pose.translate(0, 1.4 + 0.05 * Math.sin(t * 0.15 + node), 0);
            pose.mulPose(Axis.YP.rotationDegrees((float) (t * 4 % 360)));
            ColossusFightView.lump(minecraft, pose, buffers, Blocks.AMETHYST_BLOCK.defaultBlockState(), 0xF000F0, 0, 0, 0, 0.62f, 0);
        }
        pose.popPose();
    }

    /** What is round the core itself: a few plates and rings that turn about it. */
    private static void cage(Minecraft minecraft, PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 camera, double t) {
        int light = light(minecraft, at);
        float size = part == Storm.CORE ? Mth.lerp((float) smooth(since / (double) StormShape.SINKS), 1, 0.45f) : 1;
        double turned = part == Storm.CORE ? time * 2 : t * 2;
        for (int ring = 0; ring < 3; ring++) {
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.scale(size, size, size);
            pose.mulPose(Axis.XP.rotationDegrees(ring * 60 + 20));
            pose.mulPose(Axis.ZP.rotationDegrees(ring * 40));
            pose.mulPose(Axis.YP.rotationDegrees((float) (turned * (1 + ring * 0.3) * (ring == 1 ? -1 : 1) % 360)));
            for (int i = 0; i < 8; i++) {
                if (ring == 2 && i % 3 == 0) {
                    continue;
                }
                double angle = i * Math.PI / 4, out = 2.1 + ring * 0.28;
                ColossusFightView.lump(minecraft, pose, buffers, i % 3 == ring ? Blocks.CUT_COPPER.defaultBlockState() : i % 2 == 0 ? IRON : DARK, light,
                        (float) (Math.sin(angle) * out), 0, (float) (Math.cos(angle) * out), 0.5f, (float) Math.toDegrees(angle));
            }
            pose.popPose();
        }
    }

    // ---- What shines, and the wall of wind ----

    private static void glow(Vec3 camera, float partial) {
        Vec3 from = Vec3.atBottomCenterOf(DepthsView.middle()).subtract(camera);
        double t = whirl(partial), strong = risen(partial), burst = blast(partial);
        Matrix4f matrix = new Matrix4f();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        BufferBuilder buffer = begin();
        if (strong > 0.01) {
            wall(buffer, matrix, from, t, (float) strong, burst);
        }
        ColossusFightView.draw(buffer);

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buffer = begin();
        if (part == Storm.ON && time >= StormShape.OPENS || part == Storm.CORE) {
            for (Pad pad : shape.pads) {
                if (pad.lift() > 0 && Math.abs(from.y + pad.y() + 10) < SEEN) {
                    lift(buffer, matrix, from.add(pad.top()), pad.lift(), t);
                }
            }
            if (part == Storm.ON && !up) {
                // Where the way up begins, seen from all over the arena.
                Vec3 first = from.add(shape.pads.getFirst().top());
                ColossusFightView.annulus(buffer, matrix, (float) first.x, (float) first.y + 0.05f, (float) first.z, 1.3f, 1.9f, 1, 0.75f, 0.3f, 0.6f, 0);
                HuntView.halo(buffer, matrix, first.add(0, 1.4, 0), 2.6, 1, 0.7f, 0.25f, 0.45f);
            }
        }
        if (burst <= 0) {
            core(buffer, matrix, from, partial, t);
        }
        for (int i = 0; i < 5 && strong > 0.3 && burst <= 0; i++) {
            // Lightning along the wall, now here, now there.
            int turn = (int) (t / 3) + i * 31;
            if (Math.floorMod(turn * 7919, 5) < 2) {
                double angle = Math.floorMod(turn * 104729, 628) * 0.01, y = Mth.clamp(-from.y, 0, 170) + Math.floorMod(turn * 15485863, 60) - 30, out = StormShape.wall(y);
                ColossusFightView.arc(buffer, matrix, from.add(shape.x + Math.sin(angle) * out, y, shape.z + Math.cos(angle) * out),
                        from.add(shape.x + Math.sin(angle + 0.5) * out, y + 9, shape.z + Math.cos(angle + 0.5) * out), i, (int) t, 0.8f * (float) strong, true);
            }
        }
        ColossusFightView.draw(buffer);
        if (part == Storm.BURSTS) {
            burst(matrix, from, burst, partial);
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static BufferBuilder begin() {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
    }

    /** Two sleeves of dust, streaks wound round them, one against the other; as much of them as is near. */
    private static void wall(BufferBuilder buffer, Matrix4f matrix, Vec3 from, double t, float strong, double burst) {
        int around = 44;
        double low = Math.max(0, Math.floor((-from.y - 80) / 5) * 5), high = Math.min(188 * strong, -from.y + 80);
        for (int layer = 0; layer < 2; layer++) {
            for (double y = low; y < high; y += 5) {
                for (int i = 0; i < around; i++) {
                    double a = i * 2 * Math.PI / around, b = (i + 1) * 2 * Math.PI / around;
                    dust(buffer, matrix, from, a, y, layer, t, strong, burst);
                    dust(buffer, matrix, from, b, y, layer, t, strong, burst);
                    dust(buffer, matrix, from, b, y + 5, layer, t, strong, burst);
                    dust(buffer, matrix, from, a, y + 5, layer, t, strong, burst);
                }
            }
        }
    }

    private static void dust(BufferBuilder buffer, Matrix4f matrix, Vec3 from, double angle, double y, int layer, double t, float strong, double burst) {
        double turned = angle - t * (layer == 0 ? 0.045 : 0.07), out = (StormShape.wall(y) + 2 + layer * 5) * (0.6 + 0.4 * strong);
        double streaks = 0.5 + 0.28 * Math.sin(turned * 3 + y * 0.11 + layer) + 0.22 * Math.sin(turned * 7 - y * 0.23 + 2) + 0.12 * Math.sin(turned * 17 + y * 0.4);
        double x = from.x + shape.x + Math.sin(angle) * out, up = from.y + y, z = from.z + shape.z + Math.cos(angle) * out, far = Math.sqrt(x * x + up * up + z * z);
        float alpha = (float) (Mth.clamp(streaks, 0, 1) * (layer == 0 ? 0.6 : 0.75) * strong * (1 - smooth((far - 110) / 90)) * (1 - smooth((y - 150) / 38)));
        if (burst > 0 && new Vec3(Math.sin(angle) * out, y - StormShape.CORE_Y, Math.cos(angle) * out).length() < burst + 6) {
            alpha = 0;
        }
        // Dust, and here and there the violet of what holds it up.
        float violet = (float) Mth.clamp(Math.sin(turned * 5 + y * 0.17) * 1.6 - 0.9, 0, 1) * 0.55f;
        buffer.addVertex(matrix, (float) x, (float) up, (float) z).setColor(Mth.lerp(violet, 0.36f, 0.5f), Mth.lerp(violet, 0.29f, 0.3f), Mth.lerp(violet, 0.24f, 0.85f), alpha);
    }

    /** A shaft of violet light, rings running up it. */
    private static void lift(BufferBuilder buffer, Matrix4f matrix, Vec3 at, int high, double t) {
        int sides = 14;
        for (int i = 0; i < sides; i++) {
            float a = i * Mth.TWO_PI / sides, b = (i + 1) * Mth.TWO_PI / sides, r = 1.45f;
            float ax = (float) at.x + Mth.sin(a) * r, az = (float) at.z + Mth.cos(a) * r, bx = (float) at.x + Mth.sin(b) * r, bz = (float) at.z + Mth.cos(b) * r;
            for (int half = 0; half < 2; half++) {
                float y0 = (float) at.y + half * high / 2f, y1 = y0 + high / 2f, low = half == 0 ? 0.4f : 0.2f, top = half == 0 ? 0.2f : 0.03f;
                buffer.addVertex(matrix, ax, y0, az).setColor(R, G, B, low);
                buffer.addVertex(matrix, bx, y0, bz).setColor(R, G, B, low);
                buffer.addVertex(matrix, bx, y1, bz).setColor(R, G, B, top);
                buffer.addVertex(matrix, ax, y1, az).setColor(R, G, B, top);
            }
        }
        for (int ring = 0; ring < 5; ring++) {
            double on = (t * 0.028 + ring / 5.0) % 1;
            ColossusFightView.annulus(buffer, matrix, (float) at.x, (float) (at.y + 0.1 + on * high), (float) at.z, 1, 1.5f, 0.8f, 0.6f, 1, (float) (0.75 * (1 - on)), 0);
        }
    }

    /** The core, its nodes, the arcs between them, and its beams. */
    private static void core(BufferBuilder buffer, Matrix4f matrix, Vec3 from, float partial, double t) {
        if (part == Storm.TAKEN || part == Storm.FALLS) {
            return;
        }
        boolean lies = part == Storm.CORE;
        Vec3 at = from.add(lies ? shape.core(since(partial)) : husk(partial));
        double sunk = lies ? smooth(since(partial) / StormShape.SINKS) : 0, left = left(partial);
        double beat = 0.8 + 0.2 * Math.sin(t * (left >= 0 && left < 60 * 20 ? 0.8 : 0.3)), size = Mth.lerp(sunk, 1.5, 0.6) * (0.94 + 0.06 * beat);
        ball(buffer, matrix, at, size, 1, 0.45f, 0.1f, (float) (0.85 * beat));
        ball(buffer, matrix, at, size * 0.68, 1, 0.8f, 0.4f, 0.8f);
        HuntView.halo(buffer, matrix, at, Mth.lerp(sunk, 7, 2.2), 1, 0.42f, 0.08f, (float) (0.6 * beat));
        if (part == Storm.ON && time < StormShape.OPENS) {
            // On its way over the city it glows through the fog; before the shell rather than round it, which would leave a dark disc.
            HuntView.halo(buffer, matrix, at.subtract(at.normalize().scale(StormShape.SHELL * 1.2)), 22, 1, 0.3f, 0.05f, 0.6f);
            return;
        }
        for (int node = 0; node < StormShape.NODES; node++) {
            Vec3 there = from.add(shape.node(node));
            double gone = ticks + partial - brokenAt[node];
            if ((nodes >> node & 1) != 0) {
                if (gone < 14) {
                    HuntView.halo(buffer, matrix, there, 1.5 + gone * 0.35, 0.85f, 0.7f, 1, (float) (1 - gone / 14));
                }
                continue;
            }
            // Failing: it goes dim now and then.
            float bright = Math.floorMod((int) (t / 2) * 7919 + node * 613, 9) < 2 ? 0.25f : 1;
            HuntView.halo(buffer, matrix, there, 1.7, R, G, B, 0.8f * bright);
            ColossusFightView.annulus(buffer, matrix, (float) there.x, (float) (from.y + StormShape.DECK + 0.12), (float) there.z, 1.2f, 1.55f, R, G, B, 0.5f * bright, 0);
            if (bright == 1) {
                ColossusFightView.arc(buffer, matrix, there, at, node, (int) t / 2, 0.55f);
            }
        }
        if (part != Storm.ON) {
            return;
        }
        for (int i = 0; i < StormShape.RAYS; i++) {
            // Those that go off into the storm, between the halves: thin, one flaring up as another goes out.
            Beam ray = shape.ray(i, t);
            Vec3 to = from.add(ray.to()), wide = to.subtract(at).cross(to);
            if (wide.lengthSqr() > 1e-6 && ray.strong() > 0.05f) {
                wide = wide.normalize();
                ColossusFightView.ribbon(buffer, matrix, at, to, wide.scale(0.5), 1, 0.25f, 0.05f, 0.2f * ray.strong());
                ColossusFightView.ribbon(buffer, matrix, at, to, wide.scale(0.22), 1, 0.5f, 0.15f, 0.5f * ray.strong());
                ColossusFightView.ribbon(buffer, matrix, at, to, wide.scale(0.08), 1, 0.92f, 0.7f, 0.85f * ray.strong());
            }
        }
        for (Beam beam : shape.beams(now(partial), broken())) {
            Vec3 to = from.add(beam.to()), wide = to.subtract(at).cross(to);
            if (wide.lengthSqr() < 1e-6) {
                continue;
            }
            wide = wide.normalize();
            if (beam.burns()) {
                ColossusFightView.ribbon(buffer, matrix, at, to, wide.scale(0.75), 1, 0.25f, 0.05f, 0.35f);
                ColossusFightView.ribbon(buffer, matrix, at, to, wide.scale(0.38), 1, 0.5f, 0.15f, 0.7f);
                ColossusFightView.ribbon(buffer, matrix, at, to, wide.scale(0.15), 1, 0.95f, 0.75f, 0.95f);
                HuntView.halo(buffer, matrix, to.add(0, 0.2, 0), 1.3, 1, 0.55f, 0.2f, 0.8f);
            } else {
                ColossusFightView.ribbon(buffer, matrix, at, to, wide.scale(0.07), 1, 0.35f, 0.2f, beam.strong() * 2);
            }
            ColossusFightView.annulus(buffer, matrix, (float) to.x, (float) (from.y + StormShape.DECK + 0.1), (float) to.z, 0, 0.8f, 1, 0.3f, 0.1f, beam.burns() ? 0.8f : 0.4f, 0);
        }
    }

    static void ball(BufferBuilder buffer, Matrix4f matrix, Vec3 at, double radius, float r, float g, float b, float alpha) {
        int rows = 10, around = 18;
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < around; j++) {
                for (int[] corner : new int[][] {{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
                    double up = (i + corner[0]) * Math.PI / rows, round = (j + corner[1]) * 2 * Math.PI / around;
                    Vec3 out = new Vec3(Math.sin(up) * Math.sin(round), Math.cos(up), Math.sin(up) * Math.cos(round));
                    // Dimmer toward its edge, as seen from here.
                    float edge = (float) Math.abs(out.dot(at.normalize()));
                    buffer.addVertex(matrix, (float) (at.x + out.x * radius), (float) (at.y + out.y * radius), (float) (at.z + out.z * radius))
                            .setColor(r, g * (0.55f + 0.45f * edge), b * (0.4f + 0.6f * edge), alpha * (0.35f + 0.65f * edge) * 0.5f);
                }
            }
        }
    }

    /** The end: it draws in, then a ball of fire, a ring of light running out ahead of it over the fog. */
    private static void burst(Matrix4f matrix, Vec3 from, double burst, float partial) {
        Vec3 at = from.add(shape.core);
        double t = end(partial);
        BufferBuilder buffer = begin();
        if (burst <= 0) {
            double near = t / StormShape.BURSTS;
            HuntView.halo(buffer, matrix, at, 12 + 24 * near, 1, 0.5f, 0.15f, (float) (0.5 + 0.5 * near));
            for (int i = 0; i < 9; i++) {
                double angle = i * 0.7 + t * 0.1, out = 40 * (1 - (near * 2 + i * 0.11) % 1);
                ColossusFightView.arc(buffer, matrix, at.add(Math.sin(angle) * out, Math.sin(i * 2.1) * out * 0.6, Math.cos(angle) * out), at, i, (int) t / 2, 0.9f, true);
            }
            ColossusFightView.draw(buffer);
            return;
        }
        ColossusFightView.draw(buffer);
        RenderSystem.defaultBlendFunc();
        buffer = begin();
        fire(buffer, matrix, at, burst, 0.95f, 0.36f, 0.07f, 0.8f, 0.10, t);
        ColossusFightView.draw(buffer);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buffer = begin();
        fire(buffer, matrix, at, burst * 0.96, 1, 0.55f, 0.18f, 0.55f, 0.2, t + 40);
        HuntView.halo(buffer, matrix, at, burst * 2.4, 1, 0.55f, 0.2f, 0.9f);
        float x = (float) at.x, y = (float) at.y - 8, z = (float) at.z, wave = (float) burst * 1.08f;
        ColossusFightView.annulus(buffer, matrix, x, y, z, wave * 0.86f, wave, 1, 0.8f, 0.5f, 0, 0.7f);
        ColossusFightView.annulus(buffer, matrix, x, y, z, wave, wave * 1.05f, 1, 0.9f, 0.7f, 0.7f, 0);
        ColossusFightView.draw(buffer);
    }

    /** A ball of fire, darker and brighter by turns, its edge uneven. */
    private static void fire(BufferBuilder buffer, Matrix4f matrix, Vec3 at, double radius, float r, float g, float b, float alpha, double rough, double t) {
        int rows = 26, around = 48;
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < around; j++) {
                for (int[] corner : new int[][] {{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
                    double up = (i + corner[0]) * Math.PI / rows, round = (j + corner[1]) % around * 2 * Math.PI / around;
                    double wild = 0.5 + 0.25 * Math.sin(round * 5 + up * 7 + t * 0.05) + 0.25 * Math.sin(round * 9 - up * 13 + t * 0.03) * Math.sin(up);
                    double out = radius * (1 - rough + rough * wild);
                    float hot = (float) wild;
                    buffer.addVertex(matrix, (float) (at.x + Math.sin(up) * Math.sin(round) * out), (float) (at.y + Math.cos(up) * out), (float) (at.z + Math.sin(up) * Math.cos(round) * out))
                            .setColor(Math.min(1, r * (0.45f + 0.7f * hot)), Math.min(1, g * (0.25f + 1.6f * hot * hot)), Math.min(1, b * (0.2f + 2.4f * hot * hot * hot)), alpha);
                }
            }
        }
    }

    // ---- Over it all ----

    /** White as the player is taken off to see it, and as time comes back round. Called by ColossusHud. */
    static void renderWhite(GuiGraphics graphics, float partial) {
        double white = 1 - (blind - 1 + partial - BLIND) / BLIND_GOES;
        if (part == Storm.BURSTS) {
            white = Math.max(white, (since(partial) - StormShape.AGAIN + 14) / 12);
        }
        int alpha = (int) (255 * Mth.clamp(white, 0, 1));
        if (alpha > 3) {
            graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | 0xFFF8EC);
        }
    }

    /** The ticks since the server seemed to break down over it (OverloadScreen), or below 0. */
    static double words(float partial) {
        return part == Storm.BURSTS ? since(partial) - StormShape.WORDS : -1;
    }

    private static void sound(Vec3 at, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        ColossusFightView.sound(at, sound, volume, pitch);
    }

    private static double smooth(double t) {
        return DescentCutscene.smooth(t);
    }
}
