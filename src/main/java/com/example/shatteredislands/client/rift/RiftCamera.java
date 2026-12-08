package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.rift.RiftSpectacle;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The player's eyes during a rift event (see RiftSpectacle): turned slowly up to the rift once its
 * cracks spread, zooming in on it, then following the falling sword a little faster, zooming back
 * out, the mouse having no say, and the player held still, unless the server says they stand where
 * the sword lands. The HUD fades out from the start of the event (the server says so before the eyes
 * turn), and back in once let go (any zoom left eases back too); only the rift's own messages stay.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class RiftCamera {
    /** Share of the way to the target turned each tick: slowly up to the rift, faster after the sword. */
    private static final float TO_RIFT = 0.035f, AFTER_SWORD = 0.45f;
    /** Field of view, as a share of the player's own: on the rift; and how fast it zooms in, and back out. */
    private static final float RIFT_ZOOM = 0.4f, ZOOM_IN = 0.02f, ZOOM_OUT = 0.06f;
    private static float zoom = 1, zoomBefore = 1;
    /** How visible the HUD is, 0 to 1, and how much it fades each tick (out or in over 1.5 s). */
    private static float hud = 1, hudBefore = 1;
    private static final float HUD_FADE = 1 / 30f;
    /** Whether the layer being drawn now was faded, so its colour is put back after. */
    private static boolean faded;

    private static RiftSpectacle.CameraPayload state;
    private static float yaw, pitch, yawBefore, pitchBefore;

    private RiftCamera() {}

    public static void update(RiftSpectacle.CameraPayload payload) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (payload.mode() == 0) {
            if (active() && player != null) {
                player.setYRot(yaw);
                player.setXRot(pitch);
            }
            state = null;
            return;
        }
        boolean turning = state != null && state.mode() != 3;
        if (!turning && payload.mode() != 3 && player != null) {
            yaw = yawBefore = player.getYRot();
            pitch = pitchBefore = player.getXRot();
        }
        state = payload;
    }

    /** Whether the eyes are being turned (not only the HUD hidden). */
    public static boolean active() {
        return state != null && state.mode() != 3;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        zoomBefore = zoom;
        boolean onRift = state != null && state.mode() == 1;
        zoom += ((onRift ? RIFT_ZOOM : 1) - zoom) * (onRift ? ZOOM_IN : ZOOM_OUT);
        if (Math.abs(zoom - 1) < 0.002f && !onRift) {
            zoom = 1;
        }
        hudBefore = hud;
        hud = Mth.clamp(hud + (state != null ? -HUD_FADE : HUD_FADE), 0, 1);
        if (!active() || player == null) {
            return;
        }
        Vec3 target = new Vec3(state.x() + 0.5, state.y() + 0.5, state.z() + 0.5);
        if (state.mode() == 2) {
            Entity sword = player.level().getEntity(state.entity());
            if (sword != null) {
                target = sword.getBoundingBox().getCenter();
            }
        }
        Vec3 to = target.subtract(player.getEyePosition());
        float wantYaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float wantPitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
        float rate = state.mode() == 2 ? AFTER_SWORD : TO_RIFT;
        yawBefore = yaw;
        pitchBefore = pitch;
        yaw += Mth.wrapDegrees(wantYaw - yaw) * rate;
        pitch += (wantPitch - pitch) * rate;
        // The player turns with it, so the server (and everyone else) sees where they look.
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yawBefore;
        player.xRotO = pitchBefore;
        player.setYHeadRot(yaw);
    }

    /** The view itself, smooth between ticks, whatever the mouse did. */
    @SubscribeEvent
    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active() || Minecraft.getInstance().options.getCameraType().isMirrored()) {
            return;
        }
        float partial = (float) event.getPartialTick();
        event.setYaw(Mth.rotLerp(partial, yawBefore, yaw));
        event.setPitch(Mth.lerp(partial, pitchBefore, pitch));
    }

    @SubscribeEvent
    static void onFov(ViewportEvent.ComputeFov event) {
        if (zoom != 1 || zoomBefore != 1) {
            event.setFOV(event.getFOV() * Mth.lerp((float) event.getPartialTick(), zoomBefore, zoom));
        }
    }

    /** Every HUD layer but the rift's messages, faded (or, all but gone, not drawn). */
    @SubscribeEvent
    static void onLayer(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre event) {
        if (hud >= 1 && hudBefore >= 1 || event.getName().equals(RiftOverlay.LAYER_ID)) {
            return;
        }
        float alpha = Mth.lerp(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), hudBefore, hud);
        if (alpha <= 0.02f) {
            event.setCanceled(true);
            return;
        }
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1, 1, 1, alpha);
        faded = true;
    }

    @SubscribeEvent
    static void afterLayer(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Post event) {
        if (faded) {
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1, 1, 1, 1);
            faded = false;
        }
    }

    @SubscribeEvent
    static void onMovementInput(MovementInputUpdateEvent event) {
        if (!active() || state.free()) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        state = null;
        zoom = zoomBefore = 1;
        hud = hudBefore = 1;
    }
}
