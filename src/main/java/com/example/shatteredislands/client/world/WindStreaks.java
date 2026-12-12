package com.example.shatteredislands.client.world;

import com.example.shatteredislands.rift.RiftTravel;
import com.example.shatteredislands.ShatteredIslands;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Visible wind in the Shattered Islands: thin, faint streaks of air that sweep past the player in
 * open sky, the way the wind blows (see Wind), more of them in gusts. Each fades in and out, its
 * tail (the path it just took) fainter than its head. Within {@link #PULL_RADIUS} blocks of the
 * central rift they bend towards it and spiral in, faster the closer they get, and vanish into it.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class WindStreaks {
    private static final int MAX = 45;
    /** Streaks appear within this many blocks of the player (sideways), and this far up or down. */
    private static final float SPREAD = 22, SPREAD_Y = 10;
    /** Streaks move this many times faster than the fog drifts. */
    private static final float SPEED_FACTOR = 2.2f;
    private static final float WIDTH = 0.045f, ALPHA = 0.22f;
    /** How many past positions (one per tick) make up the tail. */
    private static final int TAIL = 14;
    /** The central rift pulls streaks in within this many blocks, and swallows them this close. */
    private static final double PULL_RADIUS = 64, SWALLOW = 2.5;

    private static final class Streak {
        Vec3 pos;
        final ArrayDeque<Vec3> tail = new ArrayDeque<>();
        final int born, life;
        final float lift;
        int fadingSince = -1;

        Streak(Vec3 pos, int born, int life, float lift) {
            this.pos = pos;
            this.born = born;
            this.life = life;
            this.lift = lift;
        }
    }

    private static final List<Streak> streaks = new ArrayList<>();
    private static int ticks;

    private WindStreaks() {}

    private static boolean inShatteredIslands(ClientLevel level) {
        return level != null && level.dimension().equals(ShatteredIslands.DIMENSION);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (!inShatteredIslands(level) || com.example.shatteredislands.client.depths.DepthsView.active()) {
            streaks.clear();
            return;
        }
        if (minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        ticks++;
        float strength = Wind.strength(Wind.seconds(0));
        double speed = Wind.SPEED * SPEED_FACTOR * (0.6 + 0.6 * strength) / 20;  // blocks per tick
        Vec3 rift = new Vec3(RiftTravel.CENTRAL_X, RiftTravel.CENTRAL_Y, RiftTravel.CENTRAL_Z);
        Vec3 wind = new Vec3(Wind.dirX(), 0, Wind.dirZ());

        for (Iterator<Streak> it = streaks.iterator(); it.hasNext(); ) {
            Streak s = it.next();
            if (ticks - s.born > s.life || s.fadingSince >= 0 && ticks - s.fadingSince > TAIL) {
                it.remove();
                continue;
            }
            s.tail.addFirst(s.pos);
            while (s.tail.size() > TAIL) {
                s.tail.removeLast();
            }
            if (s.fadingSince >= 0) {
                continue;  // swallowed: the tail runs out after it
            }
            Vec3 velocity = wind.scale(speed).add(0, s.lift / 20, 0);
            Vec3 toRift = rift.subtract(s.pos);
            double distance = toRift.length();
            if (distance < PULL_RADIUS) {
                // Drawn in, swirling round the rift, ever faster towards it.
                double pull = 1 - distance / PULL_RADIUS;
                pull = pull * pull * (3 - 2 * pull);
                Vec3 in = toRift.normalize();
                Vec3 swirl = in.cross(new Vec3(0, 1, 0)).normalize().scale(0.6);
                Vec3 drawn = in.add(swirl).normalize().scale(speed * (1.2 + 2.5 * pull));
                velocity = velocity.lerp(drawn, pull);
                if (distance < SWALLOW + velocity.length()) {
                    s.pos = rift;
                    s.fadingSince = ticks;
                    continue;
                }
            }
            s.pos = s.pos.add(velocity);
        }

        // New streaks, more in a gust.
        RandomSource random = level.random;
        float spawn = strength * strength * 1.0f;
        while (spawn > 0 && streaks.size() < MAX && random.nextFloat() < spawn) {
            spawn -= 1;
            Vec3 at = minecraft.player.position().add((random.nextFloat() * 2 - 1) * SPREAD,
                    (random.nextFloat() * 2 - 1) * SPREAD_Y + 1, (random.nextFloat() * 2 - 1) * SPREAD);
            BlockPos pos = BlockPos.containing(at);
            if (!level.getBlockState(pos).isAir() || !level.canSeeSky(pos)) {
                continue;  // only out in the open air
            }
            streaks.add(new Streak(at, ticks, 40 + random.nextInt(40), (random.nextFloat() - 0.5f) * 0.6f));
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        streaks.clear();
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || streaks.isEmpty()
                || !inShatteredIslands(Minecraft.getInstance().level)) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        Matrix4f matrix = new Matrix4f();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;
        for (Streak s : streaks) {
            if (s.tail.isEmpty()) {
                continue;
            }
            float age = ticks - s.born + partial;
            float fade = Mth.clamp(Math.min(age / 8, (s.life - age) / 10), 0, 1);
            if (fade <= 0.01f) {
                continue;
            }
            // Head (moving smoothly between ticks), then the path it took.
            List<Vec3> points = new ArrayList<>(TAIL + 1);
            Vec3 last = s.tail.peekFirst();
            points.add(last.lerp(s.pos, partial).subtract(camera));
            for (Vec3 p : s.tail) {
                points.add(p.subtract(camera));
            }
            int n = points.size() - 1;
            for (int k = 0; k < n; k++) {
                Vec3 p = points.get(k), q = points.get(k + 1);
                Vec3 along = q.subtract(p);
                if (along.lengthSqr() < 1e-6) {
                    continue;
                }
                Vec3 side = along.cross(p).normalize().scale(WIDTH);  // facing the camera (at 0,0,0)
                float a0 = ALPHA * fade * (1 - (float) k / n), a1 = ALPHA * fade * (1 - (float) (k + 1) / n);
                buffer.addVertex(matrix, (float) (p.x + side.x), (float) (p.y + side.y), (float) (p.z + side.z)).setColor(1f, 1f, 1f, a0);
                buffer.addVertex(matrix, (float) (p.x - side.x), (float) (p.y - side.y), (float) (p.z - side.z)).setColor(1f, 1f, 1f, a0);
                buffer.addVertex(matrix, (float) (q.x - side.x), (float) (q.y - side.y), (float) (q.z - side.z)).setColor(1f, 1f, 1f, a1);
                buffer.addVertex(matrix, (float) (q.x + side.x), (float) (q.y + side.y), (float) (q.z + side.z)).setColor(1f, 1f, 1f, a1);
                any = true;
            }
        }
        var mesh = buffer.build();
        if (any && mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }
}
