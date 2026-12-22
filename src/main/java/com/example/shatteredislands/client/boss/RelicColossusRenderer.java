package com.example.shatteredislands.client.boss;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.depths.ColossusFightView;
import com.example.shatteredislands.client.depths.DepthsView;
import com.example.shatteredislands.entity.RelicColossus;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;

/** Draws the Relic Colossus, with its eye and the lines of light in its plates glowing in the dark. */
public class RelicColossusRenderer extends MobRenderer<RelicColossus, RelicColossusModel> {
    private static final ResourceLocation TEXTURE = texture("relic_colossus");
    public static final RenderType GLOW = RenderType.eyes(texture("relic_colossus_glow"));

    private boolean eyeOnly, lightsOnly;

    public RelicColossusRenderer(EntityRendererProvider.Context context) {
        super(context, new RelicColossusModel(context.bakeLayer(RelicColossusModel.LAYER)), 8);
        addLayer(new EyesLayer<>(this) {
            @Override
            public RenderType renderType() {
                return GLOW;
            }

            @Override
            public void render(PoseStack pose, MultiBufferSource buffers, int light, RelicColossus colossus, float limbSwing,
                               float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
                if (eyeOnly || lightsOnly) {
                    return;
                }
                // In its cave the eye is drawn after the dark (see DepthsView).
                getParentModel().showEye(!DepthsView.active());
                super.render(pose, buffers, light, colossus, limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch);
                getParentModel().showEye(true);
            }
        });
    }

    @Override
    public boolean shouldRender(RelicColossus colossus, Frustum frustum, double x, double y, double z) {
        return !colossus.isHidden() && !ColossusFightView.draws(colossus) && super.shouldRender(colossus, frustum, x, y, z);
    }

    @Override
    protected RenderType getRenderType(RelicColossus colossus, boolean visible, boolean translucent, boolean glowing) {
        return eyeOnly || lightsOnly ? GLOW : super.getRenderType(colossus, visible, translucent, glowing);
    }

    /** Draws only the eye's glow, its lids {@code open} from 0 to 1. */
    public void renderEye(RelicColossus colossus, float partialTick, PoseStack pose, MultiBufferSource buffers, float open) {
        eyeOnly = true;
        model.setEyeOnly(open);
        try {
            render(colossus, colossus.getViewYRot(partialTick), partialTick, pose, buffers, LightTexture.FULL_BRIGHT);
        } finally {
            eyeOnly = false;
            model.setEyeOnly(-1);
        }
    }

    /** Draws only what glows on it, the eye and the lines of light in its plates, in that shade (0xFFRRGGBB: white as they are, black none). */
    public void renderLights(RelicColossus colossus, float partialTick, PoseStack pose, MultiBufferSource buffers, int shade) {
        lightsOnly = true;
        model.setShade(shade);
        try {
            render(colossus, colossus.getViewYRot(partialTick), partialTick, pose, buffers, LightTexture.FULL_BRIGHT);
        } finally {
            lightsOnly = false;
            model.setShade(-1);
        }
    }

    /** Draws only the claw it has lost, lying where it fell (the pose stack turned as it lies). */
    public void renderManipulator(RelicColossus colossus, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        model.setManipulatorOnly(true);
        try {
            renderPart(colossus, partialTick, pose, buffers, light);
        } finally {
            model.setManipulatorOnly(false);
        }
    }

    /** Draws only a part of what is left of it in the storm, its ball's middle where the pose stack is; {@code out}: how far the rams are (blocks). */
    public void renderHusk(RelicColossus colossus, RelicColossusModel.Husk part, float out, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        model.setHusk(part, out);
        try {
            renderPart(colossus, partialTick, pose, buffers, light);
        } finally {
            model.setHusk(null, 4);
        }
    }

    private void renderPart(RelicColossus colossus, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float body = colossus.yBodyRot, bodyBefore = colossus.yBodyRotO;
        colossus.yBodyRot = colossus.yBodyRotO = 0;
        try {
            render(colossus, 0, partialTick, pose, buffers, light);
        } finally {
            colossus.yBodyRot = body;
            colossus.yBodyRotO = bodyBefore;
        }
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/entity/" + name + ".png");
    }

    @Override
    public ResourceLocation getTextureLocation(RelicColossus colossus) {
        return TEXTURE;
    }
}
