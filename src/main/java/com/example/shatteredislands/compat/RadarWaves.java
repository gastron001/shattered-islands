package com.example.shatteredislands.compat;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.world.StaticSpotClient;
import com.happysg.radar.api.monitor.MonitorRadarSnapshot;
import com.happysg.radar.api.monitor.client.MonitorRadarRenderRegistry;
import com.happysg.radar.api.monitor.client.MonitorRadarRenderer;
import com.happysg.radar.api.monitor.client.MonitorRadarScreenRenderContext;
import com.happysg.radar.api.monitor.client.MonitorRadarWorldRenderContext;
import com.happysg.radar.api.radar.RadarDisplayProfile;
import com.happysg.radar.api.radar.RadarDisplayProfiles;
import com.happysg.radar.block.monitor.MonitorBlockEntity;
import com.happysg.radar.block.monitor.MonitorProjection;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * With Create: Radars: once the static spot has appeared, under which the Relic Colossus lies, every radar
 * and sonar running in the Shattered Islands shows something there, however far off it is: orange waves
 * rolling in over the rim of its screen from that side. Within the radar's range, they spread out from the
 * very place.
 *
 * <p>Drawn under the radar's own picture, through the radars' API for drawing a kind of radar oneself, which
 * says here that it has not. The only class that touches Create: Radars; not loaded without it.
 */
public final class RadarWaves implements MonitorRadarRenderer {
    /** A radar's circle on its screen, and how far its range reaches, as shares of the screen, for a radar that fills it. */
    private static final double RIM = 0.405;
    /** As far out as anything is drawn: up to the circle's line, and never over it. */
    private static final double EDGE = 0.39;
    private static final int WAVES = 2, PIECES = 40;
    /** Seconds a wave takes from the rim to where it is gone, and how far that is (of the circle's radius). */
    private static final double SECONDS = 6, REACH = 1.15;
    /** The waves are strongest up to the first of these distances (blocks), and weakest from the second on. */
    private static final double NEAR = 400, FAR = 4000, WEAKEST = 0.5;
    /** On the block: between the radar's circle and its sweep (MonitorRenderer). */
    private static final float DEPTH = 0.9465f;

    /** Keeps nothing of the radar's own picture from being drawn over it, and does not flicker with the screen behind it. */
    private static final class Look extends RenderType {
        static final RenderType WAVES = create(ShatteredIslands.MOD_ID + "_radar_waves", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                1536, false, false, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setLayeringState(POLYGON_OFFSET_LAYERING).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

        private Look(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }
    }

    private static boolean broken;

    private RadarWaves() {}

    /** On the client, once every other mod has had the chance to draw these radars itself. */
    public static void register() {
        RadarWaves waves = new RadarWaves();
        for (RadarDisplayProfile kind : new RadarDisplayProfile[] {RadarDisplayProfiles.GENERIC, RadarDisplayProfiles.GROUND,
                RadarDisplayProfiles.SKY, RadarDisplayProfiles.AIRBORNE, RadarDisplayProfiles.SONAR}) {
            if (!MonitorRadarRenderRegistry.has(kind.typeId())) {
                MonitorRadarRenderRegistry.register(kind.typeId(), waves);
            }
        }
    }

    /** Puts a point of the screen (shares of it, from its middle) where it is drawn. */
    private interface Screen {
        void point(double x, double z, float alpha);
    }

    @Override
    public boolean renderWorld(MonitorRadarWorldRenderContext context) {
        Vec3 spot = spot(context.level());
        if (spot != null && !broken) {
            try {
                VertexConsumer buffer = context.bufferSource().getBuffer(Look.WAVES);
                Matrix4f matrix = context.poseStack().last().pose();
                int size = context.monitorSize();
                draw(context.radar(), context.level(), context.monitorPos(), spot, context.centerXOffset(), context.centerZOffset(),
                        context.displayScale(), 0, context.partialTicks(), (x, z, alpha) -> colour(buffer.addVertex(matrix,
                                (float) (1 - size / 2.0 + x * size), DEPTH, (float) (1 - size / 2.0 + z * size)), alpha));
            } catch (LinkageError error) {
                broken(error);
            }
        }
        return false;
    }

    @Override
    public boolean renderScreen(MonitorRadarScreenRenderContext context) {
        Vec3 spot = spot(context.level());
        if (spot != null && !broken) {
            try {
                VertexConsumer buffer = context.graphics().bufferSource().getBuffer(Look.WAVES);
                Matrix4f matrix = context.graphics().pose().last().pose();
                int size = context.uiSize();
                draw(context.radar(), context.level(), context.monitorPos(), spot, context.centerXOffset(), context.centerZOffset(),
                        context.displayScale(), context.viewRotationDegrees(), context.partialTicks(), (x, z, alpha) -> colour(
                                buffer.addVertex(matrix, (float) (context.left() + (0.5 + x) * size), (float) (context.top() + (0.5 + z) * size), 0), alpha));
                context.graphics().flush();
            } catch (LinkageError error) {
                broken(error);
            }
        }
        return false;
    }

    /** Another version of Create: Radars, with other insides: no waves. */
    private static void broken(LinkageError error) {
        broken = true;
        com.mojang.logging.LogUtils.getLogger().warn("Shattered Islands cannot draw on this version of Create: Radars", error);
    }

    private static Vec3 spot(ClientLevel level) {
        return level.dimension().equals(ShatteredIslands.DIMENSION) ? StaticSpotClient.middle() : null;
    }

