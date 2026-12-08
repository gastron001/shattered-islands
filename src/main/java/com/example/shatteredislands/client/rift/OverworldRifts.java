package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.rift.RiftEventPayload;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Rifts in the overworld sky, drawn at their origin point through the whole event:
 * <ol>
 *   <li>From the start, small thin cracks spread from the origin; more and more of them appear,
 *       growing longer, thicker and brighter, around a small glow that swells.</li>
 *   <li>A few seconds before it breaks, the cracks are pulled back into the centre while it
 *       flares up; then it shrinks to a small flickering point and everything waits.</li>
 *   <li>When it breaks, the rift bursts out: the shattered glass grows and flies apart out of the centre,
 *       the glow settles and the rift's own cracks shoot out again. It stays open from then on.</li>
 * </ol>
 * Each rift gets its own pattern from its position. Uses {@link RiftShape}, larger than the
 * central island's rift since these are seen from far below. An overworld rift sucks magic in: a stream of it
 * drawn up into it from the land around (faintly while it forms, in full once open), and close by, glyphs of
 * it flying in.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class OverworldRifts {
    /** Size compared to the central island's rift (which is about 30 blocks tall). */
    private static final float SCALE = 2.5f;
    private static final int CRACK_COUNT = 22;
    /** Drawn up to this far away; fades out over the last {@link #FADE_DISTANCE} blocks. */
    private static final double VIEW_DISTANCE = 900;
    private static final double FADE_DISTANCE = 200;
    /** Glyphs flying in are drawn within this distance. */
    private static final double PARTICLE_DISTANCE = 96;
    /** The collapse starts this many seconds before the rift breaks open. */
    private static final float COLLAPSE_LEAD = 3.0f;
    /** How long the cracks take to be pulled in, in seconds; the rest of the lead is a pause. */
    private static final float COLLAPSE = 0.8f;
    /** After breaking open: how long the glass takes to fly out, and the cracks to grow back, in seconds. */
    private static final float BURST = 2.0f, REGROW = 2.5f;

    /**
     * Clear skies round a rift, from its event on for good: no clouds within {@link #CLEAR_RADIUS} blocks of it
     * (across the ground), coming back over the next {@link #CLEAR_EDGE}. They part over the event's first
     * {@link #CLEAR_IN} ms and stay away once it is open. See {@link #cloudVisibility} and
     * mixin/client/LevelRendererMixin.
     */
    private static final double CLEAR_RADIUS = 192, CLEAR_EDGE = 128;
    private static final long CLEAR_IN = 10_000;

    private record Forming(int x, int y, int z, long startedAt, long breaksAt) {}

    private static final List<Forming> forming = new ArrayList<>();
    private static final Map<Long, RiftShape> shapes = new HashMap<>();

    private OverworldRifts() {}

    public static void eventStarted(RiftEventPayload payload) {
        if (payload.breakTicks() < 0) {
            forming.clear();  // the rift was removed
            return;
        }
        long now = Util.getMillis();
        long started = now - payload.age() * 50L;
        forming.removeIf(f -> f.x() == payload.x() && f.z() == payload.z());
        forming.add(new Forming(payload.x(), payload.y(), payload.z(), started, started + payload.breakTicks() * 50L));
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        forming.clear();
    }

    private static RiftShape shape(int x, int z) {
        long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
        return shapes.computeIfAbsent(key, k -> {
            long seed = k * 0x9E3779B97F4A7C15L + 0x51F7;
            float spin = (float) ((seed >>> 40) % 360);
            return new RiftShape(seed, SCALE, CRACK_COUNT, spin).streaming(true, seed);
        });
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || minecraft.level == null
                || minecraft.level.dimension() != Level.OVERWORLD) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        long now = Util.getMillis();
        float time = (minecraft.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20f;
        List<RiftSky.Spot> opened = RiftSky.openedRifts();

        // Forming: cracks spreading. Dropped once open (or if the event never finished, e.g. the server stopped).
        forming.removeIf(f -> now > f.breaksAt() + 10_000
                || opened.stream().anyMatch(o -> o.x() == f.x() && o.z() == f.z()));
        for (Forming f : forming) {
            float untilBreak = (f.breaksAt() - now) / 1000f;
            if (untilBreak < COLLAPSE_LEAD) {
                draw(f.x(), f.y(), f.z(), camera, time, collapseState(COLLAPSE_LEAD - untilBreak, time), 0);
                continue;
            }
            long growEnd = f.breaksAt() - (long) (COLLAPSE_LEAD * 1000);
            float progress = Mth.clamp((now - f.startedAt()) / (float) Math.max(1, growEnd - f.startedAt()), 0, 1);
            RiftShape.State state = new RiftShape.State(
                    (float) Math.pow(progress, 1.2),  // more and more cracks
                    1,
                    0.3f + 0.7f * progress,          // from hairline to full thickness
                    0.45f + 0.55f * progress,
                    0,
                    0.12f + 0.6f * progress,         // a small glow that swells
                    0.4f + 0.6f * progress,
                    1);
            draw(f.x(), f.y(), f.z(), camera, time, state, 0.4f * progress);
        }

        for (RiftSky.Spot spot : opened) {
            float t = spot.appearedAt() == 0 ? 1000 : (now - spot.appearedAt()) / 1000f;
            draw(spot.x(), spot.y(), spot.z(), camera, time, openingState(t), easeOut(Mth.clamp(t / 3, 0, 1)));
        }
    }

    /**
     * How much of the clouds to draw for a camera here, from 1 (all) to 0 (none): less in the area of an
     * overworld rift, forming or open (see {@link #CLEAR_RADIUS}).
     */
    public static float cloudVisibility(double x, double z) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.level.dimension() != Level.OVERWORLD) {
            return 1;
        }
        long now = Util.getMillis();
        float clear = 0;
        for (Forming f : forming) {
            float parting = Mth.clamp((now - f.startedAt()) / (float) CLEAR_IN, 0, 1);
            clear = Math.max(clear, smooth(parting) * area(f.x(), f.z(), x, z));
        }
        // An open rift keeps its sky clear for good (one open before joining too, at once).
        for (RiftSky.Spot spot : RiftSky.openedRifts()) {
            clear = Math.max(clear, area(spot.x(), spot.z(), x, z));
        }
        return 1 - clear;
    }

    /** 1 within {@link #CLEAR_RADIUS} of the rift, down to 0 over {@link #CLEAR_EDGE} beyond. */
    private static float area(int riftX, int riftZ, double x, double z) {
        double dx = x - (riftX + 0.5), dz = z - (riftZ + 0.5);
        double d = Math.sqrt(dx * dx + dz * dz);
        return smooth((float) Mth.clamp(1 - (d - CLEAR_RADIUS) / CLEAR_EDGE, 0, 1));
    }

    private static float smooth(float x) {
        return x * x * (3 - 2 * x);
    }

    /** How a rift looks {@code t} seconds after its collapse began (before it breaks open). */
    private static RiftShape.State collapseState(float t, float time) {
        if (t < COLLAPSE) {
            // Every crack is pulled into the centre, which flares up.
            float c = t / COLLAPSE;
            float eased = c * c;
            return new RiftShape.State(1, 1 - eased, 1, 1 + c, 0, 0.72f + 2.5f * c, 1 + 2 * c, 1);
        }
        // The pause: the flare shrinks to a small, bright, flickering point, and nothing else.
        float shrink = easeOut(Mth.clamp((t - COLLAPSE) / 0.6f, 0, 1));
        float flicker = 0.75f + 0.25f * Mth.sin(time * 23) * Mth.sin(time * 7.3f);
        return new RiftShape.State(1, 0, 1, 1, 0, Mth.lerp(shrink, 3.2f, 0.3f) * flicker, 1.5f, 1);
    }

    /** How a rift looks {@code t} seconds after breaking open. */
    private static RiftShape.State openingState(float t) {
        float k = t;
        float burst = easeOut(Mth.clamp(k / BURST, 0, 1));
        float settle = easeOut(Mth.clamp(k / 1.5f, 0, 1));
        float regrow = easeOut(Mth.clamp((k - 0.4f) / REGROW, 0, 1));
        return new RiftShape.State(1, regrow, 1, 1, burst,
                Mth.lerp(settle, 4.2f, 1), Mth.lerp(settle, 3, 1), 1);
    }

    private static float easeOut(float x) {
        float inv = 1 - x;
        return 1 - inv * inv * inv;
    }

    private static void draw(int x, int y, int z, Vec3 camera, float time, RiftShape.State state, float stream) {
        double cx = x + 0.5, cy = y + 0.5, cz = z + 0.5;
        double distance = camera.distanceTo(new Vec3(cx, cy, cz));
        float fade = (float) Mth.clamp((VIEW_DISTANCE - distance) / FADE_DISTANCE, 0, 1);
        if (fade <= 0) {
            return;
        }
        Vector3f centre = new Vector3f((float) (cx - camera.x), (float) (cy - camera.y), (float) (cz - camera.z));
        RiftShape shape = shape(x, z);
        shape.render(centre, new Vector3f(centre).negate(), time, state.withFade(state.fade() * fade));
        shape.renderStream(centre, new Vector3f(centre).negate(), time, stream * fade);
    }

    /** Close to an open rift: glyphs of magic flying into it, from all round and below. */
    @SubscribeEvent
    static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isPaused() || minecraft.level == null || minecraft.player == null
                || minecraft.level.dimension() != Level.OVERWORLD) {
            return;
        }
        net.minecraft.util.RandomSource random = minecraft.level.getRandom();
        for (RiftSky.Spot spot : RiftSky.openedRifts()) {
            double cx = spot.x() + 0.5, cy = spot.y() + 0.5, cz = spot.z() + 0.5;
            if (minecraft.player.distanceToSqr(cx, cy, cz) > PARTICLE_DISTANCE * PARTICLE_DISTANCE) {
                continue;
            }
            for (int n = 0; n < 3; n++) {
                Vector3f from = new Vector3f(random.nextFloat() - 0.5f, -random.nextFloat() * 0.8f, random.nextFloat() - 0.5f)
                        .normalize().mul(8 + random.nextFloat() * 14);
                Vector3f into = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).mul(6);
                // These fly from where they appear (the point plus the offset) to the point.
                minecraft.level.addAlwaysVisibleParticle(net.minecraft.core.particles.ParticleTypes.ENCHANT,
                        cx + into.x, cy + into.y, cz + into.z, from.x, from.y, from.z);
                if (n == 0) {
                    minecraft.level.addAlwaysVisibleParticle(net.minecraft.core.particles.ParticleTypes.PORTAL,
                            cx + into.x, cy + into.y, cz + into.z, from.x, from.y, from.z);
                }
            }
        }
    }
}
