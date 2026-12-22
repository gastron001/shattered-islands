package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.boss.RelicColossusRenderer;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.ColossusStrike;
import com.example.shatteredislands.world.depths.DepthsShape;
import com.example.shatteredislands.world.depths.Descent;
import com.example.shatteredislands.world.depths.DescentPayloads;
import com.example.shatteredislands.world.depths.StormShape;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * How the Depths look (see world/depths/Descent): a thick fog, as golden as the one above, that hides the
 * city a few streets off and all of the sky, and closes in on whoever goes near the bounds; a gloom that is
 * the same at every hour; a thinner fog round the cave's mouth (CaveFront); high above, in the light of the opening, the small island with its bridge, and
 * nothing else; and the dark in the cave ({@link #SHEETS} black sheets across it, seen from outside),
 * through which only the colossus' eye shines.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class DepthsView {
    /** How far one sees, in blocks, and how far at the bounds. */
    static final float SIGHT = 54, SIGHT_AT_BOUNDS = 20;
    /** The fog's colour. */
    private static final float R = 0.64f, G = 0.55f, B = 0.435f;
    /** The sheets of dark: how many, how far apart, how dark each. */
    private static final int SHEETS = 10;
    private static final float SHEET_STEP = 2.4f, SHEET_ALPHA = 0.5f;
    /** The light of the opening: its height over the ground, and its radius. */
    private static final float LIGHT_HEIGHT = 96, LIGHT_RADIUS = 46;
    private static final int SEGMENTS = 48;

    /** The island above is drawn this much nearer than it is, so that what really is there does not hide it. */
    private static final float ISLAND_NEARER = 0.56f;

    /** How high over the arena the small island is, and how it is turned. */
    private static int islandHeight, islandQuarters;
    /** What of it can be seen from below, four corners a face: x, y, z from its middle, and how light it is. */
    private static float[] island;
    /** The dark's pieces, per sheet: the left, right, lower and upper edge of each, from the arena's middle. */
    private static float[][] darkness;

    /** The player's own arena, if they are in one: the block their feet landed in. */
    private static BlockPos middle;
    /** Sight the cutscene asks for; below 0, none. */
    private static float sight = -1;
    /** How far open the colossus' eye is, and was a tick ago, and whether it is opening. */
    private static float eye = 1, eyeBefore = 1;
    private static boolean opening;

    private DepthsView() {}

    /** From the server: the player is in this arena now, or in none. */
    public static void arena(DescentPayloads.Arena payload) {
        middle = payload.middle().orElse(null);
        islandHeight = payload.island();
        CaveFront.forget();
        RemainsView.clear();
        if (islandQuarters != payload.quarters()) {
            islandQuarters = payload.quarters();
            island = null;
        }
        ColossusFightView.clear();
        if (middle == null) {
            DescentCutscene.stop();
        } else if (payload.landing()) {
            DescentCutscene.land(middle);
        }
    }

    /** Whether the camera is in the Depths. */
    public static boolean active() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && Descent.inDepths(minecraft.level, minecraft.gameRenderer.getMainCamera().getPosition().y);
    }

    /** Whether something at height {@code y} is down in the Depths while the camera is above them, with the fog between. */
    public static boolean hidden(double cameraY, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && Descent.inDepths(minecraft.level, y) && !Descent.inDepths(minecraft.level, cameraY);
    }

    /** Whether the player is falling to or is in an arena, where the bottom of the fog does not catch them. */
    public static boolean descending() {
        return middle != null || DescentCutscene.active();
    }

    static BlockPos middle() {
        return middle;
    }

    static void setSight(float blocks) {
        sight = blocks;
    }

    static void setEye(float open) {
        eye = eyeBefore = open;
        opening = false;
    }

    static void startEye() {
        opening = true;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        eyeBefore = eye;
        if (opening) {
            // Slowly at first, then wide.
            eye = Math.min(1, eye + 0.012f + eye * 0.16f);
            opening = eye < 1;
        }
    }

    /** Holds the player inside the bounds, gently: pushed back the harder the further out. */
    @SubscribeEvent
    static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre event) {
        if (middle == null || DescentCutscene.active() || !(event.getEntity() instanceof LocalPlayer player)
                || player != Minecraft.getInstance().player || player.isSpectator()) {
            return;
        }
        if (ColossusFightView.fighting() && player.getAbilities().flying && !player.isCreative()) {
            // Not in the fight, by whatever means (as Descent has it).
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        if (StormView.on()) {
            StormView.hold(player);
            return;
        }
        if (!Descent.inDepths(player.level(), player.getY())) {
            return;
        }
        double dx = player.getX() - middle.getX() - 0.5, dz = player.getZ() - middle.getZ() - 0.5;
        // In the fight, no further than its arena: the plaza, or the ruins it leapt into.
        boolean fighting = ColossusFightView.fighting(), outside = ColossusFightView.outside();
        Vec3 arena = ColossusStrike.arenaMiddle(outside);
        double past = fighting ? Math.hypot(dx - arena.x, dz - arena.z) - ColossusStrike.arenaBound(outside)
                : DepthsShape.beyond(dx, dz, ColossusFightView.won() || RemainsView.there());
        StormShape remains = fighting ? null : RemainsView.shape();
        boolean onWay = remains != null && remains.past(dx, dz) < past;
        past = onWay ? remains.past(dx, dz) : past;
        Vec3 push = Vec3.ZERO;
        if (past > 0) {
            Vec3 in = onWay ? remains.onWay(dx, dz).subtract(dx, 0, dz).normalize() : fighting ? new Vec3(arena.x - dx, 0, arena.z - dz).normalize()
                    : new Vec3(-dx, 0, Mth.clamp(dz, DepthsShape.LAIR_Z, 0) - dz).normalize();
            push = in.scale(Math.min(0.5, 0.1 + past * 0.12));
        }
        push = push.add(HuntView.push(dx, dz));
        double high = player.getY() - (middle.getY() + (fighting ? 30 : 76));
        if (high > 0) {
            push = push.add(0, -Math.min(0.5, 0.1 + high * 0.1), 0);
        }
        if (push.lengthSqr() > 0) {
            player.setDeltaMovement(player.getDeltaMovement().add(push));
        }
    }

    // ---- Fog and light ----

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onFogColour(ViewportEvent.ComputeFogColor event) {
        if (active() && event.getCamera().getFluidInCamera() == FogType.NONE) {
            // Greyer in the dust of the colossus' landing.
            float dust = Math.max(RiseScene.dust((float) event.getPartialTick()), FallScene.dust((float) event.getPartialTick()));
            float[] grey = RiseScene.dustColour();
            event.setRed(Mth.lerp(dust, R, grey[0]));
            event.setGreen(Mth.lerp(dust, G, grey[1]));
            event.setBlue(Mth.lerp(dust, B, grey[2]));
        } else if (FallScene.active() || StormView.on()) {
            // Down through the clouds with the colossus: their colour, not the gold of the open sky, on what is in them.
            float in = Mth.clamp((com.example.shatteredislands.world.FogFloor.TOP - (float) event.getCamera().getPosition().y) * 0.25f, 0, 1);
            event.setRed(Mth.lerp(in, event.getRed(), 0.82f));
            event.setGreen(Mth.lerp(in, event.getGreen(), 0.72f));
            event.setBlue(Mth.lerp(in, event.getBlue(), 0.55f));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onFog(ViewportEvent.RenderFog event) {
        if (!active() || event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        float far = sightAt(event.getCamera().getPosition());
        event.setNearPlaneDistance(Math.min(3, far * 0.1f));
        event.setFarPlaneDistance(far);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    static float sightAt(Vec3 camera) {
        if (sight >= 0) {
            return sight;
        }
        if (middle == null) {
            return SIGHT;
        }
        // Once the colossus has flattened the ruins it leapt into, the fog over them thins; in the dust it raises, one
        // sees nothing.
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float clearer = ColossusFightView.clearer(partial);
        double dx = camera.x - middle.getX() - 0.5, dz = camera.z - middle.getZ() - 0.5;
        double out = DepthsShape.fromMiddle(dx, dz) - DepthsShape.PLAZA;
        if (clearer > 0) {
            out = Math.min(out, Math.hypot(dx, dz - DepthsShape.SECOND_Z) - (DepthsShape.SECOND_BOUND + 8));
            // And where the storm has torn the city away.
            StormShape torn = StormView.shape() != null ? StormView.shape() : RemainsView.shape();
            if (torn != null) {
                out = Math.min(out, torn.past(dx, dz) - 6);
            }
        }
        float t = (float) Mth.clamp(out / (DepthsShape.BOUND - DepthsShape.PLAZA), 0, 1);
        float far = Mth.lerp(t * t * (3 - 2 * t), SIGHT + clearer, SIGHT_AT_BOUNDS + clearer * 0.5f);
        // In the third phase it closes in a little, before the colossus.
        far = HuntView.sight(partial, far, camera);
        return Mth.lerp(Math.max(RiseScene.dust(partial), FallScene.dust(partial)), far, 2.5f);
    }

    /** The light down here for a block light and a sky light of 0 to 15: dim, ashen, whatever the hour; fires glow. */
    public static void light(int block, int sky, Vector3f colour) {
        // Half the light of the open sky is as good as all of it, or the small island would shade the landing.
        float s = brightness(Math.min(15, sky * 2)), b = brightness(block);
        colour.set(0.10f + 0.42f * s + 1.15f * b, 0.095f + 0.385f * s + 0.78f * b, 0.10f + 0.365f * s + 0.42f * b);
        colour.set(Math.min(1, colour.x), Math.min(1, colour.y), Math.min(1, colour.z));
    }

    private static float brightness(int level) {
        float f = level / 15f;
        return f / (4 - 3 * f);
    }

    // ---- The opening above, the dark in the cave, the eye ----

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || middle == null || !active()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float x = (float) (middle.getX() + 0.5 - camera.x), y = (float) (middle.getY() - camera.y), z = (float) (middle.getZ() + 0.5 - camera.z);
        // The model-view matrix already turns things with the camera at this stage (as in VoidFog).
        Matrix4f matrix = new Matrix4f();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        opening(matrix, x, y, z);
        RenderSystem.defaultBlendFunc();
        island(matrix, x, y, z);
        dark(matrix, x, y, z);
        ColossusFightView.renderGround(matrix, x, y, z, partial);

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        eyes(event, camera, partial);
        HuntView.renderLights(camera, partial);
    }

    /** The hole in the fog far above, golden, and a faint shaft of its light. */
    private static void opening(Matrix4f matrix, float x, float y, float z) {
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float top = y + LIGHT_HEIGHT;
        float[] radii = {0, LIGHT_RADIUS * 0.45f, LIGHT_RADIUS * 0.75f, LIGHT_RADIUS}, alphas = {0.36f, 0.3f, 0.12f, 0};
        for (int i = 0; i < SEGMENTS; i++) {
            float a0 = i * Mth.TWO_PI / SEGMENTS, a1 = (i + 1) * Mth.TWO_PI / SEGMENTS;
            for (int ring = 0; ring < 3; ring++) {
                quad(buffer, matrix,
                        x + Mth.cos(a0) * ragged(a0) * radii[ring], top, z + Mth.sin(a0) * ragged(a0) * radii[ring], alphas[ring],
                        x + Mth.cos(a1) * ragged(a1) * radii[ring], top, z + Mth.sin(a1) * ragged(a1) * radii[ring], alphas[ring],
                        x + Mth.cos(a1) * ragged(a1) * radii[ring + 1], top, z + Mth.sin(a1) * ragged(a1) * radii[ring + 1], alphas[ring + 1],
                        x + Mth.cos(a0) * ragged(a0) * radii[ring + 1], top, z + Mth.sin(a0) * ragged(a0) * radii[ring + 1], alphas[ring + 1]);
            }
            // The shaft: three sleeves of light, one in another.
            for (float wide : new float[] {5, 9, 13}) {
                // Gone before it gets up there, or its end would show as a ring.
                float half = wide * 1.6f, up = wide * 2.2f, mid = y + LIGHT_HEIGHT / 2;
                quad(buffer, matrix, x + Mth.cos(a0) * wide, y, z + Mth.sin(a0) * wide, 0.012f,
                        x + Mth.cos(a1) * wide, y, z + Mth.sin(a1) * wide, 0.012f,
                        x + Mth.cos(a1) * half, mid, z + Mth.sin(a1) * half, 0.05f,
                        x + Mth.cos(a0) * half, mid, z + Mth.sin(a0) * half, 0.05f);
                quad(buffer, matrix, x + Mth.cos(a0) * half, mid, z + Mth.sin(a0) * half, 0.05f,
                        x + Mth.cos(a1) * half, mid, z + Mth.sin(a1) * half, 0.05f,
                        x + Mth.cos(a1) * up, top, z + Mth.sin(a1) * up, 0,
                        x + Mth.cos(a0) * up, top, z + Mth.sin(a0) * up, 0);
            }
        }
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static float ragged(float angle) {
        return 1 + 0.07f * Mth.sin(angle * 3 + 0.6f) + 0.05f * Mth.sin(angle * 7 + 2) + 0.03f * Mth.sin(angle * 12);
    }

    private static void quad(BufferBuilder buffer, Matrix4f matrix, float x0, float y0, float z0, float a0, float x1, float y1, float z1, float a1,
                             float x2, float y2, float z2, float a2, float x3, float y3, float z3, float a3) {
        float r = 1, g = 0.82f, b = 0.5f;
        buffer.addVertex(matrix, x0, y0, z0).setColor(r, g, b, a0);
        buffer.addVertex(matrix, x1, y1, z1).setColor(r, g, b, a1);
        buffer.addVertex(matrix, x2, y2, z2).setColor(r, g, b, a2);
        buffer.addVertex(matrix, x0, y0, z0).setColor(r, g, b, a0);
        buffer.addVertex(matrix, x2, y2, z2).setColor(r, g, b, a2);
        buffer.addVertex(matrix, x3, y3, z3).setColor(r, g, b, a3);
    }

    /** The small island up there, dark against the light, with none of the fog that hides the rest. */
    private static void island(Matrix4f matrix, float x, float y, float z) {
        if (islandHeight <= 0) {
            return;
        }
        if (island == null) {
            island = islandFaces(islandQuarters);
        }
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float k = ISLAND_NEARER;
        for (int i = 0; i < island.length; i += 4) {
            float lit = island[i + 3];
            buffer.addVertex(matrix, (x + island[i]) * k, (y + islandHeight + island[i + 1]) * k, (z + island[i + 2]) * k)
                    .setColor(Mth.lerp(lit, 0.30f, R), Mth.lerp(lit, 0.23f, G), Mth.lerp(lit, 0.17f, B), 1);
        }
        var mesh = buffer.build();
        if (mesh != null) {
            RenderSystem.depthMask(true);  // its faces hide one another
            BufferUploader.drawWithShader(mesh);
            RenderSystem.depthMask(false);
        }
    }

    private static float[] islandFaces(int quarters) {
        Set<BlockPos> blocks = new HashSet<>();
        DepthsShape.island((bx, by, bz, material) -> {
            // Turned as DepthsBlocks turns it.
            int rx = bx, rz = bz;
            for (int i = 0; i < quarters; i++) {
                int t = rx;
                rx = -rz;
                rz = t;
            }
            blocks.add(new BlockPos(rx, by, rz));
        });
        // The bridge's last step, not the island, is over the arena's middle.
        double angle = quarters * Math.PI / 2;
        int offX = (int) -Math.round(Math.cos(angle) * (DepthsShape.BRIDGE_END - 1)), offZ = (int) -Math.round(Math.sin(angle) * (DepthsShape.BRIDGE_END - 1));
        FloatArrayList out = new FloatArrayList();
        for (BlockPos block : blocks) {
            for (Direction side : Direction.values()) {
                if (side == Direction.UP || blocks.contains(block.relative(side))) {
                    continue;
                }
                // Every block a little different, and the sides lighter than what is underneath.
                float lit = (side == Direction.DOWN ? 0.05f : side.getAxis() == Direction.Axis.X ? 0.24f : 0.34f)
                        + 0.1f * Math.floorMod(block.hashCode() * 31, 7) / 7;
                var n = side.getNormal();
                // Two ways along the face.
                int ux = n.getX() == 0 ? 1 : 0, uz = n.getX() == 0 ? 0 : 1, vy = n.getY() == 0 ? 1 : 0, vz = n.getY() == 0 ? 0 : 1;
                for (int[] corner : new int[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
                    out.add(offX + block.getX() + 0.5f * (n.getX() + corner[0] * ux));
                    out.add(block.getY() + 0.5f + 0.5f * (n.getY() + corner[1] * vy));
                    out.add(offZ + block.getZ() + 0.5f * (n.getZ() + corner[0] * uz + corner[1] * vz));
                    out.add(lit);
                }
            }
        }
        return out.toFloatArray();
    }

    /** Where the sheets of dark are: all of the cave's air at their depth, block for block, and none of what is before the cliff. */
    private static float[][] darkness() {
        float[][] sheets = new float[SHEETS][];
        for (int i = 0; i < SHEETS; i++) {
            int z = Math.round(sheetAt(i));
            FloatArrayList out = new FloatArrayList();
            for (int x = -40; x <= 40; x++) {
                int from = -1;
                for (int y = 0; y <= 56; y++) {
                    boolean air = y < 56 && DepthsShape.inCave(x, y, z);
                    if (air && from < 0) {
                        from = y;
                    } else if (!air && from >= 0) {
                        out.add(x - 0.5f);
                        out.add(x + 0.5f);
                        out.add(from);
                        out.add(y);
                        from = -1;
                    }
                }
            }
            sheets[i] = out.toFloatArray();
        }
        return sheets;
    }

    private static float sheetAt(int sheet) {
        return DepthsShape.MOUTH_Z - 3 - sheet * SHEET_STEP;
    }

    /** The dark in the cave, deepest sheet first; those the camera has gone past are not drawn. */
    private static void dark(Matrix4f matrix, float x, float y, float z) {
        if (darkness == null) {
            darkness = darkness();
        }
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = SHEETS - 1; i >= 0; i--) {
            float at = z + sheetAt(i);
            if (at >= 0) {
                continue;
            }
            // Thinning out as the camera comes up to it; and a little lost in the fog from afar.
            float near = Mth.clamp(-at / 6, 0, 1), haze = 1 - 0.45f * Mth.clamp(-at / SIGHT, 0, 1);
            float alpha = SHEET_ALPHA * near * (sight >= SIGHT ? Mth.lerp(Mth.clamp((sight - SIGHT) / 40, 0, 1), haze, 1) : haze);
            float[] pieces = darkness[i];
            for (int p = 0; p < pieces.length; p += 4) {
                float left = x + pieces[p], right = x + pieces[p + 1], low = y + pieces[p + 2], high = y + pieces[p + 3];
                buffer.addVertex(matrix, left, low, at).setColor(0.012f, 0.01f, 0.014f, alpha);
                buffer.addVertex(matrix, right, low, at).setColor(0.012f, 0.01f, 0.014f, alpha);
                buffer.addVertex(matrix, right, high, at).setColor(0.012f, 0.01f, 0.014f, alpha);
                buffer.addVertex(matrix, left, high, at).setColor(0.012f, 0.01f, 0.014f, alpha);
            }
        }
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    /** The colossus' eye, over the dark, and through the fog: it can be seen from anywhere on the plaza. */
    private static void eyes(RenderLevelStageEvent event, Vec3 camera, float partial) {
        float open = Mth.lerp(partial, eyeBefore, eye);
        if (open <= 0.01f) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        var all = minecraft.level.getEntitiesOfClass(RelicColossus.class, new net.minecraft.world.phys.AABB(middle).inflate(130));
        if (ColossusFightView.standIn() != null) {
            all.add(ColossusFightView.standIn());
        }
        for (RelicColossus colossus : all) {
            if (ColossusFightView.gone(colossus, partial)) {
                continue;  // flung far off, into the fog
            }
            if (minecraft.getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer) {
                PoseStack pose = new PoseStack();
                Vec3 at = ColossusFightView.drawnAt(colossus, partial);
                if (at == null) {
                    at = new Vec3(Mth.lerp(partial, colossus.xOld, colossus.getX()), Mth.lerp(partial, colossus.yOld, colossus.getY()),
                            Mth.lerp(partial, colossus.zOld, colossus.getZ()));
                }
                pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
                renderer.renderEye(colossus, partial, pose, buffers,
                        colossus.isHidden() ? open : ColossusFightView.eyeOpen(partial));
            }
        }
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(1000);
        RenderSystem.setShaderFogEnd(2000);
        buffers.endBatch(RelicColossusRenderer.GLOW);
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        middle = null;
        sight = -1;
        setEye(1);
        ColossusFightView.clear();
        RemainsView.clear();
        CaveFront.forget();
    }
}
