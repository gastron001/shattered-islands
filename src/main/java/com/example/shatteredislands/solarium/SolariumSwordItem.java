package com.example.shatteredislands.solarium;

import com.example.shatteredislands.ModTab;
import com.example.shatteredislands.rift.SwordRifts;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The Solarium Sword: a two-handed sword, and, used, it cuts a rift to a sword pedestal it
 * remembers (see SwordRifts); sneaking, it closes the rift it keeps. The bar under it is its
 * charge, which comes back while its holder stands on the ground, as the wings' does.
 *
 * <p>Two-handed: held in the main hand, nothing in the off hand can be used (no shield, no food,
 * no blocks placed from it), and from the off hand the sword itself does nothing. With Better
 * Combat installed, its own two-handed handling takes over (data/shatteredislands/weapon_attributes,
 * a claymore's moves).
 *
 * <p>Until the player knows the metal it is made of (ModTab#metalKnown), their game calls it a Rift
 * Sword, as book 4, which teaches it, has no name for the metal either.
 */
public class SolariumSwordItem extends SwordItem {
    public SolariumSwordItem(Tier tier, Properties properties) {
        super(tier, properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        // What is known is kept by the client; a dedicated server has no one player to ask.
        return net.neoforged.fml.loading.FMLEnvironment.dist.isClient() && !ModTab.metalKnown()
                ? Component.translatable("item.shatteredislands.solarium_sword.unknown") : super.getName(stack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack sword = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(sword);
        }
        if (player instanceof ServerPlayer server) {
            if (player.isShiftKeyDown()) {
                SwordRifts.closeByHand(server, sword);
            } else {
                SwordRifts.showDestinations(server, hand, sword);
            }
        }
        return InteractionResultHolder.consume(sword);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity.onGround()) {
            SwordRifts.rest(stack, level);
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return stack.has(SwordRifts.CHARGE.get());
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        Level level = ClientLevelHolder.level();
        if (level == null) {
            return 13;
        }
        return Math.round(13f * SwordRifts.charge(stack, level) / SwordRifts.maxCharge(stack, level));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return Mth.hsvToRgb(0.12f, 0.75f, 1f);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        // Charge coming and going is no reason to lower and raise the sword.
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Level level = ClientLevelHolder.level();
        if (level != null) {
            tooltip.add(Component.translatable("shatteredislands.sword.charge",
                    Math.round(100f * SwordRifts.charge(stack, level) / SwordRifts.maxCharge(stack, level))).withStyle(ChatFormatting.GOLD));
        }
        // What it is, by what the player knows: its metal (the woken ingot made, ModTab#metalKnown), and what it does
        // (book 4's page on it read, or one made).
        boolean metal = com.example.shatteredislands.ModTab.metalKnown(), power = com.example.shatteredislands.ModTab.swordLearned();
        tooltip.add(Component.translatable("item.shatteredislands.solarium_sword.tooltip."
                + (metal ? power ? "known" : "metal" : power ? "power" : "unknown")).withStyle(ChatFormatting.GRAY));
        int remembered = SwordRifts.anchors(stack).size();
        if (remembered > 0) {
            tooltip.add(Component.translatable("shatteredislands.sword.remembers", remembered).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("shatteredislands.sword.two_handed").withStyle(ChatFormatting.BLUE));
        if (power) {
            tooltip.add(Component.translatable("shatteredislands.sword.hint").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** Whether this player holds the sword in their main hand, which leaves the off hand nothing to do. */
    static boolean wielded(Player player) {
        return player.getMainHandItem().getItem() instanceof SolariumSwordItem;
    }

    /** Off-hand use is refused while the sword is wielded: items, blocks and entities alike. */
    public static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem event) -> refuse(event));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) -> refuse(event));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) -> refuse(event));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Start event) -> {
                    // The hand is not set yet when this is asked: tell by the stack itself.
                    if (event.getEntity() instanceof Player player && wielded(player) && event.getItem() == player.getOffhandItem()) {
                        event.setCanceled(true);
                    }
                });
    }

    private static void refuse(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent event) {
        if (event.getHand() == InteractionHand.OFF_HAND && wielded(event.getEntity())
                && event instanceof net.neoforged.bus.api.ICancellableEvent cancellable) {
            cancellable.setCanceled(true);
        }
    }

    /** The client's level, without loading client classes on a server. */
    private static final class ClientLevelHolder {
        static Level level() {
            if (!net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
                return null;
            }
            return com.example.shatteredislands.client.ClientAccess.level();
        }
    }
}
