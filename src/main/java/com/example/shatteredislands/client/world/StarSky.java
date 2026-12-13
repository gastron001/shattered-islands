package com.example.shatteredislands.client.world;

import com.example.shatteredislands.ShatteredIslands;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.Random;

/**
 * The Shattered Islands' sky, high up and close to the stars. {@link #renderSky} stands in for
 * vanilla's sky (it is called by the dimension's effects, see ClientSetup): the sky colour, the
 * sunrise glow and the dark below the horizon as vanilla draws them, but not vanilla's sun, moon and
 * stars. Nothing of vanilla's sky code is changed, so mods that change it do not clash with this.
 * Over it, at {@link RenderLevelStageEvent.Stage#AFTER_SKY}:
 * <ul>
 *   <li>By day a dark blue veil over the whole sky ({@link #DAY_DARKEN}), deeper towards the top
 *       ({@link #ZENITH_DARKEN}), so the fog below stands out against it.</li>
 *   <li>At night a sky box of its own (textures/environment/star_sky_*.png, made by
 *       tools/make_star_sky.py): deep navy with a band of glowing blue nebula and crowds of stars,
 *       fading in at dusk.</li>
 *   <li>Over it, {@link #STARS} twinkling stars; by day the brightest of them still show faintly.</li>
 *   <li>The sun and moon: the islands' own, bigger than vanilla's and cracked by the rift's magic,
 *       drawn on top so the veil and the night sky do not hide them (vanilla's are not drawn
 *       here, see {@link #renderSky}).</li>
 * </ul>
 * The night sky and the stars turn with the time of day like the vanilla stars. Rain hides them.
 * Near the central rift the rift sky is drawn over all of it (see RiftSky).
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class StarSky {
    private static final int STARS = 900;
    /** Share of the twinkling stars that crowd into the nebula band, and how wide it is (radians). */
    private static final double BAND_SHARE = 0.4, BAND_WIDTH = 0.2;
    /** The band's tilt: the direction its great circle goes around. Must match tools/make_star_sky.py. */
    private static final Vector3f BAND_NORMAL = new Vector3f(0.35f, 0.55f, 0.76f).normalize();
    /** How much the brightest stars still show by day (0 to 1). */
    private static final float DAY_STARS = 0.35f;
    /** By day: how dark the whole sky gets, and how much darker still at the top (0 to 1), and the colour. */
    private static final float DAY_DARKEN = 0.3f, ZENITH_DARKEN = 0.38f;
    private static final float VEIL_R = 0.02f, VEIL_G = 0.05f, VEIL_B = 0.18f;
    private static final float DISTANCE = 100;

    /** The islands' own sun and moon (tools/make_sun_moon.py): cracked by the rift; vanilla's are not drawn here. */
    private static final ResourceLocation SUN = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/environment/sun.png");
    private static final ResourceLocation MOON = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/environment/moon_phases.png");
    /** Half-widths of the sun and moon (vanilla: 30 and 20). */
    private static final float SUN_SIZE = 42, MOON_SIZE = 28;

    /** One face of the night sky box: texture, centre direction, image-right direction, image-down direction. */
    private record Face(ResourceLocation texture, Vector3f centre, Vector3f right, Vector3f down) {}

    // Must match FACES in tools/make_star_sky.py.
    private static final List<Face> FACES = List.of(
            face("north", 0, 0, -1, 1, 0, 0, 0, -1, 0),
            face("south", 0, 0, 1, -1, 0, 0, 0, -1, 0),
            face("east", 1, 0, 0, 0, 0, 1, 0, -1, 0),
            face("west", -1, 0, 0, 0, 0, -1, 0, -1, 0),
            face("up", 0, 1, 0, -1, 0, 0, 0, 0, 1),
            face("down", 0, -1, 0, 1, 0, 0, 0, 0, 1));

    private record Star(Vector3f dir, float size, float brightness, float r, float g, float b, float phase, float speed) {}

    private static Star[] stars;

    private StarSky() {}

    private static Face face(String name, float cx, float cy, float cz, float rx, float ry, float rz,
                             float dx, float dy, float dz) {
        return new Face(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/environment/star_sky_" + name + ".png"),
                new Vector3f(cx, cy, cz), new Vector3f(rx, ry, rz), new Vector3f(dx, dy, dz));
    }

    private static void build() {
        Random random = new Random(0x5EA7F1E1DL);
        Vector3f u = new Vector3f(BAND_NORMAL).cross(0, 1, 0).normalize();
        Vector3f v = new Vector3f(BAND_NORMAL).cross(u).normalize();
        stars = new Star[STARS];
        for (int i = 0; i < STARS; i++) {
            Vector3f dir;
            if (random.nextDouble() < BAND_SHARE) {
                double angle = random.nextDouble() * Math.PI * 2;
                double off = random.nextGaussian() * BAND_WIDTH;
                dir = new Vector3f(u).mul((float) Math.cos(angle)).add(new Vector3f(v).mul((float) Math.sin(angle)))
                        .mul((float) Math.cos(off)).add(new Vector3f(BAND_NORMAL).mul((float) Math.sin(off))).normalize();
            } else {
                dir = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize();
            }
            float brightness = (float) Math.pow(random.nextDouble(), 2.5);
            float size = 0.12f + 0.32f * brightness + random.nextFloat() * 0.05f;
            boolean blue = random.nextFloat() < 0.35f;
            stars[i] = new Star(dir, size, 0.4f + 0.6f * brightness, blue ? 0.72f : 1, blue ? 0.85f : 1, 1,
                    random.nextFloat() * 6.28f, 0.6f + random.nextFloat() * 2.2f);
        }
    }

    /**
     * Vanilla's sky (LevelRenderer.renderSky, sky type NORMAL) without its sun, moon and stars: the
     * sky colour, the sunrise glow and, below the horizon, the dark. Always returns true: vanilla's
     * sky is not drawn in the Shattered Islands.
     */
    public static boolean renderSky(ClientLevel level, float partialTick, Matrix4f frustumMatrix, Camera camera,
                                    Matrix4f projectionMatrix, boolean isFoggy, Runnable skyFogSetup) {
        skyFogSetup.run();
        FogType fog = camera.getFluidInCamera();
        if (isFoggy || fog == FogType.POWDER_SNOW || fog == FogType.LAVA
                || camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            return true;
        }
        Matrix4f view = new Matrix4f(frustumMatrix);
        Tesselator tesselator = Tesselator.getInstance();
        FogRenderer.levelFogColor();
        RenderSystem.depthMask(false);

        // The sky colour, on a disc above.
        Vec3 colour = level.getSkyColor(camera.getPosition(), partialTick);
        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor((float) colour.x, (float) colour.y, (float) colour.z, 1);
        BufferUploader.drawWithShader(skyDisc(tesselator, view, 16));

        // The sunrise and sunset glow.
        RenderSystem.enableBlend();
        float[] sunrise = level.effects().getSunriseColor(level.getTimeOfDay(partialTick), partialTick);
        if (sunrise != null) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            Matrix4f glow = new Matrix4f(view)
                    .rotate(Axis.XP.rotationDegrees(90))
                    .rotate(Axis.ZP.rotationDegrees(Mth.sin(level.getSunAngle(partialTick)) < 0 ? 180 : 0))
                    .rotate(Axis.ZP.rotationDegrees(90));
            BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
            buffer.addVertex(glow, 0, 100, 0).setColor(sunrise[0], sunrise[1], sunrise[2], sunrise[3]);
            for (int i = 0; i <= 16; i++) {
                float angle = i * Mth.TWO_PI / 16;
                float sin = Mth.sin(angle), cos = Mth.cos(angle);
                buffer.addVertex(glow, sin * 120, cos * 120, -cos * 40 * sunrise[3])
                        .setColor(sunrise[0], sunrise[1], sunrise[2], 0f);
            }
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        }
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();

        // Below the horizon height, the dark.
        if (camera.getPosition().y - level.getLevelData().getHorizonHeight(level) < 0) {
            RenderSystem.setShader(GameRenderer::getPositionShader);
            RenderSystem.setShaderColor(0, 0, 0, 1);
            BufferUploader.drawWithShader(skyDisc(tesselator, new Matrix4f(view).translate(0, 12, 0), -16));
        }

        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.depthMask(true);
        return true;
    }

    /** Vanilla's sky disc (LevelRenderer.buildSkyDisc): a flat fan 512 blocks around, at height {@code y}. */
    private static com.mojang.blaze3d.vertex.MeshData skyDisc(Tesselator tesselator, Matrix4f matrix, float y) {
        float edge = Math.signum(y) * 512;
        BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
        buffer.addVertex(matrix, 0, y, 0);
        for (int i = -180; i <= 180; i += 45) {
            float angle = i * Mth.DEG_TO_RAD;
            buffer.addVertex(matrix, edge * Mth.cos(angle), y, 512 * Mth.sin(angle));
        }
        return buffer.buildOrThrow();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().equals(ShatteredIslands.DIMENSION) || com.example.shatteredislands.client.depths.DepthsView.active()
                || event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        if (stars == null) {
            build();
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float clear = 1 - level.getRainLevel(partialTick);
        // Vanilla star brightness goes from 0 by day to 0.5 at night.
        float night = Mth.clamp(level.getStarBrightness(partialTick) * 2, 0, 1);
        float seconds = (level.getGameTime() + partialTick) / 20f;

        Matrix4f view = new Matrix4f(event.getModelViewMatrix());
        Matrix4f turning = new Matrix4f(view)
                .rotate(Axis.YP.rotationDegrees(-90))
                .rotate(Axis.XP.rotationDegrees(level.getTimeOfDay(partialTick) * 360));
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        Tesselator tesselator = Tesselator.getInstance();

        // The day veil (it stays put; the stars turn).
        float day = 1 - night;
        if (day > 0.003f) {
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            int rings = 20, around = 32;
            for (int ring = 0; ring < rings; ring++) {
                double e0 = -Math.PI / 2 + Math.PI * ring / rings, e1 = -Math.PI / 2 + Math.PI * (ring + 1) / rings;
                float a0 = day * veil(e0), a1 = day * veil(e1);
                for (int k = 0; k < around; k++) {
                    double h0 = Math.PI * 2 * k / around, h1 = Math.PI * 2 * (k + 1) / around;
                    dome(buffer, view, e0, h0, a0);
                    dome(buffer, view, e1, h0, a1);
                    dome(buffer, view, e1, h1, a1);
                    dome(buffer, view, e0, h1, a0);
                }
            }
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        }

        // The night sky box, fading in at dusk.
        float nightSky = night * clear;
        if (nightSky > 0.003f) {
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            for (Face face : FACES) {
                RenderSystem.setShaderTexture(0, face.texture());
                BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                int[][] order = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
                Vector3f corner = new Vector3f();
                for (int[] o : order) {
                    corner.set(face.centre()).fma(o[0] * 2 - 1, face.right()).fma(o[1] * 2 - 1, face.down()).mul(DISTANCE);
                    buffer.addVertex(turning, corner.x, corner.y, corner.z).setUv(o[0], o[1]).setColor(1f, 1f, 1f, nightSky);
                }
                BufferUploader.drawWithShader(buffer.buildOrThrow());
            }
        }

        // The sun and moon, as vanilla draws them, back on top.
        float sunAlpha = clear;
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, SUN);
        BufferBuilder sun = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float s = SUN_SIZE;
        sun.addVertex(turning, -s, 100, -s).setUv(0, 0).setColor(1f, 1f, 1f, sunAlpha);
        sun.addVertex(turning, s, 100, -s).setUv(1, 0).setColor(1f, 1f, 1f, sunAlpha);
        sun.addVertex(turning, s, 100, s).setUv(1, 1).setColor(1f, 1f, 1f, sunAlpha);
        sun.addVertex(turning, -s, 100, s).setUv(0, 1).setColor(1f, 1f, 1f, sunAlpha);
        BufferUploader.drawWithShader(sun.buildOrThrow());
        RenderSystem.setShaderTexture(0, MOON);
        int phase = level.getMoonPhase();
        int column = phase % 4, row = phase / 4 % 2;
        float u0 = column / 4f, v0 = row / 2f, u1 = (column + 1) / 4f, v1 = (row + 1) / 2f;
        BufferBuilder moon = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float m = MOON_SIZE;
        moon.addVertex(turning, -m, -100, m).setUv(u1, v1).setColor(1f, 1f, 1f, sunAlpha);
        moon.addVertex(turning, m, -100, m).setUv(u0, v1).setColor(1f, 1f, 1f, sunAlpha);
        moon.addVertex(turning, m, -100, -m).setUv(u0, v0).setColor(1f, 1f, 1f, sunAlpha);
        moon.addVertex(turning, -m, -100, -m).setUv(u1, v0).setColor(1f, 1f, 1f, sunAlpha);
        BufferUploader.drawWithShader(moon.buildOrThrow());

        // The twinkling stars.
        float dayShow = day * DAY_STARS * clear;
        if (nightSky + dayShow > 0.003f) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (Star star : stars) {
                float twinkle = 0.65f + 0.35f * Mth.sin(seconds * star.speed() + star.phase());
                float bright = star.brightness();
                float a = bright * twinkle * (nightSky + dayShow * bright * bright);
                if (a >= 0.01f) {
                    quad(buffer, turning, star.dir(), star.size(), star.r(), star.g(), star.b(), Math.min(1, a));
                }
            }
            var mesh = buffer.build();  // null when nothing was added
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        }

        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** The day veil's strength at this elevation: the whole sky, more towards the top. */
    private static float veil(double elevation) {
        float s = (float) Math.sin(elevation);
        float t = Mth.clamp((s - 0.15f) / 0.85f, 0, 1);
        return DAY_DARKEN + ZENITH_DARKEN * t * t * (3 - 2 * t);
    }

    private static void dome(BufferBuilder buffer, Matrix4f matrix, double elevation, double heading, float alpha) {
        float c = (float) Math.cos(elevation);
        buffer.addVertex(matrix, (float) (Math.cos(heading) * c * DISTANCE), (float) (Math.sin(elevation) * DISTANCE),
                (float) (Math.sin(heading) * c * DISTANCE)).setColor(VEIL_R, VEIL_G, VEIL_B, alpha);
    }

    /** A square facing the centre, at {@code dir}, {@code size} blocks across at {@link #DISTANCE}. */
    private static void quad(BufferBuilder buffer, Matrix4f matrix, Vector3f dir, float size, float r, float g, float b, float a) {
        Vector3f side = Math.abs(dir.y) > 0.99f ? new Vector3f(1, 0, 0) : new Vector3f(dir).cross(0, 1, 0).normalize();
        Vector3f up = new Vector3f(dir).cross(side).normalize();
        Vector3f centre = new Vector3f(dir).mul(DISTANCE);
        float h = size / 2;
        float[][] corners = {{-h, -h}, {-h, h}, {h, h}, {h, -h}};
        for (float[] c : corners) {
            buffer.addVertex(matrix, centre.x + side.x * c[0] + up.x * c[1], centre.y + side.y * c[0] + up.y * c[1],
                    centre.z + side.z * c[0] + up.z * c[1]).setColor(r, g, b, a);
        }
    }
}
