package com.example.shatteredislands.client.world;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The wind you hear in the Shattered Islands: a loop (sounds/ambient/wind.ogg) that swells with the
 * gusts (see Wind), is loudest out in the open and high up, quieter under cover, and fades in
 * on arriving and out on leaving.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class WindSound extends AbstractTickableSoundInstance {
    /** Loudness at full gust in the open (the Ambient/Environment volume slider applies on top). */
    private static final float LOUDEST = 0.15f, QUIETEST_SHARE = 0.25f;

    private static WindSound playing;
    private float target, current;

    private WindSound() {
        super(ModSounds.WIND.get(), SoundSource.AMBIENT, RandomSource.create());
        looping = true;
        delay = 0;
        volume = 0.0001f;
        relative = true;
        attenuation = SoundInstance.Attenuation.NONE;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean here = minecraft.level != null && minecraft.player != null
                && minecraft.level.dimension().equals(ShatteredIslands.DIMENSION);
        if (here && (playing == null || !minecraft.getSoundManager().isActive(playing))) {
            playing = new WindSound();
            minecraft.getSoundManager().play(playing);
        }
    }

    @Override
    public void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !minecraft.level.dimension().equals(ShatteredIslands.DIMENSION)) {
            target = 0;
        } else {
            // How open it is around the player: how many spots nearby see the sky.
            BlockPos head = BlockPos.containing(player.getEyePosition());
            int open = 0;
            int[][] around = {{0, 0}, {4, 0}, {-4, 0}, {0, 4}, {0, -4}};
            for (int[] o : around) {
                if (minecraft.level.canSeeSky(head.offset(o[0], 0, o[1]))) {
                    open++;
                }
            }
            float openness = Mth.lerp(open / 5f, QUIETEST_SHARE, 1);
            float gust = Wind.strength(Wind.seconds(0));
            target = LOUDEST * openness * gust;
        }
        // Ease towards it, so nothing jumps.
        current += (target - current) * 0.05f;
        volume = Math.max(0.0001f, current);
        pitch = 0.9f + 0.2f * Wind.strength(Wind.seconds(0));
        if (target == 0 && current < 0.002f) {
            stop();
            playing = null;
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
