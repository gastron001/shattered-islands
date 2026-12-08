package com.example.shatteredislands.client.world;

import com.example.shatteredislands.client.sunstone.SunstoneFocusRenderer;
import com.example.shatteredislands.world.MagicLinks;
import com.example.shatteredislands.world.MagicStream;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws the magic links the server has told of (see MagicLinks): the same stream of golden light
 * as a sunstone focus draws (SunstoneFocusRenderer), with sparks drifting along it nearby. A link
 * is drawn only while the rock at both its ends is still there (or not loaded, so not known).
 * Drawn relative to the camera, as the game's own view rotation is applied to it (as CentralRift's).
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class MagicLinksClient {
    private static final double VIEW_DISTANCE = 192, SPARK_DISTANCE = 48;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.32f), 1.1f);
    private static volatile List<MagicLinks.Link> links = List.of();

    private MagicLinksClient() {}

    public static void set(List<MagicLinks.Link> received) {
        links = List.copyOf(received);
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        links = List.of();
    }

    /** Whether the rock at this end is still there; an end not loaded counts as there. */
    private static boolean standing(ClientLevel level, BlockPos end) {
        return !level.isLoaded(end) || !level.getBlockState(end).isAir();
    }

    private static boolean shown(ClientLevel level, MagicLinks.Link link) {
        return level.dimension().equals(ShatteredIslands.DIMENSION) && standing(level, link.from()) && standing(level, link.to());
    }

    private static double distanceTo(MagicLinks.Link link, Vec3 point) {
        Vec3 a = Vec3.atCenterOf(link.from()), b = Vec3.atCenterOf(link.to());
        Vec3 ab = b.subtract(a);
        double t = Math.max(0, Math.min(1, point.subtract(a).dot(ab) / Math.max(1e-6, ab.lengthSqr())));
        return a.add(ab.scale(t)).distanceTo(point);
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        List<MagicLinks.Link> now = links;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || level == null || now.isEmpty()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        float time = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        boolean drew = false;
        for (MagicLinks.Link link : now) {
            if (distanceTo(link, camera) > VIEW_DISTANCE || !shown(level, link)) {
                continue;
            }
            Vec3[] points = new Vec3[SunstoneFocusRenderer.SEGMENTS + 1];
            for (int i = 0; i <= SunstoneFocusRenderer.SEGMENTS; i++) {
                points[i] = MagicStream.point(link.from(), link.to(), link.seed(), (double) i / SunstoneFocusRenderer.SEGMENTS, time);
            }
            SunstoneFocusRenderer.draw(buffers.getBuffer(RenderType.lightning()), new org.joml.Matrix4f(), points, camera, camera, time);
            drew = true;
        }
        if (drew) {
            buffers.endBatch(RenderType.lightning());
        }
    }

    /** Sparks drifting along the links near the player (particles are not drawn far away anyway). */
    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        List<MagicLinks.Link> now = links;
        if (minecraft.isPaused() || level == null || minecraft.player == null || now.isEmpty()) {
            return;
        }
        RandomSource random = level.getRandom();
        float time = level.getGameTime();
        for (MagicLinks.Link link : now) {
            if (distanceTo(link, minecraft.player.position()) > SPARK_DISTANCE || !shown(level, link)) {
                continue;
            }
            for (int i = 0; i < 2; i++) {
                double t = random.nextDouble();
                Vec3 p = MagicStream.point(link.from(), link.to(), link.seed(), t, time);
                Vec3 ahead = MagicStream.point(link.from(), link.to(), link.seed(), Math.min(1, t + 0.02), time)
                        .subtract(p).normalize().scale(0.08);
                level.addParticle(random.nextInt(3) == 0 ? ParticleTypes.END_ROD : GOLD, p.x, p.y, p.z, ahead.x, ahead.y, ahead.z);
            }
        }
    }
}
