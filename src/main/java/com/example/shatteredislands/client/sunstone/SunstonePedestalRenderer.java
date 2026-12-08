package com.example.shatteredislands.client.sunstone;

import com.example.shatteredislands.sunstone.SunstonePedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** The item on a sunstone pedestal: floating over its top, slowly turning and bobbing, brightening as it charges. */
public class SunstonePedestalRenderer implements BlockEntityRenderer<SunstonePedestalBlockEntity> {
    public SunstonePedestalRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SunstonePedestalBlockEntity pedestal, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        ItemStack held = pedestal.held();
        if (held.isEmpty() || pedestal.getLevel() == null) {
            return;
        }
        float time = pedestal.getLevel().getGameTime() + partialTick;
        pose.pushPose();
        pose.translate(0.5, 1.15 + Mth.sin(time * 0.06f) * 0.04, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time * 1.5f));
        pose.scale(0.75f, 0.75f, 0.75f);
        int block = Math.max(LightTexture.block(light), (int) (pedestal.charge() * 15));
        Minecraft.getInstance().getItemRenderer().renderStatic(held, ItemDisplayContext.GROUND,
                LightTexture.pack(block, LightTexture.sky(light)), overlay, pose, buffers, pedestal.getLevel(), 0);
        pose.popPose();
    }
}
