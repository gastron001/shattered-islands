package com.example.shatteredislands.client.sunstone;

import com.example.shatteredislands.world.MagicStream;
import com.example.shatteredislands.sunstone.SunstoneFocusBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Draws a magic link: a glowing golden ribbon along {@link MagicStream}'s swaying curve, always
 * turned towards the viewer, with a bright core and a faint wide glow, pulsing as light runs
 * along it. Sparks are added by the block entity itself.
 */
public class SunstoneFocusRenderer implements BlockEntityRenderer<SunstoneFocusBlockEntity> {
    public static final int SEGMENTS = 64;
    private static final float CORE_WIDTH = 0.14f, GLOW_WIDTH = 0.55f;

    public SunstoneFocusRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SunstoneFocusBlockEntity focus, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        if (!focus.linked() || focus.getLevel() == null) {
            return;
        }
        float time = focus.getLevel().getGameTime() + partialTick;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 origin = Vec3.atLowerCornerOf(focus.getBlockPos());
        Vec3[] points = new Vec3[SEGMENTS + 1];
        for (int i = 0; i <= SEGMENTS; i++) {
            points[i] = MagicStream.point(focus, (double) i / SEGMENTS, time);
        }
        draw(buffers.getBuffer(RenderType.lightning()), pose.last().pose(), points, origin, camera, time);
    }

    /** The stream along these points, drawn relative to origin: its glow, then its core. Also used by MagicLinksClient. */
    public static void draw(VertexConsumer buffer, Matrix4f matrix, Vec3[] points, Vec3 origin, Vec3 camera, float time) {
        ribbon(buffer, matrix, points, origin, camera, GLOW_WIDTH, 0.10f, time, 0.6f);
        ribbon(buffer, matrix, points, origin, camera, CORE_WIDTH, 0.55f, time, 1.0f);
    }

    private static void ribbon(VertexConsumer buffer, Matrix4f matrix, Vec3[] points, Vec3 origin, Vec3 camera,
                               float width, float alpha, float time, float whiteness) {
        Vec3[] left = new Vec3[points.length], right = new Vec3[points.length];
        float[] alphas = new float[points.length];
        for (int i = 0; i < points.length; i++) {
            Vec3 tangent = points[Math.min(points.length - 1, i + 1)].subtract(points[Math.max(0, i - 1)]);
            Vec3 toCamera = camera.subtract(points[i]);
            Vec3 side = tangent.cross(toCamera);
            side = side.lengthSqr() < 1e-8 ? new Vec3(0, width / 2, 0) : side.normalize().scale(width / 2);
            double t = (double) i / (points.length - 1);
            // Thinner at the ends; light pulses running along it.
            double taper = Math.min(1, Math.min(t, 1 - t) * 6 + 0.25);
            left[i] = points[i].add(side.scale(taper)).subtract(origin);
            right[i] = points[i].subtract(side.scale(taper)).subtract(origin);
            double pulse = 0.65 + 0.35 * Math.sin(t * 18 - time * 0.25);
            alphas[i] = (float) (alpha * pulse * taper);
        }
        float r = 1.0f, g = 0.72f + 0.2f * whiteness, b = 0.28f + 0.4f * whiteness;
        for (int i = 0; i < points.length - 1; i++) {
            vertex(buffer, matrix, left[i], r, g, b, alphas[i]);
            vertex(buffer, matrix, right[i], r, g, b, alphas[i]);
            vertex(buffer, matrix, right[i + 1], r, g, b, alphas[i + 1]);
            vertex(buffer, matrix, left[i + 1], r, g, b, alphas[i + 1]);
            // And the back, in case faces turned away are skipped.
            vertex(buffer, matrix, left[i + 1], r, g, b, alphas[i + 1]);
            vertex(buffer, matrix, right[i + 1], r, g, b, alphas[i + 1]);
            vertex(buffer, matrix, right[i], r, g, b, alphas[i]);
            vertex(buffer, matrix, left[i], r, g, b, alphas[i]);
        }
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, Vec3 p, float r, float g, float b, float a) {
        buffer.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a);
    }

    @Override
    public boolean shouldRenderOffScreen(SunstoneFocusBlockEntity focus) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }

    @Override
    public AABB getRenderBoundingBox(SunstoneFocusBlockEntity focus) {
        AABB box = new AABB(focus.getBlockPos()).minmax(new AABB(focus.getBlockPos().offset(focus.target())));
        return box.inflate(Math.max(4, Math.sqrt(focus.target().distSqr(net.minecraft.core.BlockPos.ZERO)) * 0.35));
    }
}
