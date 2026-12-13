package com.example.shatteredislands.client.world;

import com.example.shatteredislands.world.FogFloor;
import com.example.shatteredislands.world.StaticSpot;
import com.example.shatteredislands.world.StaticSpotPayload;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The static spot (see StaticSpot) as this client knows it, once it has appeared: a hole in the fog
 * sea under the islands, down to the void. Only to the eye: VoidFog leaves it out of its sheets and
 * keeps the distance fog from closing in there, but the bottom of the fog still catches whoever
 * falls (FogFloor). Its edge ripples as {@link StaticSpot.Shape} says, the fog thinning out over the
 * last {@link #SOFT_EDGE} blocks. Under it lies the dark of the void ({@link #drawVoid}), which the
 * distance fog does not cover.
 *
 * <p>How far it is open is the server's to say, the same for every player (StaticSpot#FADE_FROM):
 * shut until someone comes near, the nearer the wider.
 */
public final class StaticSpotClient {
    public static final float SOFT_EDGE = 2.5f;
    /** Points round the void's edge, and how far under the bottom of the fog it lies. */
    private static final int SEGMENTS = 192;
    private static final float VOID_BELOW = 16;
    /** The void's colour. */
    private static final float R = 0.01f, G = 0.01f, B = 0.02f;

    private static StaticSpotPayload spot;
    private static StaticSpot.Shape shape;
    /** How far open the spot is for this camera, 0 (not to be seen) to 1 (full size); see {@link #update}. */
    private static double open;
    private static float target;
    private static long lastUpdate;
    /** The open spot's edge this frame, at {@link #TABLE} even steps round it (worked out once a frame, see {@link #update}). */
    private static final int TABLE = 256;
    private static final float[] EDGE = new float[TABLE + 1];

    private StaticSpotClient() {}

    public static void set(StaticSpotPayload payload) {
        if (spot == null || !payload.equals(spot)) {
            open = target = 0;  // another spot (or world): closed until the server says otherwise
        }
        spot = payload.present() ? payload : null;
        shape = payload.present() ? new StaticSpot.Shape(payload.radius(), payload.seed()) : null;
    }

    /** The middle of the spot (at y 0) once it has appeared, else null. */
    public static Vec3 middle() {
        return spot == null ? null : new Vec3(spot.x() + 0.5, 0, spot.z() + 0.5);
    }

    /** How far open the spot is, from the server (StaticSpot#FADE_FROM: the same for every player). */
    public static void setOpen(float value) {
        target = value;
    }

    /**
     * For this frame: eases how far open the spot is towards what the server last said (it says so
     * only now and then), and works out its edge all round, once, for {@link #fog} to look up.
     */
    static void update(double seconds) {
        if (spot == null) {
            open = 0;
            return;
        }
        long now = net.minecraft.Util.getMillis();
        float step = Math.min(1, (now - lastUpdate) / 150f);
        lastUpdate = now;
        open += (target - open) * step;
        if (Math.abs(target - open) < 0.001) {
            open = target;
        }
        if (open > 0) {
            for (int i = 0; i <= TABLE; i++) {
                EDGE[i] = (float) (shape.radius(Math.PI * 2 * i / TABLE, seconds) * open);
            }
        }
    }

    /** The open spot's edge in direction {@code angle} (radians, -pi to pi), from the table. */
    private static float edge(double angle) {
        double at = (angle < 0 ? angle + Math.PI * 2 : angle) / (Math.PI * 2) * TABLE;
        int i = Mth.clamp((int) at, 0, TABLE - 1);
        return Mth.lerp((float) (at - i), EDGE[i], EDGE[i + 1]);
    }

    /** The farthest the open spot reaches from its centre. */
    private static double reach() {
        return (spot.radius() + StaticSpot.WOBBLE) * open;
    }

    /** True if the open spot comes within {@code margin} blocks of the box. */
    static boolean near(double minX, double minZ, double maxX, double maxZ, double margin) {
        if (spot == null || open <= 0) {
            return false;
        }
        double nearX = Mth.clamp(spot.x(), minX, maxX), nearZ = Mth.clamp(spot.z(), minZ, maxZ);
        double reach = reach() + margin;
        return (nearX - spot.x()) * (nearX - spot.x()) + (nearZ - spot.z()) * (nearZ - spot.z()) <= reach * reach;
    }

    /** True if the whole box is inside the open spot, where there is no fog at all. */
    static boolean covers(double minX, double minZ, double maxX, double maxZ) {
        if (spot == null || open <= 0) {
            return false;
        }
        double inner = (spot.radius() - StaticSpot.WOBBLE) * open - SOFT_EDGE;
        if (inner <= 0) {
            return false;
        }
        for (double x : new double[] {minX, maxX}) {
            for (double z : new double[] {minZ, maxZ}) {
                if ((x - spot.x()) * (x - spot.x()) + (z - spot.z()) * (z - spot.z()) >= inner * inner) {
                    return false;
                }
            }
        }
        return true;
    }

    /** How much fog is left at x, z: 0 inside the open spot, 1 outside it, between on its soft edge. */
    static float fog(double x, double z) {
        if (spot == null || open <= 0) {
            return 1;
        }
        double dx = x - spot.x(), dz = z - spot.z();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > reach()) {
            return 1;
        }
        double edge = edge(Math.atan2(dz, dx));
        float t = (float) Mth.clamp((distance - (edge - SOFT_EDGE)) / SOFT_EDGE, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /**
     * Draws the dark of the void under the open spot, {@link #VOID_BELOW} blocks below the bottom of
     * the fog: wider than the hole, so that looking in at a slant shows only dark, while the solid
     * bottom sheet of the fog hides the rest of it. The shader it is drawn with takes no distance fog.
     * The render state is VoidFog's (blending, no depth writes).
     */
    static void drawVoid(Vec3 camera) {
        if (spot == null || open <= 0) {
            return;
        }
        float y = (float) (FogFloor.BOTTOM - VOID_BELOW - camera.y);
        float cx = (float) (spot.x() - camera.x), cz = (float) (spot.z() - camera.z);
        // Far enough past the hole's edge to fill it when seen from the side, down to the void.
        float margin = FogFloor.TOP - FogFloor.BOTTOM + VOID_BELOW;
        Matrix4f matrix = new Matrix4f();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float alpha = (float) Math.min(1, open * 4);
        float previousX = 0, previousZ = 0;
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = Math.PI * 2 * i / SEGMENTS;
            float radius = EDGE[i] + (float) (margin * open);
            float x = cx + (float) Math.cos(angle) * radius, z = cz + (float) Math.sin(angle) * radius;
            if (i > 0) {
                buffer.addVertex(matrix, cx, y, cz).setColor(R, G, B, alpha);
                buffer.addVertex(matrix, previousX, y, previousZ).setColor(R, G, B, alpha);
                buffer.addVertex(matrix, x, y, z).setColor(R, G, B, alpha);
            }
            previousX = x;
            previousZ = z;
        }
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }
}
