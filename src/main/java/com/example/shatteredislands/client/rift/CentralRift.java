package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.rift.RiftTravel;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

/**
 * The rift hanging in the hole of the central island (see {@link RiftShape} for its look), always
 * fully open. Touching its centre takes a player to the overworld (see RiftTravel). It pours out the magic the
 * overworld's rifts suck in (see RiftShape#streaming): close by, ender particles fly out of it, it drones, and it
 * crackles and sparks now and then.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class CentralRift {
    /** Centre of the rift, in the island's hole. The same point leads to the overworld (RiftTravel). */
    private static final float X = (float) RiftTravel.CENTRAL_X, Y = (float) RiftTravel.CENTRAL_Y, Z = (float) RiftTravel.CENTRAL_Z;
    /** Drawn up to this far away; fades out over the last {@link #FADE_DISTANCE} blocks. */
    private static final double VIEW_DISTANCE = 256;
    private static final double FADE_DISTANCE = 64;
    /** Particles and hum within this distance. */
    private static final double AMBIENT_DISTANCE = 64;
    /** Ender particles a tick, and how far out from the glass they fly, in blocks (farther ones are bigger). */
    private static final int PARTICLES = 12;
    private static final float PARTICLE_MIN = 3, PARTICLE_MAX = 12;

    /** Size 1, 14 cracks; the seed picks the pattern of shards and cracks. */
    private static final RiftShape SHAPE = new RiftShape(0x51F7, 1, 14, 0).streaming(false);

    /** Game time when the next drone clip starts. */
    private static long nextHum;

    private CentralRift() {}

    private static boolean inShatteredIslands() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.dimension().equals(ShatteredIslands.DIMENSION);
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || com.example.shatteredislands.client.depths.DepthsView.active() || !inShatteredIslands()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        float fade = (float) Mth.clamp((VIEW_DISTANCE - camera.distanceTo(new Vec3(X, Y, Z))) / FADE_DISTANCE, 0, 1);
        if (fade <= 0) {
            return;
        }
        float time = (Minecraft.getInstance().level.getGameTime()
                + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20f;
        Vector3f centre = new Vector3f((float) (X - camera.x), (float) (Y - camera.y), (float) (Z - camera.z));
        SHAPE.render(centre, new Vector3f(centre).negate(), time, RiftShape.State.OPEN.withFade(fade));
    }

    /** Particles drawn into the rift, and its sounds, when the player is close. */
    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isPaused() || !inShatteredIslands() || minecraft.player == null) {
            return;
        }
        ClientLevel level = minecraft.level;
        if (minecraft.player.position().distanceToSqr(X, Y, Z) > AMBIENT_DISTANCE * AMBIENT_DISTANCE) {
            return;
        }
        RandomSource random = level.getRandom();
        for (int n = 0; n < PARTICLES; n++) {
            // From a point on a pane, out. These particles fly from where they appear (their point plus the
            // offset) to their point: so the point is out there, and the offset leads back to the pane.
            Vector3f p = SHAPE.randomPanePoint(random);
            float reach = PARTICLE_MIN + random.nextFloat() * (PARTICLE_MAX - PARTICLE_MIN);
            Vector3f out = new Vector3f(random.nextFloat() - 0.5f, (random.nextFloat() - 0.4f) * 0.6f, random.nextFloat() - 0.5f)
                    .normalize().mul(reach);
            RiftParticles.spawn(X + p.x + out.x, Y + p.y + out.y, Z + p.z + out.z, -out.x, -out.y, -out.z,
                    reach, PARTICLE_MIN, PARTICLE_MAX);
        }
        if (random.nextInt(5) == 0) {
            // Bits flaking off a crack.
            Vector3f p = SHAPE.randomCrackPoint(random);
            level.addParticle(ParticleTypes.REVERSE_PORTAL, X + p.x, Y + p.y, Z + p.z, 0, 0.01, 0);
        }
        // A low drone, a new clip just before the last one ends, plus the odd crackle and spark.
        // Volumes above 1 only make a sound carry farther (16 blocks per 1).
        long now = level.getGameTime();
        if (now >= nextHum) {
            level.playLocalSound(X, Y, Z, ModSounds.RIFT_HUM.get(), SoundSource.AMBIENT,
                    (float) (AMBIENT_DISTANCE / 16), 0.9f + random.nextFloat() * 0.1f, false);
            nextHum = now + 150;
        }
        if (random.nextInt(50) == 0) {
            level.playLocalSound(X, Y, Z, ModSounds.RIFT_CRACKLE.get(), SoundSource.AMBIENT,
                    2.5f, 0.8f + random.nextFloat() * 0.4f, false);
        }
        if (random.nextInt(120) == 0) {
            level.playLocalSound(X, Y, Z, ModSounds.RIFT_STATIC.get(), SoundSource.AMBIENT,
                    2f, 0.7f + random.nextFloat() * 0.6f, false);
        }
    }
}
