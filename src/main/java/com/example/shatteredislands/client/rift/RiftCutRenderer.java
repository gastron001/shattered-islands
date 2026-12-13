package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.entity.RiftCut;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * A rift cut by the Solarium Sword (entity/RiftCut): a thin, pointed slash at the slant it was
 * cut at, dark inside with glowing violet lips, and a faint glow around it. It is traced from the
 * top down like a stroke of the blade, its moving end sharp, then opens a little wider; it narrows
 * shut as it closes. Its edges shimmer.
 */
public class RiftCutRenderer extends EntityRenderer<RiftCut> {
    private static final ResourceLocation CUT = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/entity/rift_cut.png");
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/entity/rift_cut_glow.png");
    private static final int FULL_BRIGHT = 0xF000F0;
    /** Length of the slash, its widest (at the middle), and the glow around it, in blocks. */
    private static final float LENGTH = 2.3f, WIDE = 0.34f, GLOW_WIDE = 1.1f;
    private static final int SEGMENTS = 20;

    public RiftCutRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(RiftCut cut, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float drawn = cut.drawn(partialTick), width = cut.width(partialTick), closing = cut.closing(partialTick);
        if (drawn <= 0 || closing <= 0) {
            return;
        }
        float age = cut.age(partialTick);
        pose.pushPose();
        pose.translate(0, RiftCut.HEIGHT / 2, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-cut.getYRot()));
        pose.mulPose(Axis.ZP.rotation(cut.tilt()));
        draw(pose, buffers, drawn, width, closing, age);
        pose.popPose();
        super.render(cut, yaw, partialTick, pose, buffers, light);
    }

    /** A rift's slash around 0, 0, 0, along y: see {@link RiftCut#drawn}, {@link RiftCut#width} and {@link RiftCut#closing}. */
    public static void draw(PoseStack pose, MultiBufferSource buffers, float drawn, float width, float closing, float age) {
        Matrix4f m = pose.last().pose();
        float half = LENGTH / 2;
        // the glow first, wide and soft, then the cut itself (a hairline while it is traced)
        slash(m, buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW)), half * 1.15f, drawn, GLOW_WIDE * Math.max(width, 0.25f * closing),
                (int) (150 * Math.max(width, 0.3f) * closing), age, 0f);
        slash(m, buffers.getBuffer(RenderType.entityTranslucentEmissive(CUT)), half, drawn, Math.max(WIDE * width, 0.025f * closing),
                (int) (255 * Math.min(1, closing * 3)), age, 0.06f);
    }

    /**
     * A pointed lens from -half to +half along y, at most wide across at the middle, textured
     * across its width (u) and along its length (v); only the top {@code drawn} of it, coming to a
     * sharp point at its lower end while it is still being traced. Wobble: how much the edges shimmer.
     */
    private static void slash(Matrix4f m, VertexConsumer buffer, float half, float drawn, float wide, int alpha, float age, float wobble) {
        float from = 1 - drawn;  // t runs from the bottom (0) to the top (1)
        for (int i = 0; i < SEGMENTS; i++) {
            float t0 = Math.max(from, (float) i / SEGMENTS), t1 = (float) (i + 1) / SEGMENTS;
            if (t1 <= from) {
                continue;
            }
            float y0 = -half + t0 * 2 * half, y1 = -half + t1 * 2 * half;
            float w0 = shape(t0, age, wobble, i) * tip(t0, from, drawn) * wide / 2;
            float w1 = shape(t1, age, wobble, i + 1) * tip(t1, from, drawn) * wide / 2;
            vertex(buffer, m, -w0, y0, 0, t0, alpha);
            vertex(buffer, m, w0, y0, 1, t0, alpha);
            vertex(buffer, m, w1, y1, 1, t1, alpha);
            vertex(buffer, m, -w1, y1, 0, t1, alpha);
        }
    }

    /** Narrows the slash to a point at the end still being traced. */
    private static float tip(float t, float from, float drawn) {
        return drawn >= 1 ? 1 : Mth.clamp((t - from) / 0.15f, 0, 1);
    }

    /** Width at t along the slash, 0 to 1: pointed at both ends, widest a little above the middle. */
    private static float shape(float t, float age, float wobble, int i) {
        float s = Mth.sin(Mth.PI * (float) Math.pow(t, 0.9));
        float base = (float) Math.pow(Math.max(0, s), 0.8);
        return base * (1 + wobble * Mth.sin(age * 0.35f + i * 1.7f) + wobble * 0.5f * Mth.sin(age * 0.9f + i * 3.1f));
    }

    private static void vertex(VertexConsumer buffer, Matrix4f m, float x, float y, float u, float v, int alpha) {
        buffer.addVertex(m, x, y, 0).setColor(255, 255, 255, alpha).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT).setNormal(0, 0, 1);
    }

    @Override
    public ResourceLocation getTextureLocation(RiftCut cut) {
        return CUT;
    }
}
