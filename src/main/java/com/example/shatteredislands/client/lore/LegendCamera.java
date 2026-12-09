package com.example.shatteredislands.client.lore;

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
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The reader's eyes while the legend flies to them (lore/Legend#CameraPayload): turned quickly to the book and
 * kept on it, zoomed in a little, the HUD hidden and the player held still, until it is caught (or the server
 * lets go). Quick in, quick out, so it is over in a moment.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class LegendCamera {
    /** Share of the way to the book turned each tick. */
    private static final float TURN = 0.4f;
    /** Field of view on the book, as a share of the player's own, and how fast it zooms in and back out. */
    private static final float ZOOM = 0.8f, ZOOM_IN = 0.25f, ZOOM_OUT = 0.3f;
    /** Lets go by itself if the book is not seen for this long (lost on the way). */
    private static final int LOST_TICKS = 60;

    private static int entity = -1, unseen;
    private static float yaw, pitch, yawBefore, pitchBefore;
    private static float zoom = 1, zoomBefore = 1;

    private LegendCamera() {}

    /** From the server: follow the entity with this id; -1 lets go. */
    public static void follow(int id) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (id >= 0 && entity < 0 && player != null) {
            yaw = yawBefore = player.getYRot();
            pitch = pitchBefore = player.getXRot();
        }
        entity = id;
        unseen = 0;
    }

    private static boolean active() {
        return entity >= 0;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        zoomBefore = zoom;
        zoom += ((active() ? ZOOM : 1) - zoom) * (active() ? ZOOM_IN : ZOOM_OUT);
        if (!active() && Math.abs(zoom - 1) < 0.002f) {
            zoom = 1;
        }
        if (!active() || player == null) {
            return;
        }
        Entity book = player.level().getEntity(entity);
        if (book == null) {
            if (++unseen > LOST_TICKS) {
                entity = -1;
            }
            return;
        }
        unseen = 0;
        Vec3 to = book.getBoundingBox().getCenter().subtract(player.getEyePosition());
        if (to.lengthSqr() < 0.36) {
            return;   // in hand, all but: no spinning round to follow it
        }
        float wantYaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float wantPitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
        yawBefore = yaw;
        pitchBefore = pitch;
        yaw += Mth.wrapDegrees(wantYaw - yaw) * TURN;
        pitch += (wantPitch - pitch) * TURN;
        // The player turns with it, so the server (and everyone else) sees where they look.
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yawBefore;
        player.xRotO = pitchBefore;
        player.setYHeadRot(yaw);
    }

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

    /** No HUD while the book flies. */
    @SubscribeEvent
    static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (active()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onMovementInput(MovementInputUpdateEvent event) {
        if (!active()) {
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
        entity = -1;
        zoom = zoomBefore = 1;
    }
}
