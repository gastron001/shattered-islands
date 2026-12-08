package com.example.shatteredislands.wings;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Solarium Wings on an armor stand (in its chest slot, put there as any chestplate is) are shown on its
 * back (client/wings/WingLayers.Stand), in one of a few poses: folded, spread, or beating. Crouching and
 * using the stand turns them to the next. The pose is kept on the wings themselves (their custom data),
 * so it travels to the client with the stand's equipment and stays with them.
 */
public final class StandWings {
    public enum Pose { FOLDED, SPREAD, BEATING }

    private static final String TAG = "shatteredislands_stand_pose";

    private StandWings() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(StandWings::onInteract);
    }

    public static Pose pose(ItemStack wings) {
        int i = wings.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getInt(TAG);
        return Pose.values()[Math.floorMod(i, Pose.values().length)];
    }

    private static void setPose(ItemStack wings, Pose pose) {
        CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, wings, (CompoundTag tag) -> {
            if (pose == Pose.FOLDED) {
                tag.remove(TAG);
            } else {
                tag.putInt(TAG, pose.ordinal());
            }
        });
    }

    private static void onInteract(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!(event.getTarget() instanceof ArmorStand stand) || !event.getEntity().isShiftKeyDown() || event.getEntity().isSpectator()) {
            return;
        }
        ItemStack wings = stand.getItemBySlot(EquipmentSlot.CHEST);
        if (!wings.is(Wings.SOLARIUM_WINGS.get())) {
            return;
        }
        // Crouching, the stand's other slots are left alone: only the wings move.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getLevel().isClientSide || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) {
            return;
        }
        Pose next = Pose.values()[(pose(wings).ordinal() + 1) % Pose.values().length];
        ItemStack changed = wings.copy();
        setPose(changed, next);
        // Set again, so the change is sent to players nearby; the wings' equip sound plays as it is.
        stand.setItemSlot(EquipmentSlot.CHEST, changed);
        event.getEntity().displayClientMessage(Component.translatable("shatteredislands.stand_wings." + next.name().toLowerCase()), true);
    }
}
