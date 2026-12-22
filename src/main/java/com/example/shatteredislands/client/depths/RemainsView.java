package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ModEntities;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.boss.RelicColossusModel.Husk;
import com.example.shatteredislands.client.boss.RelicColossusRenderer;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.DescentPayloads.Remains;
import com.example.shatteredislands.world.depths.StormShape;
import com.example.shatteredislands.world.depths.StormShape.Half;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * What is left of the colossus the player has beaten, lying in the city where it came down (StormShape#bowl, #dome):
 * the two halves of its ball, rubble round them, smoke, and a dull glow that shows through the fog. What of it is
 * solid are barriers (Descent). The player finds it there whenever they come back. Given a core again, that glows in it,
 * and piece by piece the rubble is drawn up round it, the more of it the further it has rebuilt itself.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class RemainsView {
    private static final BlockState[] RUBBLE = {Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.CRACKED_STONE_BRICKS.defaultBlockState(),
            Blocks.IRON_BLOCK.defaultBlockState(), Blocks.TUFF.defaultBlockState(), Blocks.CUT_COPPER.defaultBlockState(), Blocks.POLISHED_DEEPSLATE.defaultBlockState()};
    private static final int LUMPS = 34;

    /** Where it lies; null if there is nothing. */
    private static StormShape lies;
    /** Whether it has a core again, and how far it has rebuilt itself since, 0 to 1. */
    private static boolean core;
    private static float built;
    /** Stands in for the colossus, for its renderer, where there is none. */
    private static RelicColossus model;
    private static int ticks;

    private RemainsView() {}

    public static void lies(Remains payload) {
        lies = new StormShape(payload.x(), payload.z());
        core = payload.core();
        built = payload.built();
    }

    static void clear() {
        lies = null;
        core = false;
        built = 0;
    }

    static boolean there() {
        return lies != null;
    }

    static StormShape shape() {
        return lies;
    }

    /** Something for the colossus' renderer to go by. */
    static RelicColossus colossus() {
        ClientLevel level = Minecraft.getInstance().level;
        RelicColossus shown = ColossusFightView.shown();
        if (shown != null) {
            return shown;
        }
        if (level != null && (model == null || model.level() != level)) {
            model = ModEntities.RELIC_COLOSSUS.get().create(level);
        }
        return model;
    }

    /** A part of its ball, its middle there (in the world), turned that way. */
    static void part(Husk part, float out, Vec3 at, Quaternionf turned, float size, Vec3 camera, PoseStack pose, MultiBufferSource buffers, float partial, int light) {
        RelicColossus colossus = colossus();
        if (colossus != null && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(colossus) instanceof RelicColossusRenderer renderer) {
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.mulPose(turned);
            pose.scale(size, size, size);
            renderer.renderHusk(colossus, part, out, partial, pose, buffers, light);
            pose.popPose();
        }
    }

    static void half(Half half, Vec3 middle, Vec3 camera, PoseStack pose, MultiBufferSource buffers, float partial) {
        Vec3 at = middle.add(half.at());
        part(half.upper() ? Husk.UPPER : Husk.LOWER, 4, at, half.turned(), 1, camera, pose, buffers, partial, light(at.add(0, 13, 0)));
    }

    static int light(Vec3 at) {
        return LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(at));
    }

    /** What broke off and lies round it. */
    static void rubble(StormShape shape, Vec3 middle, Vec3 camera, PoseStack pose, MultiBufferSource buffers) {
        rubble(shape, middle, camera, pose, buffers, 0, 0);
    }

    /** @param drawn how many of them float round the core, at the time {@code t}, instead of lying there */
    private static void rubble(StormShape shape, Vec3 middle, Vec3 camera, PoseStack pose, MultiBufferSource buffers, int drawn, double t) {
        Minecraft minecraft = Minecraft.getInstance();
        for (int i = 0; i < LUMPS; i++) {
            int pick = Math.floorMod(i * 7919 + 31, 1000), other = Math.floorMod(i * 104729 + 7, 1000);
            double angle = pick * 0.00628, out = 13 + other % 14;
            Vec3 at = middle.add(shape.x + Math.sin(angle) * out, 0.1 + pick % 4 * 0.12, shape.z + Math.cos(angle) * out);
            boolean floats = i < drawn;
            if (floats) {
                double round = i * 2.4 + t * (0.004 + other % 5 * 0.001), wide = 4.5 + pick % 5 * 0.9;
                at = middle.add(shape.socket()).add(Math.sin(round) * wide, 5 + other % 7 + 0.4 * Math.sin(t * 0.03 + i), Math.cos(round) * wide);
            }
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(pick % 90 + (floats ? (float) (t * 0.6) : 0)));
            pose.mulPose(Axis.XP.rotationDegrees(other % 60 - 30));
            ColossusFightView.lump(minecraft, pose, buffers, RUBBLE[i % RUBBLE.length], light(at.add(0, 1, 0)), 0, 0, 0, 0.5f + pick % 5 * 0.2f, 0);
            pose.popPose();
        }
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (lies == null || minecraft.isPaused() || minecraft.level == null || DepthsView.middle() == null) {
            return;
        }
        ticks++;
        smoke(minecraft.level, lies, 1);
    }

    /** Smoke out of the bowl, a spark now and then. */
    static void smoke(ClientLevel level, StormShape shape, int often) {
        Vec3 bowl = Vec3.atBottomCenterOf(DepthsView.middle()).add(shape.bowl().at());
        if (level.random.nextInt(4) < often) {
            level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, bowl.x + level.random.nextGaussian() * 2.5, bowl.y - 4, bowl.z + level.random.nextGaussian() * 2.5,
                    0, 0.07, 0);
        }
        if (level.random.nextInt(30) < often) {
            double x = level.random.nextGaussian() * 5, z = level.random.nextGaussian() * 5;
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, bowl.x + x, bowl.y - 4, bowl.z + z, level.random.nextGaussian() * 0.3, 0.3, level.random.nextGaussian() * 0.3);
            }
        }
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (lies == null || DepthsView.middle() == null || !DepthsView.active()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition(), middle = Vec3.atBottomCenterOf(DepthsView.middle());
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            PoseStack pose = new PoseStack();
            half(lies.bowl(), middle, camera, pose, buffers, partial);
            half(lies.dome(), middle, camera, pose, buffers, partial);
            rubble(lies, middle, camera, pose, buffers, core ? 3 + (int) (built * (LUMPS - 3)) : 0, ticks + partial);
            buffers.endBatch();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            // The last of its heat, seen from afar as well.
            Vec3 at = middle.add(lies.bowl().at()).subtract(camera).add(0, -3, 0);
            float beat = 0.8f + 0.2f * (float) Math.sin((ticks + partial) * 0.05);
            RenderSystem.enableBlend();
            RenderSystem.depthMask(false);
            RenderSystem.enableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            HuntView.halo(buffer, new Matrix4f(), at, 12, 1, 0.4f, 0.1f, (core ? 0.4f + 0.3f * built : 0.28f) * beat);
            if (core) {
                Vec3 socket = middle.add(lies.socket()).subtract(camera);
                double size = 0.75 * (0.95 + 0.05 * beat);
                StormView.ball(buffer, new Matrix4f(), socket, size, 1, 0.45f, 0.1f, 0.85f * beat);
                StormView.ball(buffer, new Matrix4f(), socket, size * 0.68, 1, 0.8f, 0.4f, 0.8f);
                HuntView.halo(buffer, new Matrix4f(), socket, 3, 1, 0.42f, 0.08f, 0.6f * beat);
                for (int i = 0; i < 2; i++) {
                    // What draws the rubble up.
                    int turn = ticks / 3;
                    if (Math.floorMod(turn * 7919 + i * 613, 5) < 2) {
                        double angle = turn * 1.7 + i * 2.6;
                        ColossusFightView.arc(buffer, new Matrix4f(), socket, socket.add(Math.sin(angle) * 5, 6, Math.cos(angle) * 5), i, turn, 0.5f);
                    }
                }
            }
            ColossusFightView.draw(buffer);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }
}
