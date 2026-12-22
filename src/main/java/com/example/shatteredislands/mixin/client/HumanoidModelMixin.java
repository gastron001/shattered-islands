package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.client.depths.DeathScene;
import com.example.shatteredislands.client.depths.HuntView;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Poses the player as they go down in the Depths (client/depths/DeathScene), and with the manipulator in their hand (HuntView). */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void shatteredislands$dying(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                        float netHeadYaw, float headPitch, CallbackInfo info) {
        HuntView.arms((HumanoidModel<?>) (Object) this, entity);
        DeathScene.pose((HumanoidModel<?>) (Object) this, entity);
    }
}
