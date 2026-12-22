package com.example.shatteredislands.client.world;

import com.example.shatteredislands.client.rift.RiftSky;
import com.example.shatteredislands.world.FogFloor;
import com.example.shatteredislands.ShatteredIslands;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

/**
 * A layer of fog under the Shattered Islands that hides the void, from {@link FogFloor#TOP} down to
 * {@link FogFloor#BOTTOM} (where players are caught, see FogFloor). It is drawn as {@link #LAYERS}
 * sheets in the current fog colour, so it is golden like the distance fog (see GoldenFog) and turns
 * violet near the central rift with it. Each sheet is a grid whose opacity follows banks and wisps of noise stretched
 * out along the wind and drifting with it in gusts, upper sheets faster than lower ones; the sheets get denser going down, and the bottom one hides
 * everything. Around the central island there is none, so the rift sky below shows (see
 * {@link RiftSky}): it fades out where that sky fades in. Going down into it, the distance fog
 * closes in to {@link #DEEP_FOG_DISTANCE} blocks at the bottom. Where the static spot is (see
 * StaticSpotClient) there is none of it, and the distance fog does not close in.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class VoidFog {
    private static final float TOP = FogFloor.TOP, BOTTOM = FogFloor.BOTTOM;
    /** Number of sheets; more means smoother but costs a little more to draw. */
    private static final int LAYERS = 24;
    /** Opacity of the top sheet and of the one just above the bottom; the ones between grow towards it. */
    private static final float TOP_ALPHA = 0.015f, DEEP_ALPHA = 0.32f;
    /** How strongly the waves thin the fog out (0: even fog, 1: clear gaps between the wisps). */
    private static final float WISPS = 0.85f;
    /** How fast the fog's shapes change (the wind itself: see Wind). */
    private static final float CHURN = 0.3f;
    private static final float WIND_SPEED = Wind.SPEED;
    private static final double WIND_ANGLE = Wind.ANGLE;
    /** How far the sheets rise and fall with the fog banks (blocks), so the top is a rolling cloud sea. */
    private static final float BILLOW = 3.5f;
    /** Fog colour mixed with this cool grey-blue (share), so it stands apart from the sky. */
    private static final float TINT_R = 0.72f, TINT_G = 0.78f, TINT_B = 0.9f, TINT = 0.3f;
    /** Grid cells per side of each sheet. */
    private static final int CELLS = 48;
    /** Size (blocks) of the pieces cells on the static spot's edge are drawn in. */
    private static final float SPOT_PIECE = 1.5f;
    /** Distance fog (blocks) when the camera is at the bottom of the layer. */
    private static final float DEEP_FOG_DISTANCE = 24;

    private VoidFog() {}

    private static boolean inShatteredIslands() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.level.dimension().equals(ShatteredIslands.DIMENSION);
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || !inShatteredIslands()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        if (com.example.shatteredislands.client.depths.DepthsView.active()) {
            return;  // below it all, with a fog of its own
        }
        float strength = 1 - RiftSky.nearCentralRift(camera);
        if (strength <= 0.003f) {
            return;  // by the central island: no fog
        }
        float[] fog = RenderSystem.getShaderFogColor();
        float reach = minecraft.gameRenderer.getDepthFar() * 0.9f;
        float seconds = (minecraft.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20f;
        StaticSpotClient.update(seconds);

        // The grid stays put in the world (the waves move, not the cells), so it does not shimmer as the camera moves.
        float cell = 2 * reach / CELLS;
        double originX = Math.floor((camera.x - reach) / cell) * cell;
        double originZ = Math.floor((camera.z - reach) / cell) * cell;
        boolean spotHere = StaticSpotClient.near(originX, originZ, originX + CELLS * cell, originZ + CELLS * cell, 0);
        // Where the static spot is: worked out once for all the sheets, per cell (0: plain fog, 1: none,
        // 2: on its edge) and, for cells on its edge, how much fog is left at each corner of their pieces.
        int n = Mth.ceil(cell / SPOT_PIECE), fine = CELLS * n + 1;
        byte[] spotCells = null;
        float[] spotFog = null;
        if (spotHere) {
            spotCells = new byte[CELLS * CELLS];
            spotFog = new float[fine * fine];
            for (int gx = 0; gx < CELLS; gx++) {
                for (int gz = 0; gz < CELLS; gz++) {
                    double wx0 = originX + gx * cell, wz0 = originZ + gz * cell;
                    if (!StaticSpotClient.near(wx0, wz0, wx0 + cell, wz0 + cell, 0)) {
                        continue;
                    }
                    if (StaticSpotClient.covers(wx0, wz0, wx0 + cell, wz0 + cell)) {
                        spotCells[gx * CELLS + gz] = 1;
                        continue;
                    }
                    spotCells[gx * CELLS + gz] = 2;
                    for (int px = 0; px <= n; px++) {
                        for (int pz = 0; pz <= n; pz++) {
                            spotFog[(gx * n + px) * fine + gz * n + pz] =
                                    StaticSpotClient.fog(wx0 + cell * px / n, wz0 + cell * pz / n);
                        }
                    }
                }
            }
        }

        // Farthest sheets first, so the nearer ones blend over them.
        Integer[] order = new Integer[LAYERS];
        for (int i = 0; i < LAYERS; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> Float.compare(
                Math.abs(height(b) - (float) camera.y), Math.abs(height(a) - (float) camera.y)));

        // At this stage the game's model-view matrix already turns things with the camera, so only
        // positions relative to the camera are given here (the event's matrix would turn them twice).
        Matrix4f matrix = new Matrix4f();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (spotHere) {
            // The void under the static spot, before the sheets so that they lie over it.
            StaticSpotClient.drawVoid(camera);
        }
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float[] alphas = new float[(CELLS + 1) * (CELLS + 1)];
        float[] lifts = new float[(CELLS + 1) * (CELLS + 1)];
        float[] shades = new float[(CELLS + 1) * (CELLS + 1)];
        float fr = Mth.lerp(TINT, fog[0], TINT_R), fg = Mth.lerp(TINT, fog[1], TINT_G), fb = Mth.lerp(TINT, fog[2], TINT_B);
        for (int i : order) {
            float y = (float) (height(i) - camera.y);
            boolean floor = i == LAYERS - 1;
            float depth = (float) i / (LAYERS - 2);
            float base = (floor ? 1 : Mth.lerp(depth * depth, TOP_ALPHA, DEEP_ALPHA)) * strength;
            for (int gx = 0; gx <= CELLS; gx++) {
                for (int gz = 0; gz <= CELLS; gz++) {
                    double wx = originX + gx * cell, wz = originZ + gz * cell;
                    float alpha = base;
                    float w = wave(wx, wz, seconds, i);
                    // Thick banks bulge up and catch the light; the gaps sink and darken.
                    lifts[gx * (CELLS + 1) + gz] = (w - 0.5f) * BILLOW * (floor ? 0.4f : 1);
                    shades[gx * (CELLS + 1) + gz] = 0.72f + 0.38f * w;
                    if (!floor) {
                        alpha *= 1 - WISPS * (1 - w);
                        // Fade out towards the edge of the drawn area, so its border never shows.
                        double dx = wx - camera.x, dz = wz - camera.z;
                        float edge = (float) Mth.clamp((reach - Math.sqrt(dx * dx + dz * dz)) / (reach * 0.3), 0, 1);
                        alpha *= edge;
                    }
                    // None where the colossus' storm goes through it.
                    alpha *= com.example.shatteredislands.client.depths.StormView.fog(wx, wz);
                    alphas[gx * (CELLS + 1) + gz] = alpha;
                }
            }
            for (int gx = 0; gx < CELLS; gx++) {
                float x0 = (float) (originX + gx * cell - camera.x), x1 = x0 + cell;
                for (int gz = 0; gz < CELLS; gz++) {
                    float z0 = (float) (originZ + gz * cell - camera.z), z1 = z0 + cell;
                    float a00 = alphas[gx * (CELLS + 1) + gz], a01 = alphas[gx * (CELLS + 1) + gz + 1];
                    float a10 = alphas[(gx + 1) * (CELLS + 1) + gz], a11 = alphas[(gx + 1) * (CELLS + 1) + gz + 1];
                    if (a00 + a01 + a10 + a11 < 0.002f) {
                        continue;
                    }
                    int i00 = gx * (CELLS + 1) + gz, i01 = i00 + 1, i10 = i00 + CELLS + 1, i11 = i10 + 1;
                    byte spotCell = spotCells == null ? 0 : spotCells[gx * CELLS + gz];
                    if (spotCell == 1) {
                        continue;  // inside the static spot: no fog
                    }
                    if (spotCell == 2) {
                        // On the static spot's edge, finer than the grid: drawn in small pieces, each
                        // corner with the fog left there. Along each column, pieces all in full fog are
                        // drawn as one, and pieces all in the hole not at all, so only the edge is fine.
                        for (int px = 0; px < n; px++) {
                            int pz = 0;
                            while (pz < n) {
                                int f = (gx * n + px) * fine + gz * n + pz;
                                int kind = pieceKind(spotFog, f, fine);
                                int end = pz + 1;
                                if (kind != 2) {
                                    while (end < n && pieceKind(spotFog, f + (end - pz), fine) == kind) {
                                        end++;
                                    }
                                }
                                if (kind != 0) {
                                    int g = f + (end - pz);  // the run's far end
                                    piece(buffer, matrix, x0, z0, cell, px, pz, n, y, a00, a01, a10, a11, i00, i01, i10, i11,
                                            lifts, shades, fr, fg, fb, spotFog[f]);
                                    piece(buffer, matrix, x0, z0, cell, px, end, n, y, a00, a01, a10, a11, i00, i01, i10, i11,
                                            lifts, shades, fr, fg, fb, spotFog[g]);
                                    piece(buffer, matrix, x0, z0, cell, px + 1, end, n, y, a00, a01, a10, a11, i00, i01, i10, i11,
                                            lifts, shades, fr, fg, fb, spotFog[g + fine]);
                                    piece(buffer, matrix, x0, z0, cell, px + 1, pz, n, y, a00, a01, a10, a11, i00, i01, i10, i11,
                                            lifts, shades, fr, fg, fb, spotFog[f + fine]);
                                }
                                pz = end;
                            }
                        }
                        continue;
                    }
                    vertex(buffer, matrix, x0, y + lifts[i00], z0, fr, fg, fb, shades[i00], a00);
                    vertex(buffer, matrix, x0, y + lifts[i01], z1, fr, fg, fb, shades[i01], a01);
                    vertex(buffer, matrix, x1, y + lifts[i11], z1, fr, fg, fb, shades[i11], a11);
                    vertex(buffer, matrix, x1, y + lifts[i10], z0, fr, fg, fb, shades[i10], a10);
                }
            }
        }
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /**
     * How dense the fog is at a point of sheet {@code layer}, 0 to 1: a few overlapping waves that
     * drift with the wind and slowly change shape, different on every sheet.
     */
    private static float wave(double x, double z, float seconds, int layer) {
        // All sheets share one pattern of fog banks, each a little shifted and riding the wind at
        // its own speed (upper sheets faster), so together they look like one drifting bank with depth.
        double depth = (double) layer / (LAYERS - 1);
        double speed = WIND_SPEED * (1.4 - 0.9 * depth);
        // Gusts: the drift speeds up, slows and wavers sideways, smoothly.
        double along = speed * seconds + 9 * Math.sin(seconds * 0.11 + layer * 0.25) + layer * 4;
        double across = 6 * Math.sin(seconds * 0.047 + layer * 0.1) + layer * 1.5;
        double cos = Math.cos(WIND_ANGLE), sin = Math.sin(WIND_ANGLE);
        double a = x * cos + z * sin - along;   // along the wind
        double c = -x * sin + z * cos - across; // across it
        double churn = seconds * CHURN;
        // Banks and wisps stretched out along the wind, slowly changing shape.
        double n = 0.55 * noise(1, a / 70 + churn * 0.05, c / 22)
                + 0.3 * noise(2, a / 30 - churn * 0.08, c / 11)
                + 0.15 * noise(3, a / 12, c / 6 + churn * 0.1 + layer * 0.2);
        double t = Mth.clamp((n - 0.3) / 0.45, 0, 1);
        return (float) (t * t * (3 - 2 * t));
    }

    /** Smooth value noise from 0 to 1. */
    private static double noise(int seed, double x, double z) {
        int ix = Mth.floor(x), iz = Mth.floor(z);
        double fx = x - ix, fz = z - iz;
        double sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        double p = lattice(seed, ix, iz), q = lattice(seed, ix + 1, iz);
        double r = lattice(seed, ix, iz + 1), w = lattice(seed, ix + 1, iz + 1);
        return (p + (q - p) * sx) * (1 - sz) + (r + (w - r) * sx) * sz;
    }

    private static double lattice(int seed, int x, int z) {
        int h = seed ^ x * 0x9E3779B1 ^ z * 0x85EBCA77;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFF) / 65535.0;
    }

    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer buffer, Matrix4f matrix, float x, float y, float z,
                               float r, float g, float b, float shade, float alpha) {
        buffer.addVertex(matrix, x, y, z).setColor(Math.min(1, r * shade), Math.min(1, g * shade), Math.min(1, b * shade * 1.04f), alpha);
    }

    /**
     * A corner of a small piece of a grid cell (px, pz of n across it), its opacity, lift and
     * shade blended from the cell's corners, the opacity cut by the static spot there ({@code spotFog}).
     */
    private static void piece(com.mojang.blaze3d.vertex.VertexConsumer buffer, Matrix4f matrix, float x0, float z0, float cell,
                              int px, int pz, int n, float y, float a00, float a01, float a10, float a11,
                              int i00, int i01, int i10, int i11, float[] lifts, float[] shades,
                              float fr, float fg, float fb, float spotFog) {
        float u = (float) px / n, v = (float) pz / n;
        float alpha = Mth.lerp(u, Mth.lerp(v, a00, a01), Mth.lerp(v, a10, a11)) * spotFog;
        float lift = Mth.lerp(u, Mth.lerp(v, lifts[i00], lifts[i01]), Mth.lerp(v, lifts[i10], lifts[i11]));
        float shade = Mth.lerp(u, Mth.lerp(v, shades[i00], shades[i01]), Mth.lerp(v, shades[i10], shades[i11]));
        vertex(buffer, matrix, x0 + u * cell, y + lift, z0 + v * cell, fr, fg, fb, shade, alpha);
    }

    /** A piece on the static spot's edge: 0 if all in the hole, 1 if all in full fog, 2 if on the edge itself. */
    private static int pieceKind(float[] spotFog, int f, int fine) {
        float a = spotFog[f], b = spotFog[f + 1], c = spotFog[f + fine], d = spotFog[f + fine + 1];
        if (a <= 0 && b <= 0 && c <= 0 && d <= 0) {
            return 0;
        }
        return a >= 1 && b >= 1 && c >= 1 && d >= 1 ? 1 : 2;
    }

    /** Height of sheet {@code i}: 0 is the top one, LAYERS - 1 the bottom one. */
    private static float height(int i) {
        return TOP - (TOP - BOTTOM) * i / (LAYERS - 1);
    }

    /** Inside the layer the distance fog closes in, the deeper the closer. */
    @SubscribeEvent
    static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!inShatteredIslands() || event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        // The spot as the last frame drawn it worked out (see onRender).
        float depth = Mth.clamp((TOP - (float) camera.y) / (TOP - BOTTOM), 0, 1) * (1 - RiftSky.nearCentralRift(camera))
                * StaticSpotClient.fog(camera.x, camera.z);
        if (depth <= 0) {
            return;
        }
        float far = Math.min(event.getFarPlaneDistance(),
                Mth.lerp((float) Math.sqrt(depth), event.getFarPlaneDistance(), DEEP_FOG_DISTANCE));
        event.setFarPlaneDistance(far);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), Mth.lerp(depth, event.getNearPlaneDistance(), 0)));
        event.setCanceled(true);
    }
}
