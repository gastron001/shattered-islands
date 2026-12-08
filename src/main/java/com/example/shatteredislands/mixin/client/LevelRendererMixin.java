package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.client.rift.OverworldRifts;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clears the clouds in the area of an overworld rift during its event (client/rift/OverworldRifts.cloudVisibility):
 * not drawn at all where the sky is fully clear, and fainter (through the shader colour's alpha, which the
 * clouds' colour is multiplied by) where they are parting or coming back.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Unique
    private boolean shatteredislands$fadedClouds;

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void shatteredislands$clearClouds(PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix,
                                              float partialTick, double camX, double camY, double camZ, CallbackInfo info) {
        float visible = OverworldRifts.cloudVisibility(camX, camZ);
        if (visible <= 0.001f) {
            info.cancel();
        } else if (visible < 1) {
            float[] colour = RenderSystem.getShaderColor();
            RenderSystem.setShaderColor(colour[0], colour[1], colour[2], colour[3] * visible);
            shatteredislands$fadedClouds = true;
        }
    }

    @Inject(method = "renderClouds", at = @At("RETURN"))
    private void shatteredislands$restoreColour(PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix,
                                                float partialTick, double camX, double camY, double camZ, CallbackInfo info) {
        if (shatteredislands$fadedClouds) {
            shatteredislands$fadedClouds = false;
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
    }
}
