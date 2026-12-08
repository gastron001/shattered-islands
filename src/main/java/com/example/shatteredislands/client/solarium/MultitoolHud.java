package com.example.shatteredislands.client.solarium;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.SolariumMultitoolItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The square the Solarium Multitool in hand works ("3x3"), small, just below and right of the crosshair, while the
 * crosshair shows.
 */
public final class MultitoolHud {
    public static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "multitool_area");

    private MultitoolHud() {}

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || !minecraft.options.getCameraType().isFirstPerson()
                || minecraft.player.isSpectator()) {
            return;
        }
        ItemStack stack = minecraft.player.getMainHandItem();
        if (!(stack.getItem() instanceof SolariumMultitoolItem)) {
            return;
        }
        int size = SolariumMultitoolItem.size(stack);
        String text = size + "x" + size;
        int x = graphics.guiWidth() / 2 + 6, y = graphics.guiHeight() / 2 + 5;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(0.75f, 0.75f, 1);
        graphics.drawString(minecraft.font, text, 0, 0, size > 1 ? 0xE0F5C542 : 0xA0D8D0C0, true);
        graphics.pose().popPose();
    }
}
