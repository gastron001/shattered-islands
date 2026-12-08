package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.entity.RiftSword;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * The rift sword: a Solarium Sword (its own item model), blown up to {@link RiftSword#HEIGHT}
 * blocks, tip down, glowing.
 */
public class RiftSwordRenderer extends EntityRenderer<RiftSword> {
    /** The Solarium Sword runs corner to corner of its texture, about 1.28 blocks at scale 1. */
    private static final float SCALE = RiftSword.HEIGHT / 1.28f;
    private final ItemRenderer items;
    private final ItemStack stack = new ItemStack(com.example.shatteredislands.solarium.Solarium.SOLARIUM_SWORD.get());

    public RiftSwordRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.items = context.getItemRenderer();
    }

    @Override
    public void render(RiftSword sword, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0, RiftSword.HEIGHT / 2, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-sword.getYRot()));
        // The item's tip points to the upper right (45 degrees); turn it straight down.
        pose.mulPose(Axis.ZP.rotationDegrees(-135));
        pose.scale(SCALE, SCALE, SCALE);
        items.renderStatic(stack, ItemDisplayContext.NONE, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                pose, buffers, sword.level(), sword.getId());
        pose.popPose();
        super.render(sword, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(RiftSword sword) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
