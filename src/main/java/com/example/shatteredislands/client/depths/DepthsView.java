package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.boss.RelicColossusRenderer;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.DepthsShape;
import com.example.shatteredislands.world.depths.Descent;
import com.example.shatteredislands.world.depths.DescentPayloads;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * How the Depths look (see world/depths/Descent): an ashen fog that hides the city a few streets off, and
 * closes in on whoever goes near the bounds; a gloom that is the same at every hour; the light of the
 * opening high above where one landed; and the dark in the cave ({@link #SHEETS} black sheets across it,
 * seen from outside), through which only the colossus' eye shines.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class DepthsView {
    /** How far one sees, in blocks, and how far at the bounds. */
    static final float SIGHT = 66, SIGHT_AT_BOUNDS = 20;
    /** The fog's colour. */
    private static final float R = 0.27f, G = 0.225f, B = 0.195f;
    /** The sheets of dark: how many, how far apart, how dark each. */
    private static final int SHEETS = 9;
    private static final float SHEET_STEP = 2.4f, SHEET_ALPHA = 0.36f;
    /** The light of the opening: its height over the ground, and its radius. */
    private static final float LIGHT_HEIGHT = 96, LIGHT_RADIUS = 46;
    private static final int SEGMENTS = 48;

    /** The player's own arena, if they are in one: the block their feet landed in. */
    private static BlockPos middle;
    /** Sight the cutscene asks for; below 0, none. */
    private static float sight = -1;
    /** How far open the colossus' eye is, and was a tick ago, and whether it is opening. */
    private static float eye = 1, eyeBefore = 1;
    private static boolean opening;

    private DepthsView() {}

    /** From the server: the player is in this arena now, or in none. */
    public static void arena(DescentPayloads.Arena payload) {
        middle = payload.middle().orElse(null);
        if (middle == null) {
            DescentCutscene.stop();
        } else if (payload.landing()) {
            DescentCutscene.land(middle);
        }
    }

    /** Whether the camera is in the Depths. */
    public static boolean active() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && Descent.inDepths(minecraft.level, minecraft.gameRenderer.getMainCamera().getPosition().y);
    }

    /** Whether something at height {@code y} is down in the Depths while the camera is above them, with the fog between. */
    public static boolean hidden(double cameraY, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && Descent.inDepths(minecraft.level, y) && !Descent.inDepths(minecraft.level, cameraY);
    }

    /** Whether the player is falling to or is in an arena, where the bottom of the fog does not catch them. */
    public static boolean descending() {
        return middle != null || DescentCutscene.active();
    }

    static void setSight(float blocks) {
        sight = blocks;
    }

    static void setEye(float open) {
        eye = eyeBefore = open;
        opening = false;
    }

    static void startEye() {
        opening = true;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        eyeBefore = eye;
        if (opening) {
            // Slowly at first, then wide.
            eye = Math.min(1, eye + 0.012f + eye * 0.16f);
            opening = eye < 1;
        }
    }

    /** Holds the player inside the bounds, gently: pushed back the harder the further out. */
    @SubscribeEvent
    static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre event) {
        if (middle == null || DescentCutscene.active() || !(event.getEntity() instanceof LocalPlayer player)
                || player != Minecraft.getInstance().player || player.isSpectator() || !Descent.inDepths(player.level(), player.getY())) {
            return;
        }
        double dx = player.getX() - middle.getX() - 0.5, dz = player.getZ() - middle.getZ() - 0.5;
        double past = DepthsShape.fromMiddle(dx, dz) - DepthsShape.BOUND;
        Vec3 push = Vec3.ZERO;
        if (past > 0) {
            Vec3 in = new Vec3(-dx, 0, Mth.clamp(dz, DepthsShape.LAIR_Z, 0) - dz).normalize();
            push = in.scale(Math.min(0.5, 0.1 + past * 0.12));
        }
        double high = player.getY() - (middle.getY() + 76);
        if (high > 0) {
            push = push.add(0, -Math.min(0.5, 0.1 + high * 0.1), 0);
        }
        if (push != Vec3.ZERO) {
            player.setDeltaMovement(player.getDeltaMovement().add(push));
        }
    }

    // ---- Fog and light ----

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onFogColour(ViewportEvent.ComputeFogColor event) {
        if (active() && event.getCamera().getFluidInCamera() == FogType.NONE) {
            event.setRed(R);
            event.setGreen(G);
            event.setBlue(B);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onFog(ViewportEvent.RenderFog event) {
        if (!active() || event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        float far = sightAt(event.getCamera().getPosition());
        event.setNearPlaneDistance(Math.min(3, far * 0.1f));
        event.setFarPlaneDistance(far);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    private static float sightAt(Vec3 camera) {
        if (sight >= 0) {
            return sight;
        }
        if (middle == null) {
            return SIGHT;
        }
        double out = DepthsShape.fromMiddle(camera.x - middle.getX() - 0.5, camera.z - middle.getZ() - 0.5);
        float t = (float) Mth.clamp((out - DepthsShape.PLAZA) / (DepthsShape.BOUND - DepthsShape.PLAZA), 0, 1);
        return Mth.lerp(t * t * (3 - 2 * t), SIGHT, SIGHT_AT_BOUNDS);
    }

    /** The light down here for a block light and a sky light of 0 to 15: dim, ashen, whatever the hour; fires glow. */
    public static void light(int block, int sky, Vector3f colour) {
        // Half the light of the open sky is as good as all of it, or the small island would shade the landing.
        float s = brightness(Math.min(15, sky * 2)), b = brightness(block);
        colour.set(0.10f + 0.42f * s + 1.15f * b, 0.095f + 0.385f * s + 0.78f * b, 0.10f + 0.365f * s + 0.42f * b);
        colour.set(Math.min(1, colour.x), Math.min(1, colour.y), Math.min(1, colour.z));
    }

    private static float brightness(int level) {
        float f = level / 15f;
        return f / (4 - 3 * f);
    }

    // ---- The opening above, the dark in the cave, the eye ----

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || middle == null || !active()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float x = (float) (middle.getX() + 0.5 - camera.x), y = (float) (middle.getY() - camera.y), z = (float) (middle.getZ() + 0.5 - camera.z);
        // The model-view matrix already turns things with the camera at this stage (as in VoidFog).
        Matrix4f matrix = new Matrix4f();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        opening(matrix, x, y, z);
        RenderSystem.defaultBlendFunc();
        dark(matrix, x, y, z);

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        eyes(event, camera, partial);
    }

    /** The hole in the fog far above, golden, and a faint shaft of its light. */
    private static void opening(Matrix4f matrix, float x, float y, float z) {
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float top = y + LIGHT_HEIGHT;
        float[] radii = {0, LIGHT_RADIUS * 0.45f, LIGHT_RADIUS * 0.75f, LIGHT_RADIUS}, alphas = {0.62f, 0.5f, 0.2f, 0};
        for (int i = 0; i < SEGMENTS; i++) {
            float a0 = i * Mth.TWO_PI / SEGMENTS, a1 = (i + 1) * Mth.TWO_PI / SEGMENTS;
            for (int ring = 0; ring < 3; ring++) {
                quad(buffer, matrix,
                        x + Mth.cos(a0) * ragged(a0) * radii[ring], top, z + Mth.sin(a0) * ragged(a0) * radii[ring], alphas[ring],
                        x + Mth.cos(a1) * ragged(a1) * radii[ring], top, z + Mth.sin(a1) * ragged(a1) * radii[ring], alphas[ring],
                        x + Mth.cos(a1) * ragged(a1) * radii[ring + 1], top, z + Mth.sin(a1) * ragged(a1) * radii[ring + 1], alphas[ring + 1],
                        x + Mth.cos(a0) * ragged(a0) * radii[ring + 1], top, z + Mth.sin(a0) * ragged(a0) * radii[ring + 1], alphas[ring + 1]);
            }
            // The shaft: three sleeves of light, one in another.
            for (float wide : new float[] {5, 9, 13}) {
                float up = wide * 2.2f;
                quad(buffer, matrix, x + Mth.cos(a0) * wide, y, z + Mth.sin(a0) * wide, 0.012f,
                        x + Mth.cos(a1) * wide, y, z + Mth.sin(a1) * wide, 0.012f,
                        x + Mth.cos(a1) * up, top, z + Mth.sin(a1) * up, 0.075f,
                        x + Mth.cos(a0) * up, top, z + Mth.sin(a0) * up, 0.075f);
            }
        }
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static float ragged(float angle) {
        return 1 + 0.07f * Mth.sin(angle * 3 + 0.6f) + 0.05f * Mth.sin(angle * 7 + 2) + 0.03f * Mth.sin(angle * 12);
    }

    private static void quad(BufferBuilder buffer, Matrix4f matrix, float x0, float y0, float z0, float a0, float x1, float y1, float z1, float a1,
                             float x2, float y2, float z2, float a2, float x3, float y3, float z3, float a3) {
        float r = 1, g = 0.82f, b = 0.5f;
        buffer.addVertex(matrix, x0, y0, z0).setColor(r, g, b, a0);
        buffer.addVertex(matrix, x1, y1, z1).setColor(r, g, b, a1);
        buffer.addVertex(matrix, x2, y2, z2).setColor(r, g, b, a2);
        buffer.addVertex(matrix, x0, y0, z0).setColor(r, g, b, a0);
        buffer.addVertex(matrix, x2, y2, z2).setColor(r, g, b, a2);
        buffer.addVertex(matrix, x3, y3, z3).setColor(r, g, b, a3);
    }

    /** The dark in the cave, deepest sheet first; those the camera has gone past are not drawn. */
    private static void dark(Matrix4f matrix, float x, float y, float z) {
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float wide = 36, high = 50;
        for (int i = SHEETS - 1; i >= 0; i--) {
            float at = z + DepthsShape.MOUTH_Z - 3 - i * SHEET_STEP;
            if (at >= 0) {
                continue;
            }
            // Thinning out as the camera comes up to it; and a little lost in the fog from afar.
            float near = Mth.clamp(-at / 6, 0, 1), haze = 1 - 0.45f * Mth.clamp(-at / SIGHT, 0, 1);
            float alpha = SHEET_ALPHA * near * (sight >= SIGHT ? Mth.lerp(Mth.clamp((sight - SIGHT) / 40, 0, 1), haze, 1) : haze);
            buffer.addVertex(matrix, x - wide, y, at).setColor(0.012f, 0.01f, 0.014f, alpha);
            buffer.addVertex(matrix, x + wide, y, at).setColor(0.012f, 0.01f, 0.014f, alpha);
            buffer.addVertex(matrix, x + wide, y + high, at).setColor(0.012f, 0.01f, 0.014f, alpha);
            buffer.addVertex(matrix, x - wide, y + high, at).setColor(0.012f, 0.01f, 0.014f, alpha);
        }
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    /** The colossus' eye, over the dark. */
    private static void eyes(RenderLevelStageEvent event, Vec3 camera, float partial) {
        float open = Mth.lerp(partial, eyeBefore, eye);
        if (open <= 0.01f) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        for (RelicColossus colossus : minecraft.level.getEntitiesOfClass(RelicColossus.class,
                new net.minecraft.world.phys.AABB(middle).inflate(130))) {
            if (minecraft.getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer) {
                PoseStack pose = new PoseStack();
                pose.translate(Mth.lerp(partial, colossus.xOld, colossus.getX()) - camera.x,
                        Mth.lerp(partial, colossus.yOld, colossus.getY()) - camera.y,
                        Mth.lerp(partial, colossus.zOld, colossus.getZ()) - camera.z);
                renderer.renderEye(colossus, partial, pose, buffers, colossus.isHidden() ? open : 1);
            }
        }
        buffers.endBatch(RelicColossusRenderer.GLOW);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        middle = null;
        sight = -1;
        setEye(1);
    }
}
