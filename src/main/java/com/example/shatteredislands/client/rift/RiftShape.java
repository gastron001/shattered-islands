package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.ShatteredIslands;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The look of a rift, drawn at any stage: overlapping panes of glass shattered in 3D around one
 * centre, glowing cracks running out of the centre, and a bright core. The glass is a window into
 * far-away space (textures/environment/rift_space.png): what shows through it depends on the
 * direction you look, so the stars stay put as you move, not with the shards.
 *
 * <p>Every part can be dialled in or out ({@link State}), so the same shape can show a few thin
 * cracks spreading, the collapse, and the finished rift.
 *
 * <p>Magic streams through a rift one way only ({@link #streaming}): the overworld's rifts suck it in,
 * drawing it up from the land around in glowing streaks that spiral faster and faster into the centre,
 * and the light in their cracks runs inwards; the Shattered Islands' rift pours it out again, streaks
 * shooting out of the centre and slowing as they spread, its cracks' light running outwards. (Which is
 * why the sword took so long to reach our world, against the stream, and the way back is a step.)
 */
public final class RiftShape {
    private static final ResourceLocation INSIDE =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/environment/rift_space.png");

    /** Size of the biggest pane, before {@code scale}. */
    private static final float HEIGHT = 30;
    private static final float WIDTH = 13;
    /**
     * The overlapping shattered panes, all through the same centre: turn around the vertical axis,
     * lean back, roll (degrees), and size compared to the biggest.
     */
    private static final float[][] PANES = {
            {35, 8, 0, 1.0f},
            {110, -20, 30, 0.85f},
            {-25, 40, -55, 0.7f},
            {70, 65, 80, 0.55f},
    };
    /** How far the shards fly apart: 1 = barely, higher = more. */
    private static final float SPREAD = 2.2f;

    /**
     * How much of each part to draw.
     *
     * @param crackProgress 0 to 1: cracks appear one after another and grow; at 1 all are full length
     * @param crackReach    0 to 1: share of every crack shown, measured from the centre (for pulling them back in)
     * @param crackWidth    thickness of the cracks, 1 = normal
     * @param crackGlow     brightness of the cracks, 1 = normal
     * @param shards        0 to 1: the shattered glass, growing and flying apart out of the centre
     * @param coreSize      size of the bright centre, 1 = normal
     * @param coreGlow      brightness of the bright centre, 1 = normal
     * @param fade          overall strength, 0 to 1
     */
    public record State(float crackProgress, float crackReach, float crackWidth, float crackGlow,
                        float shards, float coreSize, float coreGlow, float fade) {
        public static final State OPEN = new State(1, 1, 1, 1, 1, 1, 1, 1);

        public State withFade(float fade) {
            return new State(crackProgress, crackReach, crackWidth, crackGlow, shards, coreSize, coreGlow, fade);
        }
    }

    /** One flat pane before it shatters: its axes in the world and its size. */
    private record Pane(Vector3f right, Vector3f up, Vector3f normal, float width, float height) {
        /** A point given in pane coordinates (across, up, out of the pane), as an offset from the centre. */
        Vector3f at(float across, float up, float out) {
            return new Vector3f(right).mul(across).fma(up, this.up).fma(out, normal);
        }
    }

    /**
     * One piece of glass. {@code flat} is its outline in pane coordinates (x across, y up). It is
     * moved {@code push} out of the pane, {@code slide} within it, and turned around its own centre.
     */
    private record Shard(Pane pane, float[][] flat, float cx, float cy, float push, float slideX, float slideY,
                         Vector3f axis, float angle, float phase, float shade) {}

    /**
     * A glowing crack line: points as offsets from the centre, with its width at each point.
     * {@code startDistance} is how far along its main crack it branches off ({@code 0} for a main
     * crack), {@code mainLength} that main crack's length, {@code reveal} when it starts to appear (0 to 1).
     */
    private record Crack(List<Vector3f> points, List<Float> widths, float startDistance, float mainLength, float reveal) {}

    /** A streak of magic in the stream: its way out from the centre, how far it reaches, its pace and its turn. */
    private record Mote(Vector3f direction, float reach, float speed, float phase, float swirl, float width) {}

    private static final int MOTES = 60;
    /** How bright the stream's streaks are at full strength. */
    private static final float STREAM_BRIGHTNESS = 0.6f;
    /** Streak length, as a share of its whole journey. */
    private static final float TAIL = 0.07f;

    private final float scale;
    /** 1: the light in the cracks runs outwards (and the stream pours out); -1: inwards. */
    private float flowSign = 1;
    private boolean inward;
    private final List<Mote> motes = new ArrayList<>();
    private final List<Pane> panes = new ArrayList<>();
    private final List<Shard> shards = new ArrayList<>();
    private final List<Crack> cracks = new ArrayList<>();

    /**
     * @param seed       picks the pattern of shards and cracks
     * @param scale      size, 1 = the biggest pane is {@value #HEIGHT} blocks tall
     * @param crackCount how many cracks run out of the centre
     * @param spin       turns the whole arrangement around the vertical axis, in degrees
     */
    public RiftShape(long seed, float scale, int crackCount, float spin) {
        this.scale = scale;
        Random random = new Random(seed);
        for (float[] spec : PANES) {
            Quaternionf turn = new Quaternionf().rotateY((spec[0] + spin) * Mth.DEG_TO_RAD)
                    .rotateX(-spec[1] * Mth.DEG_TO_RAD).rotateZ(spec[2] * Mth.DEG_TO_RAD);
            Pane pane = new Pane(new Vector3f(1, 0, 0).rotate(turn), new Vector3f(0, 1, 0).rotate(turn),
                    new Vector3f(0, 0, 1).rotate(turn), WIDTH * spec[3], HEIGHT * spec[3]);
            panes.add(pane);
            buildShards(random, pane);
        }
        buildCracks(random, crackCount, new Random(seed * 31 + 7));
    }

    /**
     * Sets which way magic streams through this rift: {@code inward}, drawn in from all round and mostly from
     * below (an overworld rift, over the land it drains), or out, flung mostly sideways and up (the islands').
     */
    public RiftShape streaming(boolean inward, long seed) {
        this.inward = inward;
        this.flowSign = inward ? -1 : 1;
        motes.clear();
        Random random = new Random(seed * 13 + 5);
        for (int i = 0; i < MOTES; i++) {
            float a = random.nextFloat() * Mth.TWO_PI;
            float y = random.nextFloat() * 2 - 1;
            y = inward ? -Math.abs(y) * 0.9f + 0.25f * random.nextFloat() : y * 0.55f + 0.15f;
            float flat = Mth.sqrt(Math.max(0, 1 - y * y));
            Vector3f direction = new Vector3f(Mth.cos(a) * flat, y, Mth.sin(a) * flat).normalize();
            motes.add(new Mote(direction, 40 + random.nextFloat() * 45, 0.12f + random.nextFloat() * 0.1f,
                    random.nextFloat(), (random.nextFloat() < 0.5f ? -1 : 1) * (1.2f + random.nextFloat() * 1.6f),
                    0.25f + random.nextFloat() * 0.35f));
        }
        return this;
    }

    // ---- Shape ----------------------------------------------------------------------------------

    /** Radial lines out of the impact point, crossed by uneven rings: the usual broken-glass web. */
    private void buildShards(Random random, Pane pane) {
        // Smaller panes break into fewer pieces.
        int spokes = Math.max(5, Math.round(8 * pane.height() / HEIGHT));
        // Each ring much farther out than the one before: small pieces in the middle, big ones outside.
        float[] rings = {0, 0.1f, 0.27f, 0.56f, 1.0f};
        float[] spokeAngle = new float[spokes];
        for (int k = 0; k < spokes; k++) {
            spokeAngle[k] = (k + (random.nextFloat() - 0.5f) * 0.6f) / spokes * Mth.TWO_PI;
        }
        float[][][] grid = new float[rings.length][spokes][2];
        for (int j = 0; j < rings.length; j++) {
            for (int k = 0; k < spokes; k++) {
                float r = rings[j] * (j == 0 ? 0 : 0.85f + random.nextFloat() * 0.3f);
                float a = spokeAngle[k] + (j == 0 ? 0 : (random.nextFloat() - 0.5f) * 0.25f);
                grid[j][k][0] = Mth.cos(a) * r * pane.width() / 2;
                grid[j][k][1] = Mth.sin(a) * r * pane.height() / 2;
            }
        }
        for (int j = 0; j + 1 < rings.length; j++) {
            float out = j / (float) (rings.length - 2);  // 0 at the centre, 1 at the outer ring
            for (int k = 0; k < spokes; k++) {
                int k2 = (k + 1) % spokes;
                // The outer pieces are partly missing, so the outline is ragged.
                if (random.nextFloat() < out * out * 0.25f) {
                    continue;
                }
                if (j == 0) {
                    addShard(random, pane, new float[][]{grid[0][k], grid[1][k], grid[1][k2]}, out);
                } else if (j >= 2 && random.nextFloat() < 0.3f) {
                    // A few of the big outer cells break once more along a diagonal.
                    addShard(random, pane, new float[][]{grid[j][k], grid[j + 1][k], grid[j + 1][k2]}, out);
                    addShard(random, pane, new float[][]{grid[j][k], grid[j + 1][k2], grid[j][k2]}, out);
                } else {
                    addShard(random, pane, new float[][]{grid[j][k], grid[j + 1][k], grid[j + 1][k2], grid[j][k2]}, out);
                }
            }
        }
    }

    private void addShard(Random random, Pane pane, float[][] corners, float out) {
        float cx = 0, cy = 0;
        for (float[] c : corners) {
            cx += c[0];
            cy += c[1];
        }
        cx /= corners.length;
        cy /= corners.length;
        // Shrink towards the centre a little, leaving thin gaps between neighbours.
        float shrink = 0.88f - random.nextFloat() * 0.06f;
        float[][] flat = new float[corners.length][2];
        for (int i = 0; i < corners.length; i++) {
            flat[i][0] = cx + (corners[i][0] - cx) * shrink;
            flat[i][1] = cy + (corners[i][1] - cy) * shrink;
        }
        float spread = (0.3f + out * 2.2f) * SPREAD;
        Vector3f axis = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f);
        if (axis.lengthSquared() < 1e-4f) {
            axis.set(0, 1, 0);
        }
        axis.normalize();
        // Outer shards also fly outwards within the pane.
        float outwards = out * (0.12f + random.nextFloat() * 0.12f) * SPREAD;
        shards.add(new Shard(pane, flat, cx, cy,
                (random.nextFloat() - 0.5f) * 2.2f * spread,
                cx * outwards, cy * outwards,
                axis, (random.nextFloat() - 0.5f) * (0.6f + out * 1.6f),
                random.nextFloat() * Mth.TWO_PI, 0.7f + random.nextFloat() * 0.3f));
    }

    /**
     * Jagged, branching cracks starting at the centre and running out in every direction. Each
     * gets its own moment to appear, so while they form, there are more and more of them.
     */
    private void buildCracks(Random random, int count, Random timing) {
        for (int i = 0; i < count; i++) {
            Pane pane = panes.get(i % panes.size());
            float perPane = (float) count / panes.size();
            float a = (i / panes.size() + random.nextFloat() * 0.8f) / perPane * Mth.TWO_PI;
            Vector3f direction = pane.at(Mth.cos(a) * 1.4f, Mth.sin(a), (random.nextFloat() - 0.5f) * 0.9f).normalize();
            float length = 22 + random.nextFloat() * 25;
            // The first one appears at once, the last ones at about two thirds of the way.
            float reveal = i == 0 ? 0 : (float) Math.pow(timing.nextFloat(), 1.4) * 0.65f;
            growCrack(random, new Vector3f(), direction, length, 0.5f, 0, length, reveal, 2);
        }
    }

    private void growCrack(Random random, Vector3f start, Vector3f direction, float length, float width,
                           float startDistance, float mainLength, float reveal, int branchesLeft) {
        List<Vector3f> points = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        Vector3f position = new Vector3f(start);
        Vector3f heading = new Vector3f(direction);
        points.add(new Vector3f(position));
        widths.add(width);
        float travelled = 0;
        while (travelled < length) {
            float step = 0.8f + random.nextFloat() * 1.6f;
            // Zigzag: turn sharply now and then, back towards the main direction otherwise.
            Vector3f wobble = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f)
                    .mul(random.nextFloat() < 0.3f ? 1.4f : 0.6f);
            heading.add(wobble).normalize().lerp(direction, 0.35f).normalize();
            position.fma(step, heading);
            travelled += step;
            points.add(new Vector3f(position));
            widths.add(width * Math.max(0, 1 - travelled / length));
            if (branchesLeft > 0 && travelled < length * 0.75f && random.nextFloat() < 0.18f) {
                Vector3f side = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f)
                        .normalize().mul(0.9f).add(heading).normalize();
                growCrack(random, position, side, (length - travelled) * (0.35f + random.nextFloat() * 0.35f),
                        widths.get(widths.size() - 1) * 0.8f, startDistance + travelled, mainLength, reveal,
                        branchesLeft - 1);
            }
        }
        cracks.add(new Crack(points, widths, startDistance, mainLength, reveal));
    }

    // ---- Drawing --------------------------------------------------------------------------------

    /**
     * Draws the rift with its centre at {@code centre}, an offset from the camera.
     *
     * @param eye the camera, as an offset from the rift's centre
     */
    public void render(Vector3f centre, Vector3f eye, float time, State state) {
        if (state.fade() <= 0.003f) {
            return;
        }
        // Work in the shape's own size; scaling keeps directions, so the view into space is unchanged.
        Matrix4f matrix = new Matrix4f().translate(centre).scale(scale);
        Vector3f localEye = new Vector3f(eye).div(scale);
        float fade = state.fade();

        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        Tesselator tesselator = Tesselator.getInstance();

        List<Vector3f[]> placed = new ArrayList<>(shards.size());
        if (state.shards() > 0.002f) {
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, INSIDE);
            BufferBuilder glass = tesselator.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
            float glassAlpha = fade * Mth.sqrt(Math.min(1, state.shards()));
            for (Shard shard : shards) {
                Vector3f[] corners = place(shard, time, state.shards());
                placed.add(corners);
                for (int i = 1; i + 1 < corners.length; i++) {
                    glassTriangle(glass, matrix, localEye, corners[0], corners[i], corners[i + 1], shard.shade(), glassAlpha, 2);
                }
            }
            draw(glass);
        }

        // Everything that glows is added on top.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder glow = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float pulse = 0.8f + 0.2f * Mth.sin(time * 2.1f) * Mth.sin(time * 0.7f + 1);
        float rimAlpha = fade * Math.min(1, state.shards());
        for (Vector3f[] corners : placed) {
            shardRim(glow, matrix, corners, 0.55f, 0.75f, 0.35f, 1.0f, 0.5f * pulse * rimAlpha);
            shardRim(glow, matrix, corners, 0.13f, 1.0f, 0.85f, 1.0f, 0.95f * rimAlpha);
        }
        float crackAlpha = fade * state.crackGlow();
        for (Crack crack : cracks) {
            float grow = Mth.clamp((state.crackProgress() - crack.reveal()) / Math.max(1e-3f, 1 - crack.reveal()), 0, 1);
            // Ease out: a crack shoots out quickly, then creeps.
            grow = 1 - (1 - grow) * (1 - grow);
            float limit = crack.mainLength() * grow * state.crackReach();
            if (limit <= crack.startDistance()) {
                continue;
            }
            crackRibbon(glow, matrix, localEye, crack, time, limit, 4.0f * state.crackWidth(), 0.6f, 0.15f, 0.95f, 0.35f * crackAlpha);
            crackRibbon(glow, matrix, localEye, crack, time, limit, 1.0f * state.crackWidth(), 1.0f, 0.85f, 1.0f, 0.95f * crackAlpha);
        }
        if (state.coreSize() > 0.002f && state.coreGlow() > 0.002f) {
            core(glow, matrix, localEye, time, state.coreSize(), Math.min(1, fade * state.coreGlow()));
        }
        draw(glow);

        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /**
     * The stream of magic (see {@link #streaming}), on top of the rift; {@code strength} from 0 to 1. Nothing if
     * the rift was given no stream.
     */
    public void renderStream(Vector3f centre, Vector3f eye, float time, float strength) {
        if (strength <= 0.003f || motes.isEmpty()) {
            return;
        }
        Matrix4f matrix = new Matrix4f().translate(centre).scale(scale);
        Vector3f localEye = new Vector3f(eye).div(scale);
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Vector3f side = new Vector3f();
        for (Mote mote : motes) {
            float u = (time * mote.speed() + mote.phase()) % 1;
            Vector3f head = streamPoint(mote, u), tail = streamPoint(mote, Math.max(0, u - TAIL));
            // Seen only on its way: in from nothing far out, gone into the core (or out of it, fading away).
            float near = 1 - streamDistance(u);
            float alpha = STREAM_BRIGHTNESS * strength * Mth.sin(Mth.PI * u) * (0.35f + 0.65f * near);
            if (alpha <= 0.004f) {
                continue;
            }
            new Vector3f(head).sub(tail).cross(new Vector3f(localEye).sub(head), side);
            if (side.lengthSquared() < 1e-8f) {
                continue;
            }
            side.normalize().mul(mote.width() * (0.6f + 0.6f * near));
            buffer.addVertex(matrix, head.x + side.x, head.y + side.y, head.z + side.z).setColor(1f, 0.85f, 1f, alpha);
            buffer.addVertex(matrix, head.x - side.x, head.y - side.y, head.z - side.z).setColor(1f, 0.85f, 1f, alpha);
            buffer.addVertex(matrix, tail.x, tail.y, tail.z).setColor(0.55f, 0.15f, 1f, 0);
            buffer.addVertex(matrix, tail.x, tail.y, tail.z).setColor(0.55f, 0.15f, 1f, 0);
        }
        draw(buffer);
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /**
     * How far out a streak is (0 at the centre, 1 at its far end) at {@code u} of its journey: drawn in, it
     * creeps at first and is pulled ever faster to the centre; poured out, it shoots out and slows.
     */
    private float streamDistance(float u) {
        float t = inward ? u : 1 - u;
        return 1 - (float) Math.pow(t, 1.8);
    }

    /** Where a streak is at {@code u} of its journey: along its way, spiralling tighter near the centre. */
    private Vector3f streamPoint(Mote mote, float u) {
        float d = streamDistance(u);
        float radius = 2 + (mote.reach() - 2) * d;
        float turn = mote.swirl() * (1 - d) * (1 - d);
        Vector3f dir = mote.direction();
        float c = Mth.cos(turn), sn = Mth.sin(turn);
        return new Vector3f(dir.x * c - dir.z * sn, dir.y, dir.x * sn + dir.z * c).mul(radius);
    }

    private static void draw(BufferBuilder buffer) {
        MeshData mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    /** Corners of a shard, now, as offsets from the centre. {@code amount} 0 to 1 grows it out of the centre. */
    private static Vector3f[] place(Shard shard, float time, float amount) {
        float sway = Mth.sin(time * 0.45f + shard.phase());
        Quaternionf turn = new Quaternionf().rotateAxis(shard.angle() * amount * (1 + 0.12f * sway), shard.axis());
        Pane pane = shard.pane();
        Vector3f centre = pane.at((shard.cx() + shard.slideX()) * amount, (shard.cy() + shard.slideY()) * amount,
                (shard.push() + 0.08f * Mth.sin(time * 0.6f + shard.phase() * 2)) * amount);
        float[][] flat = shard.flat();
        Vector3f[] corners = new Vector3f[flat.length];
        for (int i = 0; i < flat.length; i++) {
            corners[i] = pane.at((flat[i][0] - shard.cx()) * amount, (flat[i][1] - shard.cy()) * amount, 0)
                    .rotate(turn).add(centre);
        }
        return corners;
    }

    /**
     * A triangle of glass showing the part of space seen through it from the camera: each corner
     * gets the texture spot for the direction from the eye to that corner.
     */
    private static void glassTriangle(BufferBuilder buffer, Matrix4f matrix, Vector3f eye,
                                      Vector3f a, Vector3f b, Vector3f c, float shade, float alpha, int splits) {
        if (splits > 0) {
            // Smaller triangles, so the view through big shards stays right up close.
            Vector3f ab = new Vector3f(a).add(b).mul(0.5f);
            Vector3f bc = new Vector3f(b).add(c).mul(0.5f);
            Vector3f ca = new Vector3f(c).add(a).mul(0.5f);
            glassTriangle(buffer, matrix, eye, a, ab, ca, shade, alpha, splits - 1);
            glassTriangle(buffer, matrix, eye, ab, b, bc, shade, alpha, splits - 1);
            glassTriangle(buffer, matrix, eye, ca, bc, c, shade, alpha, splits - 1);
            glassTriangle(buffer, matrix, eye, ab, bc, ca, shade, alpha, splits - 1);
            return;
        }
        float[] ua = spaceUv(eye, a), ub = spaceUv(eye, b), uc = spaceUv(eye, c);
        // Keep the triangle on one side of the picture's left/right seam (the texture repeats).
        float max = Math.max(ua[0], Math.max(ub[0], uc[0]));
        for (float[] uv : new float[][]{ua, ub, uc}) {
            if (max - uv[0] > 0.5f) {
                uv[0] += 1;
            }
        }
        buffer.addVertex(matrix, a.x, a.y, a.z).setUv(ua[0], ua[1]).setColor(shade, shade, shade, alpha);
        buffer.addVertex(matrix, b.x, b.y, b.z).setUv(ub[0], ub[1]).setColor(shade, shade, shade, alpha);
        buffer.addVertex(matrix, c.x, c.y, c.z).setUv(uc[0], uc[1]).setColor(shade, shade, shade, alpha);
    }

    /** Texture spot in rift_space.png for the direction from the eye to p. Must match tools/make_rift_sky.py. */
    private static float[] spaceUv(Vector3f eye, Vector3f p) {
        float dx = p.x - eye.x, dy = p.y - eye.y, dz = p.z - eye.z;
        float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-4f) {
            return new float[]{0.5f, 0.5f};
        }
        float u = (float) (Math.atan2(dx, -dz) / (2 * Math.PI) + 0.5);
        float v = (float) (Math.acos(Mth.clamp(dy / length, -1, 1)) / Math.PI);
        return new float[]{u, v};
    }

    /** A glowing band just inside a shard's edges: bright at the edge, fading inwards. */
    private static void shardRim(BufferBuilder buffer, Matrix4f matrix, Vector3f[] corners, float width,
                                 float r, float g, float b, float alpha) {
        Vector3f middle = new Vector3f();
        for (Vector3f c : corners) {
            middle.add(c);
        }
        middle.div(corners.length);
        for (int i = 0; i < corners.length; i++) {
            Vector3f a = corners[i];
            Vector3f c = corners[(i + 1) % corners.length];
            Vector3f aIn = new Vector3f(middle).sub(a);
            Vector3f cIn = new Vector3f(middle).sub(c);
            aIn.mul(Math.min(1, width / Math.max(aIn.length(), 1e-3f)));
            cIn.mul(Math.min(1, width / Math.max(cIn.length(), 1e-3f)));
            buffer.addVertex(matrix, a.x, a.y, a.z).setColor(r, g, b, alpha);
            buffer.addVertex(matrix, c.x, c.y, c.z).setColor(r, g, b, alpha);
            buffer.addVertex(matrix, c.x + cIn.x, c.y + cIn.y, c.z + cIn.z).setColor(r, g, b, 0f);
            buffer.addVertex(matrix, a.x + aIn.x, a.y + aIn.y, a.z + aIn.z).setColor(r, g, b, 0f);
        }
    }

    /**
     * A crack as a ribbon turned towards the camera, bright along its middle, with light running
     * outwards. Only the part up to {@code limit} (distance along its main crack) is drawn.
     */
    private void crackRibbon(BufferBuilder buffer, Matrix4f matrix, Vector3f eye, Crack crack, float time,
                                    float limit, float widthScale, float r, float g, float b, float alpha) {
        List<Vector3f> points = crack.points();
        float along = crack.startDistance();
        Vector3f side = new Vector3f();
        Vector3f toEye = new Vector3f();
        for (int i = 0; i + 1 < points.size() && along < limit; i++) {
            Vector3f p0 = points.get(i);
            Vector3f p1 = points.get(i + 1);
            float length = p0.distance(p1);
            float w0 = crack.widths().get(i) * widthScale;
            float w1 = crack.widths().get(i + 1) * widthScale;
            if (along + length > limit) {
                // The growing tip: stop part way along this segment.
                float t = (limit - along) / length;
                p1 = new Vector3f(p0).lerp(p1, t);
                w1 = Mth.lerp(t, w0, w1);
                length *= t;
            }
            float a0 = alpha * flow(time, along);
            float a1 = alpha * flow(time, along + length);
            along += length;
            eye.sub(p0, toEye);
            new Vector3f(p1).sub(p0).cross(toEye, side);
            if (side.lengthSquared() < 1e-6f) {
                continue;
            }
            side.normalize();
            for (int s = -1; s <= 1; s += 2) {
                buffer.addVertex(matrix, p0.x, p0.y, p0.z).setColor(r, g, b, a0);
                buffer.addVertex(matrix, p1.x, p1.y, p1.z).setColor(r, g, b, a1);
                buffer.addVertex(matrix, p1.x + side.x * w1 * s, p1.y + side.y * w1 * s, p1.z + side.z * w1 * s).setColor(r, g, b, 0f);
                buffer.addVertex(matrix, p0.x + side.x * w0 * s, p0.y + side.y * w0 * s, p0.z + side.z * w0 * s).setColor(r, g, b, 0f);
            }
        }
    }

    /** Brightness along a crack: waves of light run outwards from the centre. */
    /** The light running along a crack: outwards, or inwards for a rift that sucks magic in. */
    private float flow(float time, float distance) {
        return 0.55f + 0.45f * Mth.sin(distance * 0.45f - flowSign * time * 3.0f);
    }

    /** The bright centre, a soft glowing disc turned to the camera. */
    private static void core(BufferBuilder buffer, Matrix4f matrix, Vector3f eye, float time, float size, float alpha) {
        Vector3f forward = new Vector3f(eye).normalize();
        Vector3f across = new Vector3f(0, 1, 0).cross(forward);
        if (across.lengthSquared() < 1e-6f) {
            across.set(1, 0, 0);
        }
        across.normalize();
        Vector3f up = new Vector3f(forward).cross(across).normalize();
        float radius = (4f + 0.5f * Mth.sin(time * 1.7f)) * size;
        int steps = 16;
        for (int i = 0; i < steps; i++) {
            float a0 = i / (float) steps * Mth.TWO_PI;
            float a1 = (i + 1) / (float) steps * Mth.TWO_PI;
            Vector3f e0 = new Vector3f(across).mul(Mth.cos(a0) * radius).fma(Mth.sin(a0) * radius, up);
            Vector3f e1 = new Vector3f(across).mul(Mth.cos(a1) * radius).fma(Mth.sin(a1) * radius, up);
            buffer.addVertex(matrix, 0, 0, 0).setColor(1f, 0.9f, 1f, 0.9f * alpha);
            buffer.addVertex(matrix, 0, 0, 0).setColor(1f, 0.9f, 1f, 0.9f * alpha);
            buffer.addVertex(matrix, e1.x, e1.y, e1.z).setColor(0.7f, 0.2f, 1f, 0f);
            buffer.addVertex(matrix, e0.x, e0.y, e0.z).setColor(0.7f, 0.2f, 1f, 0f);
        }
    }

    // ---- Points for particles -------------------------------------------------------------------

    /** A random point on one of the panes, as an offset from the centre. */
    public Vector3f randomPanePoint(RandomSource random) {
        Pane pane = panes.get(random.nextInt(panes.size()));
        return pane.at((random.nextFloat() - 0.5f) * pane.width() * 0.6f, (random.nextFloat() - 0.5f) * pane.height() * 0.6f, 0)
                .mul(scale);
    }

    /** A random point on one of the cracks, as an offset from the centre. */
    public Vector3f randomCrackPoint(RandomSource random) {
        Crack crack = cracks.get(random.nextInt(cracks.size()));
        return new Vector3f(crack.points().get(random.nextInt(crack.points().size()))).mul(scale);
    }
}
