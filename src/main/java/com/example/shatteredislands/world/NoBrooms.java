package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.rift.RiftMessagePayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Hexerei's flying brooms do not fly in the Shattered Islands, as elytra do not (see NoElytra): a
 * broom that is here, however it came (ridden through a rift, placed, or summoned), breaks at once,
 * as when a player breaks one: it drops as its item, with what it holds, and whoever rode it falls
 * off and is told why in a rift message. Hexerei is not needed: brooms are known by their id
 * (hexerei:willow_broom, hexerei:mahogany_broom, ...).
 */
public final class NoBrooms {
    private static final int MESSAGE_TICKS = 110;

    private NoBrooms() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(NoBrooms::onEntityTick);
    }

    private static void onEntityTick(EntityTickEvent.Post event) {
        Entity broom = event.getEntity();
        if (broom.isRemoved() || !(broom.level() instanceof ServerLevel level)
                || !level.dimension().equals(ShatteredIslands.DIMENSION) || !isBroom(broom)) {
            return;
        }
        List<Entity> riders = broom.getPassengers();
        // The broom's own breaking: enough damage from no player drops it as its item (a player in
        // creative mode would make it vanish instead).
        broom.hurt(level.damageSources().generic(), 1000);
        if (!broom.isRemoved()) {
            // It would not break: drop it here all the same.
            ItemStack item = broom.getPickResult();
            if (item != null && !item.isEmpty()) {
                level.addFreshEntity(new ItemEntity(level, broom.getX(), broom.getY() + 0.5, broom.getZ(), item));
            }
            broom.discard();
        }
        for (Entity rider : riders) {
            rider.stopRiding();
            if (rider instanceof ServerPlayer player) {
                PacketDistributor.sendToPlayer(player, new RiftMessagePayload(
                        Component.translatable("shatteredislands.broom.refused"), 1, MESSAGE_TICKS));
            }
        }
    }

    private static boolean isBroom(Entity entity) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return id.getNamespace().equals("hexerei") && id.getPath().endsWith("broom");
    }
}
