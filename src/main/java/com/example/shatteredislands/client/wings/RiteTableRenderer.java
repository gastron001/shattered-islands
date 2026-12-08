package com.example.shatteredislands.client.wings;

import com.example.shatteredislands.wings.RiteTable;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.wings.SoaringRite;
import com.example.shatteredislands.sunstone.SunstonePedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.EnchantTableRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/**
 * The enchanting table as vanilla draws it, and over it the book laid there for the Soaring rite
 * (see SoaringRite), slowly turning. While the rite is under way, following its timeline: the book
 * rises; a magic circle draws itself on the ground, as wide as the ring of pedestals, a spot under
 * each pedestal and a ring of runes turning inside; then a string of light reaches from each
 * pedestal to the book, one after another, and goes out once the book has taken that pedestal's
 * offering; at the end the book slowly comes back down and the circle fades. Textures: textures/misc/rite_circle_{spots,runes}.png and rite_string.png
 * (tools/make_refining_textures.py).
 */
public class RiteTableRenderer implements BlockEntityRenderer<EnchantingTableBlockEntity> {
    private static final ResourceLocation RING =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/misc/rite_circle_ring.png");
    private static final ResourceLocation SPOT =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/misc/rite_circle_spot.png");
    private static final ResourceLocation RUNES =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/misc/rite_circle_runes.png");
    /** In the ring texture, the ring the pedestals stand on is this far from the middle, as a share of half the texture. */
    private static final float RING_RADIUS = 48f / 64f;
    /** Half the width of a pedestal's spot, and of the runes around the table, in blocks: the same however far the pedestals are. */
    private static final float SPOT_HALF = 0.8f, RUNES_HALF = 1.6f;
    /** Heights over the ground of the circle's layers, apart enough not to flicker against each other or the ground. */
    private static final float RING_Y = 0.03f, SPOT_Y = 0.04f, RUNES_Y = 0.05f;
    private static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;
    private static final int SEGMENTS = 20;
    /** A string of light: its texture (across: soft edge, bright core, soft edge) and width in blocks. */
    private static final ResourceLocation STRING =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/misc/rite_string.png");
    private static final float WIDTH = 0.16f;

    private final EnchantTableRenderer vanilla;

    public RiteTableRenderer(BlockEntityRendererProvider.Context context) {
        vanilla = new EnchantTableRenderer(context);
    }

    private static long riteStart(EnchantingTableBlockEntity table) {
        return table instanceof RiteTable rite ? rite.shatteredislands$riteStart() : -1;
    }

