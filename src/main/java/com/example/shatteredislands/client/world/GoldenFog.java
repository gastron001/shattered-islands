package com.example.shatteredislands.client.world;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The distance fog in the Shattered Islands is golden, by day and by night, in any weather: at night
 * the same gold, only darker ({@link #NIGHT}), fading between the two at dusk and dawn as the
 * daylight does. Set first, so that the violet of the central rift's sky (RiftSky) and the grey
 * inside a cloud (CloudOverlay) still tint it where they are. Under water, in lava or powder snow,
 * and while blinded or in darkness, the fog stays as vanilla makes it.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class GoldenFog {
    /** The fog colour, red/green/blue 0 to 1. */
    private static final float R = 0.95f, G = 0.78f, B = 0.45f;
    /** How bright the fog is at night, as a share of its colour by day. */
    private static final float NIGHT = 0.3f;

    private GoldenFog() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onFogColor(ViewportEvent.ComputeFogColor event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.level.dimension().equals(ShatteredIslands.DIMENSION)
                || event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        Entity viewer = event.getCamera().getEntity();
        if (viewer instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            return;
        }
        // Daylight 1 by day, 0 by night, as vanilla works it out for its sky and fog.
        float daylight = Mth.clamp(Mth.cos(minecraft.level.getTimeOfDay((float) event.getPartialTick()) * Mth.TWO_PI) * 2 + 0.5f, 0, 1);
        float brightness = Mth.lerp(daylight, NIGHT, 1);
        event.setRed(R * brightness);
        event.setGreen(G * brightness);
        event.setBlue(B * brightness);
    }
}
