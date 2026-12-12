package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.client.depths.DepthsView;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The smoke of the Depths is not seen from above: particles are drawn after the void in the opening and
 * the fog (VoidFog), which would not cover them.
 */
@Mixin(ParticleEngine.class)
abstract class ParticleEngineMixin {
    // Not required: should another mod draw the particles its own way, the smoke just shows.
    @WrapWithCondition(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"),
            require = 0)
    private boolean shatteredislands$notFromAbove(Particle particle, VertexConsumer buffer, Camera camera, float partialTick) {
        return !DepthsView.hidden(camera.getPosition().y, particle.getPos().y);
    }
}
