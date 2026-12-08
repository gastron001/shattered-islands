package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.rift.RiftMessagePayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Elytra do not fly in the Shattered Islands: a strange force pulls the wings shut as soon as they
 * open. Said in a rift message, like the one when the fog returns a player (see FogFloor), at most
 * once every {@link #REMIND_TICKS}. Solarium Wings are not elytra and fly on (see Wings). Stopped on
 * both sides, so the player's own game does not glide on for a moment before the server catches up.
 */
public final class NoElytra {
    private static final int REMIND_TICKS = 100, MESSAGE_TICKS = 110;
    private static final Map<Player, Long> REMINDED = new WeakHashMap<>();

    private NoElytra() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(NoElytra::onPlayerTick);
    }

    private static void onPlayerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (!player.isFallFlying() || !player.level().dimension().equals(ShatteredIslands.DIMENSION)) {
            return;
        }
        player.stopFallFlying();
        if (player instanceof ServerPlayer server) {
            long now = server.level().getGameTime();
            Long last = REMINDED.get(player);
            if (last == null || now - last >= REMIND_TICKS) {
                REMINDED.put(player, now);
                PacketDistributor.sendToPlayer(server, new RiftMessagePayload(
                        Component.translatable("shatteredislands.elytra.refused"), 1, MESSAGE_TICKS));
            }
        }
    }
}
