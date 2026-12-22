package com.example.shatteredislands.client.world;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.depths.DepthsView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Once the static spot has appeared (StaticSpot), metal grinds now and then far below it, where the colossus
 * waits: within {@link #REACH} blocks of it (sideways), at random times, the nearer the louder. Each sound
 * follows the player while it plays, always a few blocks off toward the spot, so it keeps coming from there
 * however they move or turn; right over the spot it comes from below. Not heard down in an arena
 * itself, nor by who has beaten the colossus, until that has rebuilt itself (Descent).
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class ArenaGrind extends AbstractTickableSoundInstance {
    /** Heard within this many blocks of the spot's middle, sideways. */
    private static final double REACH = 1000;
    /** Loudness right at the spot (the Ambient/Environment slider applies on top). */
    private static final float LOUDEST = 0.35f;
    /** Ticks between one grinding and the next, at random. */
    private static final int MIN_GAP = 25 * 20, MAX_GAP = 80 * 20;
    /** The sound is placed this far from the player's head, toward the spot. */
    private static final double SOUND_DISTANCE = 8;
    /** Closer than this (sideways), the sound slides from the spot's direction to straight below. */
    private static final double BELOW_WITHIN = 40;

    private static final RandomSource RANDOM = RandomSource.create();
    /** Ticks till the next grinding; below 0, not yet picked. */
    private static int wait = -1;

    private ArenaGrind(float pitch) {
        super(ModSounds.ARENA_GRIND.get(), SoundSource.AMBIENT, RANDOM);
        this.pitch = pitch;
        attenuation = SoundInstance.Attenuation.NONE;
        relative = false;
        looping = false;
        delay = 0;
        follow();
    }

    @Override
    public void tick() {
        if (!follow()) {
            stop();
        }
    }

    /** Moves the sound to where it should be heard from now, at the loudness for this distance; false if it should stop. */
    private boolean follow() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Vec3 spot = StaticSpotClient.middle();
        if (player == null || minecraft.level == null || spot == null || RiftCompass.beaten()
                || !minecraft.level.dimension().equals(ShatteredIslands.DIMENSION) || DepthsView.active()
                || com.example.shatteredislands.client.depths.ColossusFightView.about()) {
            return false;
        }
        double dx = spot.x - player.getX(), dz = spot.z - player.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > REACH) {
            return false;
        }
        // Sideways toward the spot; nearing its middle, more and more from below.
        double side = Mth.clamp(distance / BELOW_WITHIN, 0, 1);
        double sx = distance > 1e-3 ? dx / distance * side : 0, sz = distance > 1e-3 ? dz / distance * side : 0;
        double sy = -(1 - side) - 0.15;
        double length = Math.sqrt(sx * sx + sy * sy + sz * sz);
        x = player.getX() + sx / length * SOUND_DISTANCE;
        y = player.getEyeY() + sy / length * SOUND_DISTANCE;
        z = player.getZ() + sz / length * SOUND_DISTANCE;
        double near = 1 - distance / REACH;
        volume = Math.max(0.001f, (float) (LOUDEST * near * near));
        return true;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Vec3 spot = StaticSpotClient.middle();
        if (player == null || minecraft.level == null || minecraft.isPaused() || spot == null || RiftCompass.beaten()
                || !minecraft.level.dimension().equals(ShatteredIslands.DIMENSION) || DepthsView.active()
                || com.example.shatteredislands.client.depths.ColossusFightView.about()) {
            wait = -1;
            return;
        }
        double dx = spot.x - player.getX(), dz = spot.z - player.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > REACH) {
            wait = -1;
            return;
        }
        if (wait < 0) {
            // Coming into reach: the first one not right away either.
            wait = gap();
        }
        if (--wait > 0) {
            return;
        }
        wait = gap();
        double near = 1 - distance / REACH;
        if (LOUDEST * near * near >= 0.01f) {
            minecraft.getSoundManager().play(new ArenaGrind(0.75f + RANDOM.nextFloat() * 0.3f));
        }
    }

    private static int gap() {
        return Mth.nextInt(RANDOM, MIN_GAP, MAX_GAP);
    }
}
