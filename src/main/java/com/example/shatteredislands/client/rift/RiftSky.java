package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.client.world.FogReturnOverlay;
import com.example.shatteredislands.rift.RiftSkyPayload;
import com.example.shatteredislands.rift.RiftTravel;
import com.example.shatteredislands.ShatteredIslands;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Near an opened rift, a sky box (textures/environment/rift_sky_*.png) is drawn over the whole
 * overworld sky ({@link #COVERAGE}; below 1 it covers only a patch with a soft ragged edge centred
 * on the rift's direction): fully within {@link #FULL_RADIUS} blocks of the rift (measured horizontally), then fading
 * out over the next {@link #FADE_DISTANCE} blocks. When a rift opens it fades in over
 * {@link #APPEAR_MILLIS}. The distance fog is tinted to match.
 *
 * <p>In the Shattered Islands the same sky shows around the central island's rift, over the whole sky
 * ({@link #BELOW_COVERAGE}; below 1 only the lowest part, with the same soft ragged edge), fully within
 * {@link #BELOW_FULL_RADIUS} blocks of the rift (horizontally), fading out over the next
 * {@link #BELOW_FADE_DISTANCE}.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class RiftSky {
    private static final double FULL_RADIUS = 150;
    private static final double FADE_DISTANCE = 100;
    private static final long APPEAR_MILLIS = 4000;
    /**
     * Share of the whole sky the rift sky covers: 1 is all of it; less is a patch centred on the
     * direction of the rift.
     */
    private static final float COVERAGE = 1f;
    /** Softness of the patch's edge, and how far its ragged outline wanders, in degrees. */
    private static final float EDGE_SOFTNESS = 10, EDGE_RAGGEDNESS = 14;
    /** Each face is drawn as GRID x GRID pieces, so the patch's edge can be smooth. */
    private static final int GRID = 24;
    /**
     * Sky islands: share of the sky covered (1 is all of it; less is a patch from straight down),
     * and how far from the central rift.
     */
    private static final float BELOW_COVERAGE = 1f;
    private static final double BELOW_FULL_RADIUS = 160, BELOW_FADE_DISTANCE = 120;
    /**
     * The rift sky shows only while the camera is below {@link #MAX_Y} (both dimensions) and, in the
     * overworld, above {@link #OVERWORLD_MIN_Y}; it fades out over {@link #HEIGHT_FADE} blocks
     * inside those limits.
     */
    private static final double MAX_Y = 500, OVERWORLD_MIN_Y = 30, HEIGHT_FADE = 20;
    /** Straight down: the centre of the patch in the Shattered Islands. */
    private static final Vector3f DOWN = new Vector3f(0, -1, 0);
    /** Distance fog colour at full strength, red/green/blue 0 to 1. */
    private static final float FOG_R = 0.12f, FOG_G = 0.03f, FOG_B = 0.17f;

    /** One face: texture, centre direction, image-right direction, image-down direction. */
    private record Face(ResourceLocation texture, Vector3f centre, Vector3f right, Vector3f down) {}

    // Must match FACES in tools/make_rift_sky.py.
    private static final List<Face> FACES = List.of(
            face("north", 0, 0, -1, 1, 0, 0, 0, -1, 0),
            face("south", 0, 0, 1, -1, 0, 0, 0, -1, 0),
            face("east", 1, 0, 0, 0, 0, 1, 0, -1, 0),
            face("west", -1, 0, 0, 0, 0, -1, 0, -1, 0),
            face("up", 0, 1, 0, -1, 0, 0, 0, 0, 1),
            face("down", 0, -1, 0, 1, 0, 0, 0, 0, 1));

    /** An opened rift; {@code appearedAt} is when it opened (Util.getMillis), 0 if it was open before joining. */
    record Spot(int x, int y, int z, long appearedAt) {}

    /** The opened rifts this client knows of. */
    static List<Spot> openedRifts() {
        return spots;
    }

    private static List<Spot> spots = List.of();
    /** The rift whose sky shows most strongly, from the last {@link #strength} call. */
    private static Spot strongest;
    /** False until the first list after joining: rifts in that one were open already, no fade-in. */
    private static boolean received;

    private RiftSky() {}

    private static Face face(String name, float cx, float cy, float cz, float rx, float ry, float rz,
                             float dx, float dy, float dz) {
        return new Face(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/environment/rift_sky_" + name + ".png"),
                new Vector3f(cx, cy, cz), new Vector3f(rx, ry, rz), new Vector3f(dx, dy, dz));
    }

    public static void update(RiftSkyPayload payload) {
        long now = Util.getMillis();
        List<Integer> p = payload.positions();
        List<Spot> next = new ArrayList<>();
        for (int i = 0; i + 2 < p.size(); i += 3) {
            int x = p.get(i), y = p.get(i + 1), z = p.get(i + 2);
            long appeared = received ? now : 0;
            for (Spot old : spots) {
                if (old.x() == x && old.z() == z) {
                    appeared = old.appearedAt();
                }
            }
            next.add(new Spot(x, y, z, appeared));
        }
        spots = next;
        received = true;
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        spots = List.of();
        received = false;
        RiftOverlay.clear();
        FogReturnOverlay.clear();
    }

    private static boolean inShatteredIslands() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.dimension().equals(ShatteredIslands.DIMENSION);
    }

    /**
     * Sky islands: how near the central rift the camera is, horizontally only: 1 within
     * {@link #BELOW_FULL_RADIUS}, 0 beyond the fade. The fog under the islands is gone where this is 1.
     */
    public static float nearCentralRift(Vec3 camera) {
        if (!inShatteredIslands()) {
            return 0;
        }
        double dx = RiftTravel.CENTRAL_X - camera.x;
        double dz = RiftTravel.CENTRAL_Z - camera.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        float near = (float) Mth.clamp((BELOW_FULL_RADIUS + BELOW_FADE_DISTANCE - distance) / BELOW_FADE_DISTANCE, 0, 1);
        return near * near * (3 - 2 * near);
    }

    /** Sky islands: 0 = no rift sky below, 1 = full, for a camera at this position. */
    private static float belowStrength(Vec3 camera) {
        float near = nearCentralRift(camera) * heightLimit(camera.y, Double.NEGATIVE_INFINITY);
        return near * near * (3 - 2 * near);
    }

    /** 0 = no rift sky, 1 = fully covered, for a camera at this position. */
    private static float strength(Vec3 camera) {
        Minecraft minecraft = Minecraft.getInstance();
        if (spots.isEmpty() || minecraft.level == null || minecraft.level.dimension() != Level.OVERWORLD) {
            return 0;
        }
        long now = Util.getMillis();
        float best = 0;
        strongest = null;
        for (Spot spot : spots) {
            double dx = spot.x() + 0.5 - camera.x;
            double dz = spot.z() + 0.5 - camera.z;
            double distance = Math.sqrt(dx * dx + dz * dz);
            float near = (float) Mth.clamp((FULL_RADIUS + FADE_DISTANCE - distance) / FADE_DISTANCE, 0, 1);
            float appear = Mth.clamp((now - spot.appearedAt()) / (float) APPEAR_MILLIS, 0, 1);
            if (near * appear > best) {
                best = near * appear;
                strongest = spot;
            }
        }
        best *= heightLimit(camera.y, OVERWORLD_MIN_Y);
        // Ease in and out so the edge of the fade is not noticeable.
        return best * best * (3 - 2 * best);
    }

    /** 1 between the height limits, fading to 0 at them. */
    private static float heightLimit(double y, double minY) {
        float below = (float) Mth.clamp((MAX_Y - y) / HEIGHT_FADE, 0, 1);
        float above = (float) Mth.clamp((y - minY) / HEIGHT_FADE, 0, 1);
        return below * above;
    }

    @SubscribeEvent
    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY
                || com.example.shatteredislands.client.depths.DepthsView.active()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        float alpha;
        Vector3f towards;
        float coverage;
        if (inShatteredIslands()) {
            // Below, around the central rift.
            alpha = belowStrength(camera);
            towards = DOWN;
            coverage = BELOW_COVERAGE;
        } else {
            alpha = strength(camera);
            if (strongest == null) {
                return;
            }
            // The patch is centred on the direction from the camera to the rift.
            towards = new Vector3f((float) (strongest.x() + 0.5 - camera.x), (float) (strongest.y() - camera.y),
                    (float) (strongest.z() + 0.5 - camera.z)).normalize();
            coverage = COVERAGE;
        }
        if (alpha <= 0.003f) {
            return;
        }
        // The angle from that direction that holds that share of the sphere.
        float reach = (float) Math.toDegrees(Math.acos(1 - 2 * coverage));
        float time = Util.getMillis() / 1000f;

        Matrix4f matrix = new Matrix4f(event.getModelViewMatrix());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        Tesselator tesselator = Tesselator.getInstance();
        Vector3f corner = new Vector3f();
        for (Face face : FACES) {
            RenderSystem.setShaderTexture(0, face.texture());
            BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            // Corners of each piece in order: top-left, bottom-left, bottom-right, top-right of the image.
            int[][] order = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
            boolean any = false;
            for (int gy = 0; gy < GRID; gy++) {
                for (int gx = 0; gx < GRID; gx++) {
                    float[] alphas = new float[4];
                    float most = 0;
                    for (int n = 0; n < 4; n++) {
                        float u = (gx + order[n][0]) / (float) GRID;
                        float v = (gy + order[n][1]) / (float) GRID;
                        corner.set(face.centre()).fma(u * 2 - 1, face.right()).fma(v * 2 - 1, face.down());
                        alphas[n] = coverage >= 1 ? alpha : alpha * patch(corner, towards, reach, time);
                        most = Math.max(most, alphas[n]);
                    }
                    if (most <= 0.002f) {
                        continue;  // entirely outside the patch
                    }
                    any = true;
                    for (int n = 0; n < 4; n++) {
                        float u = (gx + order[n][0]) / (float) GRID;
                        float v = (gy + order[n][1]) / (float) GRID;
                        corner.set(face.centre()).fma(u * 2 - 1, face.right()).fma(v * 2 - 1, face.down()).mul(100);
                        buffer.addVertex(matrix, corner.x, corner.y, corner.z).setUv(u, v).setColor(1f, 1f, 1f, alphas[n]);
                    }
                }
            }
            if (any) {
                BufferUploader.drawWithShader(buffer.buildOrThrow());
            } else {
                buffer.build();  // nothing to draw on this face
            }
        }
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /**
     * How much of the rift sky shows in this direction: 1 inside the patch, 0 outside, with a soft,
     * ragged edge that shifts very slowly.
     */
    private static float patch(Vector3f direction, Vector3f towards, float reach, float time) {
        Vector3f d = new Vector3f(direction).normalize();
        float angle = (float) Math.toDegrees(Math.acos(Mth.clamp(d.dot(towards), -1, 1)));
        float ragged = 0.5f * Mth.sin(5.1f * d.x + 2.3f * d.y + 1.3f + time * 0.03f)
                + 0.3f * Mth.sin(9.7f * d.y - 4.1f * d.z + 0.4f - time * 0.05f)
                + 0.2f * Mth.sin(13.3f * d.z + 7.9f * d.x + 2.1f + time * 0.04f);
        float edge = reach + ragged * EDGE_RAGGEDNESS;
        float t = Mth.clamp((edge + EDGE_SOFTNESS - angle) / (2 * EDGE_SOFTNESS), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Tints distance fog towards the rift sky's violet, so far terrain blends into it. */
    @SubscribeEvent
    static void onFogColor(ViewportEvent.ComputeFogColor event) {
        // Weaker than the sky itself, since only part of the sky is covered.
        Vec3 camera = event.getCamera().getPosition();
        float alpha = inShatteredIslands() ? belowStrength(camera) * BELOW_COVERAGE : strength(camera) * COVERAGE;
        if (alpha <= 0) {
            return;
        }
        event.setRed(Mth.lerp(alpha, event.getRed(), FOG_R));
        event.setGreen(Mth.lerp(alpha, event.getGreen(), FOG_G));
        event.setBlue(Mth.lerp(alpha, event.getBlue(), FOG_B));
    }
}
