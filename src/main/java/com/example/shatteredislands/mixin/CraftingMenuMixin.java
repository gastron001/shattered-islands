package com.example.shatteredislands.mixin;

import com.example.shatteredislands.lore.Discovery;
import com.example.shatteredislands.wings.Wings;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * What the books teach cannot be crafted before it is learned (see Discovery): the Solarium Wings
 * (book 1), the solarium multitool and its heads (book 3), the Solarium Sword
 * (book 4; whoever made one before book 4 taught it still can). The crafting result stays empty.
 * Covers the crafting table and the inventory's grid.
 */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin {
    @ModifyVariable(method = "slotChangedCraftingGrid",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/ResultContainer;setItem(ILnet/minecraft/world/item/ItemStack;)V"),
            ordinal = 0)
    private static ItemStack shatteredislands$unlearned(ItemStack result, @Local(argsOnly = true) Player player) {
        if (result.is(Wings.SOLARIUM_WINGS.get()) && !Discovery.has(player, Discovery.WINGS)
                || com.example.shatteredislands.solarium.Solarium.isMultitoolPart(result.getItem()) && !Discovery.has(player, Discovery.TOOL_READ)
                || result.is(com.example.shatteredislands.solarium.Solarium.SOLARIUM_SWORD.get())
                        && !Discovery.has(player, Discovery.SWORD_READ) && !Discovery.has(player, Discovery.SWORD)) {
            return ItemStack.EMPTY;
        }
        return result;
    }
}
