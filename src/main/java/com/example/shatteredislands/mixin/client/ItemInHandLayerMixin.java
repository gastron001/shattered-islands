package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.client.depths.HuntView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The colossus' manipulator in the player's hand, instead of any item, while they have it (client/depths/HuntView). */
@Mixin(ItemInHandLayer.class)
abstract class ItemInHandLayerMixin<T extends LivingEntity, M extends EntityModel<T> & ArmedModel> extends RenderLayer<T, M> {
    private ItemInHandLayerMixin(RenderLayerParent<T, M> renderer) {
        super(renderer);
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void shatteredislands$manipulator(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount,
                                              float partialTick, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo info) {
        if (HuntView.inHand(entity)) {
            pose.pushPose();
            getParentModel().translateToHand(HumanoidArm.RIGHT, pose);
            // As the layer itself turns an item there.
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.translate(1 / 16f, 0.125f, -0.625f);
            HuntView.renderInHand(pose, buffers, light);
            pose.popPose();
            info.cancel();
        }
    }
}
