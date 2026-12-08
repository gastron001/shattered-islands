package com.example.shatteredislands.client.world;

import com.example.shatteredislands.world.CloudBlock;
import com.example.shatteredislands.ShatteredIslands;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Inside a cloud, as in powder snow: a frame of white mist creeps in around the screen
 * (textures/misc/cloud_outline.png, tools/make_cloud_overlay.py) and a white fog closes in, both
 * stronger the denser the cloud, fading in over {@link #FADE_IN} ticks and out over
 * {@link #FADE_OUT}.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class CloudOverlay {
    public static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "cloud_outline");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/misc/cloud_outline.png");
    private static final float FADE_IN = 12, FADE_OUT = 8;
    /** Strength in the thinnest and the thickest cloud (0 to 1). */
    private static final float THIN = 0.55f, THICK = 1.0f;
    /** Distance fog (blocks) at full strength, and its colour. */
    private static final float FOG_DISTANCE = 3.5f;
    private static final float FOG_R = 0.86f, FOG_G = 0.89f, FOG_B = 0.95f;

    private static float strength, previous;

    private CloudOverlay() {}

    /** How deep in a cloud the camera is now (0 to 1): from the cloud block it is in, if any. */
    private static float target() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.player.isSpectator()) {
            return 0;
        }
        BlockState state = minecraft.level.getBlockState(minecraft.gameRenderer.getMainCamera().getBlockPosition());
        if (!(state.getBlock() instanceof CloudBlock)) {
            return 0;
        }
        return Mth.lerp(state.getValue(CloudBlock.DENSITY) / (float) CloudBlock.MAX_DENSITY, THIN, THICK);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        previous = strength;
        float target = target();
        strength = target > strength ? Math.min(target, strength + 1 / FADE_IN) : Math.max(target, strength - 1 / FADE_OUT);
    }

    private static float now(float partialTick) {
        return Mth.lerp(partialTick, previous, strength);
    }

    /** The frame of mist; registered above the vanilla camera overlays (pumpkin, powder snow). */
    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        float alpha = now(deltaTracker.getGameTimeDeltaPartialTick(false));
        if (alpha <= 0.003f) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(1, 1, 1, alpha);
        graphics.blit(TEXTURE, 0, 0, -90, 0, 0, graphics.guiWidth(), graphics.guiHeight(),
                graphics.guiWidth(), graphics.guiHeight());
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void onRenderFog(ViewportEvent.RenderFog event) {
        float alpha = now((float) event.getPartialTick());
        if (alpha <= 0.003f) {
            return;
        }
        float far = Mth.lerp(alpha, event.getFarPlaneDistance(), FOG_DISTANCE);
        event.setFarPlaneDistance(Math.min(event.getFarPlaneDistance(), far));
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), Mth.lerp(alpha, event.getNearPlaneDistance(), 0)));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void onFogColor(ViewportEvent.ComputeFogColor event) {
        float alpha = now((float) event.getPartialTick());
        if (alpha <= 0.003f) {
            return;
        }
        event.setRed(Mth.lerp(alpha, event.getRed(), FOG_R));
        event.setGreen(Mth.lerp(alpha, event.getGreen(), FOG_G));
        event.setBlue(Mth.lerp(alpha, event.getBlue(), FOG_B));
    }
}
