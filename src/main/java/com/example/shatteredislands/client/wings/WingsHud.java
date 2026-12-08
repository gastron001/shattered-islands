package com.example.shatteredislands.client.wings;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.wings.WingChargePayload;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * The Solarium Wings' charge: a slim upright bar just right of the hotbar (further right if the
 * off-hand slot is on that side), gold when full, turning red as it runs out. It fades away a few
 * seconds after the wings are full and nothing changes.
 */
public final class WingsHud {
    public static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "wing_charge");
    private static final int WIDTH = 5, HEIGHT = 20;
    private static final long LINGER = 3000, FADE = 600;

    private static int charge, max;
    private static long lastChange;

    private WingsHud() {}

    public static void update(WingChargePayload payload) {
        if (payload.charge() != charge || payload.max() != max) {
            if (payload.charge() < payload.max() || payload.max() != max) {
                lastChange = Util.getMillis();
            }
            charge = payload.charge();
            max = payload.max();
        }
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (max <= 0 || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        long idle = Util.getMillis() - lastChange;
        float alpha = charge < max ? 1 : Mth.clamp(1 - (idle - LINGER) / (float) FADE, 0, 1);
        if (alpha <= 0.02f) {
            return;
        }
        int x = graphics.guiWidth() / 2 + 91 + 6;
        if (minecraft.player.getMainArm() == HumanoidArm.LEFT && !minecraft.player.getOffhandItem().isEmpty()) {
            x += 29;  // past the off-hand slot
        }
        int y = graphics.guiHeight() - 21;
        int a = (int) (alpha * 255) << 24;
        float share = Mth.clamp(charge / (float) max, 0, 1);
        int filled = Math.round((HEIGHT - 2) * share);
        int colour = share > 0.4f ? 0xF5C542 : share > 0.2f ? 0xF08A30 : 0xE0403A;
        graphics.fill(x, y, x + WIDTH, y + HEIGHT, a | 0x1A1020);                       // frame
        graphics.fill(x + 1, y + 1, x + WIDTH - 1, y + HEIGHT - 1, a | 0x3A2A48);       // empty
        graphics.fill(x + 1, y + HEIGHT - 1 - filled, x + WIDTH - 1, y + HEIGHT - 1, a | colour);
        if (filled > 0) {
            graphics.fill(x + 1, y + HEIGHT - 1 - filled, x + 2, y + HEIGHT - 1, a | 0xFFF3C0);  // shine
        }
    }
}
