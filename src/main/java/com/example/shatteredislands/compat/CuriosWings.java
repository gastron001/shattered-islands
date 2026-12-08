package com.example.shatteredislands.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Solarium Wings worn in a Curios slot (the "back" slot: tag curios:back, given to players by
 * data/shatteredislands/curios/entities/solarium_wings.json). Only loaded when Curios is installed
 * (see Wings#worn). Also finds the Cloudstep Charm in its charm slot (see CloudCharm).
 */
public final class CuriosWings {
    private CuriosWings() {}

    /** The wings in a Curios slot, or empty; {@code shown} skips a slot whose rendering is switched off. */
    public static ItemStack find(LivingEntity entity, Item wings, boolean shown) {
        return CuriosApi.getCuriosInventory(entity)
                .flatMap(inventory -> inventory.findFirstCurio(wings))
                .filter(result -> !shown || result.slotContext().visible())
                .map(result -> result.stack())
                .orElse(ItemStack.EMPTY);
    }
}
