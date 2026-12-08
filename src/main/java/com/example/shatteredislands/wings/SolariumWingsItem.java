package com.example.shatteredislands.wings;

import com.example.shatteredislands.ModTab;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Solarium Wings, worn in the chest slot (see Wings). Enchantable with Soaring. Until the player knows
 * the metal (ModTab#metalKnown) their game calls them Metal Wings.
 */
public class SolariumWingsItem extends Item implements Equipable {
    public SolariumWingsItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        // What is known is kept by the client; a dedicated server has no one player to ask.
        return net.neoforged.fml.loading.FMLEnvironment.dist.isClient() && !ModTab.metalKnown()
                ? Component.translatable("item.shatteredislands.solarium_wings.unknown") : super.getName(stack);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.CHEST;
    }

    @Override
    public Holder<SoundEvent> getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_NETHERITE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return true;
    }

    @Override
    public int getEnchantmentValue() {
        return 18;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        // What they do only once the Research Log's page on them is read; before, only how they look.
        boolean known = com.example.shatteredislands.ModTab.knows(com.example.shatteredislands.lore.Discovery.WINGS);
        tooltip.add(Component.translatable("item.shatteredislands.solarium_wings.tooltip" + (known ? "" : ".unknown"))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
