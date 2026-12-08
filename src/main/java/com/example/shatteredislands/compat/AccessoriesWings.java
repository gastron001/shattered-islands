package com.example.shatteredislands.compat;

import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.slot.SlotEntryReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Solarium Wings worn in an Accessories slot (the "cape" slot: tag accessories:cape). Only loaded
 * when Accessories is installed (see Wings#worn). Also finds the Cloudstep Charm in its charm slot
 * (see CloudCharm).
 */
public final class AccessoriesWings {
    private AccessoriesWings() {}

    /** The wings in an Accessories slot, or empty. */
    public static ItemStack find(LivingEntity entity, Item wings) {
        AccessoriesCapability capability = AccessoriesCapability.get(entity);
        SlotEntryReference worn = capability == null ? null : capability.getFirstEquipped(wings);
        return worn == null ? ItemStack.EMPTY : worn.stack();
    }

    /** Accessories would draw the item itself on the body; the wings draw their own model instead (client/WingLayers). */
    public static void noDefaultRenderer(Item wings) {
        io.wispforest.accessories.api.client.AccessoriesRendererRegistry.registerNoRenderer(wings);
    }
}