    private static void colour(VertexConsumer vertex, float alpha) {
        vertex.setColor(1f, 0.46f, 0.08f, alpha);
    }

    /**
     * @param cx       the radar's place on the screen
     * @param scale    how much of the screen its circle takes up
     * @param rotation how far the player has turned the picture
     */
    private static void draw(MonitorRadarSnapshot radar, ClientLevel level, BlockPos monitorPos, Vec3 spot, double cx, double cz,
                             double scale, float rotation, float partial, Screen screen) {
        if (scale <= 0 || !(level.getBlockEntity(monitorPos) instanceof MonitorBlockEntity monitor)) {
            return;
        }
        // Which way and how far the spot is on the screen, whichever way the monitor and the ship it is on are turned.
        MonitorProjection projection = MonitorProjection.create(monitor,
                new MonitorProjection.View(0, 0, (float) (radar.range() / scale), rotation, false, null), partial);
        Vec3 centre = projection.radarWorldCenter(radar);
        MonitorProjection.DisplayPoint here = projection.project(centre), there = projection.project(new Vec3(spot.x, centre.y, spot.z));
        double dx = there.xOffset() - here.xOffset(), dz = there.zOffset() - here.zOffset(), away = Math.hypot(dx, dz), rim = RIM * scale, edge = EDGE * scale;
        if (!Double.isFinite(away)) {
            return;
        }
        // Back from the spot to the radar.
        double ux = away < 1e-6 ? 1 : -dx / away, uz = away < 1e-6 ? 0 : -dz / away;
        double blocks = Math.hypot(spot.x - centre.x, spot.z - centre.z);
        double strength = Mth.lerp(Mth.clamp((blocks - NEAR) / (FAR - NEAR), 0, 1), 1, WEAKEST);
        double seconds = (level.getGameTime() % 72000 + partial) / 20;
        // From 0 to 1 as the spot comes in over the rim: then the waves go out all round it.
        double inside = smooth((rim - away) / (0.3 * rim));
        double first = Math.max(0, away - rim);

        for (int wave = 0; wave < WAVES; wave++) {
            double age = Mth.frac(seconds / SECONDS + (double) wave / WAVES), from = first + age * REACH * rim;
            double alpha = 0.85 * strength * smooth(age / 0.1) * Math.pow(1 - age, 1.3);
            double half = Mth.lerp(inside, Math.min(Math.PI, 0.85 * rim / Math.max(1e-6, from)), Math.PI);
            double thick = (0.035 + 0.035 * age) * rim;
            double[][] last = null;
            for (int i = 0; i <= PIECES; i++) {
                double across = 2.0 * i / PIECES - 1, turn = across * half, sin = Math.sin(turn), cos = Math.cos(turn);
                double wx = ux * cos - uz * sin, wz = ux * sin + uz * cos;
                // The wave is ragged, differently all along it and all the time; the ends of one all round meet.
                double ragged = inside > 0 ? Math.sin(turn * 5 + wave * 2 + seconds * 2) : Math.sin(across * 11 + wave * 2 + seconds * 2.3)
                        + 0.6 * Math.sin(across * 23 - wave - seconds * 3.1);
                double out = from + 0.014 * rim * ragged, broad = Mth.lerp(inside, smooth((1 - Math.abs(across)) / 0.6), 1);
                double[][] now = new double[3][];
                for (int side = 0; side < 3; side++) {
                    double reach = Math.max(0, out + (side - 1) * thick), x = dx + wx * reach, z = dz + wz * reach, off = Math.hypot(x, z);
                    // What would be past the edge is drawn in onto it.
                    double in = Math.min(1, edge / Math.max(1e-6, off));
                    now[side] = new double[] {cx + x * in, cz + z * in, side == 1 ? alpha * broad * smooth((edge - off) / (0.1 * edge)) : 0};
                }
                if (last != null) {
                    strip(screen, last, now);
                }
                last = now;
            }
        }
        // And a glow along the rim on that side, swelling with them.
        double glow = (1 - inside) * strength * (0.3 + 0.12 * Math.sin(seconds * Math.PI * 2 * WAVES / SECONDS)), width = 0.75;
        double[][] last = null;
        for (int i = 0; i <= PIECES && glow > 0; i++) {
            double across = 2.0 * i / PIECES - 1, sin = Math.sin(across * width), cos = Math.cos(across * width);
            double wx = -(ux * cos - uz * sin), wz = -(ux * sin + uz * cos), alpha = glow * smooth(1 - Math.abs(across));
            double[][] now = {{cx + wx * edge * 0.72, cz + wz * edge * 0.72, 0}, {cx + wx * edge * 0.97, cz + wz * edge * 0.97, alpha},
                    {cx + wx * edge, cz + wz * edge, 0}};
            if (last != null) {
                strip(screen, last, now);
            }
            last = now;
        }
    }

    /** Two quads between two rows of three points, each x, z and alpha. */
    private static void strip(Screen screen, double[][] a, double[][] b) {
        for (int i = 0; i < 2; i++) {
            if (a[i][2] <= 0 && a[i + 1][2] <= 0 && b[i][2] <= 0 && b[i + 1][2] <= 0) {
                continue;
            }
            for (double[] p : new double[][] {a[i], a[i + 1], b[i + 1], b[i]}) {
                screen.point(p[0], p[1], (float) p[2]);
            }
        }
    }

    private static double smooth(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
