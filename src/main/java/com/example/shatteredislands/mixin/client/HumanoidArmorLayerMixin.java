package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.ShatteredIslands;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.item.armortrim.ArmorTrim;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Solarium armor trims glow: drawn at full brightness, whatever the light where the armor is, as
 * the woken ingot they are made of holds sunlight (data/shatteredislands/trim_material/solarium.json).
 */
@Mixin(HumanoidArmorLayer.class)
abstract class HumanoidArmorLayerMixin {
    @ModifyArg(method = "renderTrim(Lnet/minecraft/core/Holder;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/item/armortrim/ArmorTrim;"
            + "Lnet/minecraft/client/model/Model;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;renderToBuffer"
                    + "(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"),
            index = 2)
    private int shatteredislands$glowingSolariumTrim(int packedLight, @Local(argsOnly = true) ArmorTrim trim) {
        return trim.material().unwrapKey()
                .filter(key -> key.location().getNamespace().equals(ShatteredIslands.MOD_ID)
                        && key.location().getPath().equals("solarium"))
                .isPresent() ? LightTexture.FULL_BRIGHT : packedLight;
    }
}
