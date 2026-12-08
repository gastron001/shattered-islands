package com.example.shatteredislands.client.landmarks;

import com.example.shatteredislands.landmarks.LandmarkBlocks;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.landmarks.TelescopeAimPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Turning a telescope: from the moment use is pressed on one until it is let go, it follows where
 * the player looks, wherever the crosshair is meanwhile. Meanwhile use does nothing else (no
 * blocks placed, nothing else used).
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class TelescopeAim {
    private static BlockPos aiming;

    private TelescopeAim() {}

    public static void start(BlockPos pos) {
        aiming = pos.immutable();
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        if (aiming == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || !minecraft.options.keyUse.isDown()
                || minecraft.player.distanceToSqr(aiming.getCenter()) > TelescopeAimPayload.REACH * TelescopeAimPayload.REACH
                || !minecraft.level.getBlockState(aiming).is(LandmarkBlocks.TELESCOPE.get())) {
            aiming = null;
            return;
        }
        PacketDistributor.sendToServer(new TelescopeAimPayload(aiming, minecraft.player.getYRot(), minecraft.player.getXRot()));
    }

    @SubscribeEvent
    static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (aiming != null && event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }
}
