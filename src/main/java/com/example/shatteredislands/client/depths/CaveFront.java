package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.world.depths.DepthsShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

/**
 * The rock round the mouth of the colossus' cave, seen through a thinner fog than the rest of the Depths.
 * The game has one fog for everything, as thick as it is far; so the blocks there are drawn once more over
 * themselves, with a fog of their own, and less and less of that away from the mouth, until only the thick
 * fog is left. The colossus and what it flings get a thinner one yet (ColossusFightView).
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
final class CaveFront {
    /** Where the thin fog begins and where it hides everything (blocks), and how much of it there is at most. */
    private static final float FOG_FROM = 14, FOG_TO = 128, MOST = 0.92f;
    /** Where it hides the colossus: further still, or its limbs would be pale before the dark of the cave. */
    static final float COLOSSUS_TO = 260;
    /** The blocks it is about, from the arena's middle. */
    private static final int WIDE = 46, HIGH = 72, BACK = -64, FRONT = -25;
    /** Ticks to wait after the place is there before drawing it, for its light to come too. */
    private static final int WAIT = 40;

    private static VertexBuffer rock;
    /** What it was made with: it is made again when the game has loaded its textures anew. */
    private static BakedModel madeWith;
    private static long thereSince = -1;

    private CaveFront() {}

    static void forget() {
        if (rock != null) {
            rock.close();
            rock = null;
        }
        madeWith = null;
        thereSince = -1;
    }

    /** Thins the fog out for what is drawn next. @return what to give {@link #fogAgain} */
    static float[] thinFog(float to) {
        float[] was = {RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd()};
        RenderSystem.setShaderFogStart(FOG_FROM);
        RenderSystem.setShaderFogEnd(Math.max(to, was[1]));
        return was;
    }

    static void fogAgain(float[] was) {
        RenderSystem.setShaderFogStart(was[0]);
        RenderSystem.setShaderFogEnd(was[1]);
    }

    /** How much of the thin fog there is at a point, from the arena's middle: most round the mouth, none far from it. */
    private static float thin(double x, double y, double z) {
        double out = Math.pow(Math.pow(Math.abs(x) / 25, 2.4) + Math.pow(Math.max(0, y) / 40, 2.4), 1 / 2.4);
        // Not an even edge, but wisps.
        out += 0.07 * Math.sin(x * 0.23 + y * 0.11) + 0.06 * Math.sin(y * 0.31 - x * 0.07 + 2);
        double sides = 1 - DescentCutscene.smooth((out - 1.2) / 0.5), before = 1 - DescentCutscene.smooth((z + 40) / 13);
        return (float) (MOST * sides * before);
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        BlockPos middle = DepthsView.middle();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || middle == null || !DepthsView.active()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (rock == null || madeWith != minecraft.getModelManager().getMissingModel()) {
            if (!there(minecraft.level, middle)) {
                thereSince = -1;
                return;
            }
            long now = minecraft.level.getGameTime();
            if (thereSince < 0) {
                thereSince = now;
            }
            if (now - thereSince < WAIT) {
                return;
            }
            build(minecraft);
        }
        if (rock == null) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        // At the bounds the fog closes in on everything.
        float shown = Mth.clamp((DepthsView.sightAt(camera) - DepthsView.SIGHT_AT_BOUNDS) / (DepthsView.SIGHT - DepthsView.SIGHT_AT_BOUNDS), 0, 1);
        if (shown <= 0.01f) {
            return;
        }
        RenderSystem.setShader(GameRenderer::getRendertypeTranslucentShader);
        ShaderInstance shader = RenderSystem.getShader();
        if (shader == null) {
            return;
        }
        if (shader.CHUNK_OFFSET != null) {
            shader.CHUNK_OFFSET.set(0f, 0f, 0f);
        }
        minecraft.getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS).setFilter(false, true);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        minecraft.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.setShaderColor(1, 1, 1, shown);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableCull();
        // A hair nearer than the blocks themselves.
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -4);
        float[] fog = thinFog(FOG_TO);

        rock.bind();
        rock.drawWithShader(new Matrix4f(event.getModelViewMatrix()).translate((float) (middle.getX() - camera.x), (float) (middle.getY() - camera.y),
                (float) (middle.getZ() - camera.z)), event.getProjectionMatrix(), shader);
        VertexBuffer.unbind();

        fogAgain(fog);
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        minecraft.gameRenderer.lightTexture().turnOffLightLayer();
    }

    private static boolean there(ClientLevel level, BlockPos middle) {
        for (int x = -WIDE - 1; x <= WIDE + 16; x += 16) {
            for (int z = BACK - 1; z <= FRONT + 16; z += 16) {
                if (!level.hasChunkAt(middle.offset(Math.min(x, WIDE + 1), 0, Math.min(z, FRONT + 1)))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Makes it, if the place is there. */
    static void build(Minecraft minecraft) {
        BlockPos middle = DepthsView.middle();
        ClientLevel level = minecraft.level;
        if (middle == null || level == null || !there(level, middle)) {
            return;
        }
        forget();
        BlockRenderDispatcher blocks = minecraft.getBlockRenderer();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        PoseStack pose = new PoseStack();
        RandomSource random = RandomSource.create();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = -WIDE; x <= WIDE; x++) {
            for (int y = -1; y <= HIGH; y++) {
                for (int z = BACK; z <= FRONT; z++) {
                    if (thin(x, y, z) < 0.01f) {
                        continue;
                    }
                    BlockState state = level.getBlockState(at.setWithOffset(middle, x, y, z));
                    if (state.getRenderShape() != RenderShape.MODEL || !state.getFluidState().isEmpty()) {
                        continue;
                    }
                    BakedModel model = blocks.getBlockModel(state);
                    random.setSeed(state.getSeed(at));
                    pose.pushPose();
                    pose.translate(x, y, z);
                    Fading fading = new Fading(buffer);
                    for (var type : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                        blocks.renderBatched(state, at, level, pose, fading, true, random, ModelData.EMPTY, type);
                    }
                    pose.popPose();
                }
            }
        }
        var mesh = buffer.build();
        madeWith = minecraft.getModelManager().getMissingModel();
        if (mesh != null) {
            rock = new VertexBuffer(VertexBuffer.Usage.STATIC);
            rock.bind();
            rock.upload(mesh);
            VertexBuffer.unbind();
        }
    }

    /** Passes corners on, each as faint as the thin fog is there. */
    private static final class Fading implements VertexConsumer {
        private final VertexConsumer to;
        private float alpha;

        Fading(VertexConsumer to) {
            this.to = to;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            alpha = thin(x - 0.5, y, z - 0.5);
            to.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            to.setColor(r, g, b, (int) (a * alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            to.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            to.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            to.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            to.setNormal(x, y, z);
            return this;
        }
    }
}