    @Override
    public void render(EnchantingTableBlockEntity table, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        ItemStack book = table instanceof RiteTable rite ? rite.shatteredislands$book() : ItemStack.EMPTY;
        if (book.isEmpty() || table.getLevel() == null) {
            vanilla.render(table, partialTick, pose, buffers, light, overlay);
            return;
        }
        float time = table.getLevel().getGameTime() + partialTick;
        long start = riteStart(table);
        float t = start >= 0 ? time - start : -1;
        // The book: lying over the table, or rising for the rite.
        // Rising at the start, and after the rite slowly coming back down.
        float lift = t < 0 ? 0 : (float) SoaringRite.LIFT * ease(t / SoaringRite.RISE) * (1 - descent(t));
        double bookY = 1.05 + lift + Mth.sin(time * 0.08f) * 0.05;
        pose.pushPose();
        pose.translate(0.5, bookY, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time * (t < 0 ? 1.2f : Mth.lerp(descent(t), 4f, 1.2f))));
        pose.scale(0.8f, 0.8f, 0.8f);
        Minecraft.getInstance().getItemRenderer().renderStatic(book, ItemDisplayContext.GROUND,
                LightTexture.pack(Math.max(LightTexture.block(light), 10), LightTexture.sky(light)), overlay, pose, buffers,
                table.getLevel(), 0);
        pose.popPose();
        if (t < 0 || !(table instanceof RiteTable rite)) {
            return;
        }
        int distance = Math.max(1, rite.shatteredislands$riteDistance());
        circle(pose, buffers, t, distance);
        strings(table, pose, buffers, t, distance, new Vec3(0.5, bookY + 0.1, 0.5), time);
    }

    /** 0 until the rite ends, then easing to 1 as the book comes back down. */
    private static float descent(float t) {
        return ease((t - SoaringRite.DURATION) / SoaringRite.DESCENT);
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /**
     * The circle on the ground, drawing in as it appears: the ring, as wide as the pedestals' ring;
     * a spot under each pedestal, always the same size; and the runes around the table, turning.
     */
    private static void circle(PoseStack pose, MultiBufferSource buffers, float t, int distance) {
        float c = ease((t - SoaringRite.CIRCLE_FROM) / (SoaringRite.CIRCLE_TO - SoaringRite.CIRCLE_FROM)) * (1 - descent(t));
        if (c <= 0) {
            return;
        }
        float grow = 0.75f + 0.25f * c;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        flat(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(RING)), 0, RING_Y, 0, distance / RING_RADIUS * grow, c);
        VertexConsumer spots = buffers.getBuffer(RenderType.entityTranslucentEmissive(SPOT));
        for (Direction side : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
            float r = distance * grow;
            flat(pose, spots, side.getStepX() * r, SPOT_Y, side.getStepZ() * r, SPOT_HALF, c);
        }
        pose.mulPose(Axis.YP.rotationDegrees(t * 0.8f));
        flat(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(RUNES)), 0, RUNES_Y, 0, RUNES_HALF * grow, c * 0.85f);
        pose.popPose();
    }

    /** A square lying flat, facing up, centred at x, y, z, half wide each way. */
    private static void flat(PoseStack pose, VertexConsumer buffer, float x, float y, float z, float half, float alpha) {
        Matrix4f m = pose.last().pose();
        int a = (int) (alpha * 255);
        float[][] corners = {{-half, -half, 0, 0}, {-half, half, 0, 1}, {half, half, 1, 1}, {half, -half, 1, 0}};
        for (float[] v : corners) {
            buffer.addVertex(m, x + v[0], y, z + v[1]).setColor(255, 255, 255, a).setUv(v[2], v[3])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(0, 1, 0);
        }
    }

    /**
     * A string of light from each pedestal still holding its offering to the book, reaching out one
     * after another, in an order of their own for each rite.
     */
    private static void strings(EnchantingTableBlockEntity table, PoseStack pose, MultiBufferSource buffers, float t,
                                int distance, Vec3 book, float time) {
        BlockPos pos = table.getBlockPos();
        long seed = pos.asLong() * 31 + riteStart(table);
        int[] order = {0, 1, 2, 3};
        for (int i = 3; i > 0; i--) {   // shuffle the order, the same way every frame
            int j = (int) Math.floorMod(seed * (i + 7) + (seed >>> 17), i + 1);
            int swap = order[i];
            order[i] = order[j];
            order[j] = swap;
        }
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(Vec3.atLowerCornerOf(pos));
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityTranslucentEmissive(STRING));
        Matrix4f m = pose.last().pose();
        List<Direction> sides = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
        for (int i = 0; i < 4; i++) {
            BlockPos at = pos.relative(sides.get(i), distance);
            if (!(table.getLevel().getBlockEntity(at) instanceof SunstonePedestalBlockEntity pedestal) || pedestal.held().isEmpty()) {
                continue;   // taken: its string is gone
            }
            float g = ease((t - SoaringRite.STRINGS_FROM - order[i] * SoaringRite.STRING_STEP) / SoaringRite.STRING_GROW);
            if (g <= 0) {
                continue;
            }
            Vec3 from = new Vec3(at.getX() - pos.getX() + 0.5, 1.2, at.getZ() - pos.getZ() + 0.5);
            ribbon(buffer, m, from, book, g, camera, time + i * 13);
        }
    }

    /**
     * A glowing ribbon along a gentle arc from one point towards another, as far as {@code reach} of
     * the way: textured (bright core, soft edges, light running along it), drawn with ordinary
     * blending and full light so it shows against a daytime sky, and turned to face the viewer.
     */
    private static void ribbon(VertexConsumer buffer, Matrix4f m, Vec3 from, Vec3 to, float reach, Vec3 camera, float time) {
        int n = Math.max(1, (int) (SEGMENTS * reach));
        Vec3[] points = new Vec3[n + 1];
        float[] along = new float[n + 1];
        for (int k = 0; k <= n; k++) {
            float s = reach * k / n;
            Vec3 p = from.lerp(to, s);
            double bulge = Math.sin(s * Math.PI) * 0.35 + Math.sin(s * 9 + time * 0.25) * 0.03;
            points[k] = p.add(0, bulge, 0);
            along[k] = s * 3 - time * 0.04f;
        }
        int pulse = 200 + (int) (Mth.sin(time * 0.3f) * 40);
        for (int k = 0; k < n; k++) {
            Vec3 a = points[k], b = points[k + 1];
            Vec3 side = b.subtract(a).cross(camera.subtract(a)).normalize().scale(WIDTH / 2);
            Vec3[] quad = {a.add(side), a.subtract(side), b.subtract(side), b.add(side)};
            float[][] uv = {{0, along[k]}, {1, along[k]}, {1, along[k + 1]}, {0, along[k + 1]}};
            for (int face = 0; face < 2; face++) {   // both sides
                for (int q = 0; q < 4; q++) {
                    int i = face == 0 ? q : 3 - q;
                    buffer.addVertex(m, (float) quad[i].x, (float) quad[i].y, (float) quad[i].z).setColor(255, 228, 150, pulse)
                            .setUv(uv[i][0], uv[i][1]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                            .setNormal(0, 1, 0);
                }
            }
        }
    }

    @Override
    public boolean shouldRenderOffScreen(EnchantingTableBlockEntity table) {
        return riteStart(table) >= 0;
    }

    @Override
    public AABB getRenderBoundingBox(EnchantingTableBlockEntity table) {
        AABB box = new AABB(table.getBlockPos());
        return riteStart(table) >= 0 ? box.inflate(SoaringRite.REACH + 2, 3, SoaringRite.REACH + 2) : box;
    }
}
