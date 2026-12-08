package com.example.shatteredislands.client.landmarks;

import com.example.shatteredislands.landmarks.LandmarkBlocks;
import com.example.shatteredislands.landmarks.PropBlock;
import com.example.shatteredislands.landmarks.PropBlockEntity;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.landmarks.TelescopeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Draws the landmarks' telescope tube, turned to where it points, and the things lying about in
 * the ruins (PropBlock): items lying flat, leaning on a wall, hanging on one or standing, and the
 * Mage's Notes fallen off the lectern.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LandmarkRenderers {
    private static final ModelResourceLocation TUBE = ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "block/telescope_tube"));
    private static final ModelResourceLocation FALLEN_BOOK = ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "block/fallen_book"));

    private LandmarkRenderers() {}

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        event.register(TUBE);
        event.register(FALLEN_BOOK);
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(LandmarkBlocks.TELESCOPE_ENTITY.get(), context -> new Telescope());
        event.registerBlockEntityRenderer(LandmarkBlocks.PROP_ENTITY.get(), context -> new Prop());
        event.registerBlockEntityRenderer(LandmarkBlocks.CORPSE_ENTITY.get(), Corpse::new);
    }

    private static void model(ModelResourceLocation location, BlockState state, PoseStack pose, MultiBufferSource buffers,
                              int light, int overlay) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(location);
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(),
                buffers.getBuffer(Sheets.cutoutBlockSheet()), state, model, 1, 1, 1, light, overlay, ModelData.EMPTY,
                Sheets.cutoutBlockSheet());
    }

    /** The tube, about the top of the stand, easing round to the aim the server sets. */
    static final class Telescope implements BlockEntityRenderer<TelescopeBlockEntity> {
        private static final float PIVOT = 13 / 16f;

        @Override
        public void render(TelescopeBlockEntity telescope, float partialTick, PoseStack pose, MultiBufferSource buffers,
                           int light, int overlay) {
            if (Float.isNaN(telescope.shownYaw)) {
                telescope.shownYaw = telescope.yaw();
                telescope.shownPitch = telescope.pitch();
            }
            telescope.shownYaw += Mth.wrapDegrees(telescope.yaw() - telescope.shownYaw) * 0.2f;
            telescope.shownPitch += (telescope.pitch() - telescope.shownPitch) * 0.2f;
            pose.pushPose();
            pose.translate(0.5, PIVOT, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-telescope.shownYaw));
            pose.mulPose(Axis.XP.rotationDegrees(telescope.shownPitch));
            pose.translate(-0.5, -PIVOT, -0.5);
            model(TUBE, telescope.getBlockState(), pose, buffers, light, overlay);
            pose.popPose();
        }

        @Override
        public boolean shouldRenderOffScreen(TelescopeBlockEntity telescope) {
            return true;
        }
    }

    /**
     * The skeleton, with the vanilla skeleton's model and texture: sitting, its back to the block's
     * back edge (away from where its legs point), legs out, head sunk, its hands on the book in its
     * lap; or, once the book is taken, fallen apart into its bones on the ground.
     */
    static final class Corpse implements BlockEntityRenderer<com.example.shatteredislands.landmarks.CorpseBlockEntity> {
        private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/skeleton/skeleton.png");
        private final net.minecraft.client.model.SkeletonModel<net.minecraft.world.entity.monster.AbstractSkeleton> model;

        Corpse(net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context context) {
            model = new net.minecraft.client.model.SkeletonModel<>(context.bakeLayer(net.minecraft.client.model.geom.ModelLayers.SKELETON));
        }

        @Override
        public void render(com.example.shatteredislands.landmarks.CorpseBlockEntity corpse, float partialTick, PoseStack pose,
                           MultiBufferSource buffers, int light, int overlay) {
            BlockState state = corpse.getBlockState();
            if (!(state.getBlock() instanceof com.example.shatteredislands.landmarks.CorpseBlock)) {
                return;
            }
            boolean collapsed = state.getValue(com.example.shatteredislands.landmarks.CorpseBlock.COLLAPSED);
            Direction facing = state.getValue(com.example.shatteredislands.landmarks.CorpseBlock.FACING);
            var parts = java.util.List.of(model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg);
            parts.forEach(net.minecraft.client.model.geom.ModelPart::resetPose);
            var consumer = buffers.getBuffer(model.renderType(TEXTURE));
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));  // the model faces (and its legs point) +Z
            if (collapsed) {
                // In a heap on the ground: model units are pixels, y down, the ground at y = 24.
                pose.scale(-1, -1, 1);
                pose.translate(0, -1.5, 0);
                place(model.body, -1, 22, 2, (float) Math.PI / 2, 0.4f, 0);
                place(model.head, 4, 24, -3, 0.3f, 0.6f, (float) Math.PI / 2);
                place(model.rightArm, -5, 23, -4, (float) Math.PI / 2, 0.9f, 0);
                place(model.leftArm, 6, 23, 3, (float) Math.PI / 2, -1.9f, 0);
                place(model.rightLeg, -6, 23, 4, (float) Math.PI / 2, 2.3f, 0);
                place(model.leftLeg, 2, 22, -6, (float) Math.PI / 2, -0.7f, 0);
                parts.forEach(part -> part.render(pose, consumer, light, overlay));
                pose.popPose();
                return;
            }
            // Sitting: hips just off the ground, back against the block's back edge (turned so, local +Z is back).
            pose.translate(0, 0, 0.28);
            pose.scale(-1, -1, 1);
            pose.translate(0, -1.5 + 0.62, 0);
            model.rightLeg.xRot = -1.45f;
            model.rightLeg.yRot = 0.22f;
            model.leftLeg.xRot = -1.45f;
            model.leftLeg.yRot = -0.12f;
            model.rightArm.xRot = -0.62f;
            model.rightArm.yRot = -0.25f;
            model.leftArm.xRot = -0.58f;
            model.leftArm.yRot = 0.3f;
            model.head.xRot = 0.55f;
            model.head.zRot = 0.22f;
            parts.forEach(part -> part.render(pose, consumer, light, overlay));
            pose.popPose();
            // The book in his lap, under his hands.
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
            pose.translate(0, 0.27, -0.02);
            pose.mulPose(Axis.XP.rotationDegrees(90 + 12));
            pose.scale(0.42f, 0.42f, 0.42f);
            Minecraft.getInstance().getItemRenderer().renderStatic(
                    new ItemStack(com.example.shatteredislands.lore.Lore.BOOKS.get(3).get()), ItemDisplayContext.FIXED,
                    light, overlay, pose, buffers, corpse.getLevel(), 0);
            pose.popPose();
        }

        private static void place(net.minecraft.client.model.geom.ModelPart part, float x, float y, float z,
                                  float xRot, float yRot, float zRot) {
            part.setPos(x, y, z);
            part.setRotation(xRot, yRot, zRot);
        }
    }

    static final class Prop implements BlockEntityRenderer<PropBlockEntity> {
        @Override
        public void render(PropBlockEntity prop, float partialTick, PoseStack pose, MultiBufferSource buffers,
                           int light, int overlay) {
            ItemStack item = prop.item();
            BlockState state = prop.getBlockState();
            if (item.isEmpty() || !(state.getBlock() instanceof PropBlock)) {
                return;
            }
            Direction facing = state.getValue(PropBlock.FACING);
            // Turned so local +Z is towards what it leans or hangs on (the item's front faces local -Z).
            float toward = facing.getAxis() == Direction.Axis.Z ? (facing == Direction.SOUTH ? 0 : 180) : (facing == Direction.EAST ? 90 : -90);
            RandomSource random = RandomSource.create(prop.getBlockPos().asLong());
            int copies = Math.min(item.getCount(), item.getCount() > 8 ? 4 : item.getCount() > 1 ? 2 : 1);
            var items = Minecraft.getInstance().getItemRenderer();
            pose.pushPose();
            switch (state.getValue(PropBlock.POSE)) {
                case LYING -> {
                    for (int i = 0; i < copies; i++) {
                        pose.pushPose();
                        pose.translate(0.5 + (random.nextFloat() - 0.5) * 0.35, 1 / 64f + i / 48f, 0.5 + (random.nextFloat() - 0.5) * 0.35);
                        pose.mulPose(Axis.YP.rotationDegrees(random.nextFloat() * 360));
                        pose.mulPose(Axis.XP.rotationDegrees(90));
                        pose.scale(0.5f, 0.5f, 0.5f);
                        items.renderStatic(item, ItemDisplayContext.FIXED, light, overlay, pose, buffers, prop.getLevel(), i);
                        pose.popPose();
                    }
                }
                case HANGING -> {
                    pose.translate(0.5, 0.55, 0.5);
                    pose.mulPose(Axis.YP.rotationDegrees(toward));
                    pose.translate(0, 0, 0.4375);
                    pose.mulPose(Axis.ZP.rotationDegrees((random.nextFloat() - 0.5f) * 16));
                    pose.scale(0.5f, 0.5f, 0.5f);
                    items.renderStatic(item, ItemDisplayContext.FIXED, light, overlay, pose, buffers, prop.getLevel(), 0);
                }
                case LEANING -> {
                    // Tools (drawn corner to corner) turned handle down and bigger; anything else upright.
                    boolean tool = item.getItem() instanceof net.minecraft.world.item.TieredItem;
                    float scale = tool ? 0.75f : 0.5f;
                    for (int i = 0; i < copies; i++) {
                        pose.pushPose();
                        pose.translate(0.5, 0, 0.5);
                        pose.mulPose(Axis.YP.rotationDegrees(toward));
                        pose.translate((i - (copies - 1) / 2f) * 0.3, scale * 0.53, 0.38 - scale * 0.1);
                        pose.mulPose(Axis.XP.rotationDegrees(tool ? 16 : 12));     // top back against the wall
                        pose.mulPose(Axis.ZP.rotationDegrees((tool ? 45 : 0) + (random.nextFloat() - 0.5f) * 10));
                        pose.scale(scale, scale, scale);
                        items.renderStatic(item, ItemDisplayContext.FIXED, light, overlay, pose, buffers, prop.getLevel(), i);
                        pose.popPose();
                    }
                }
                case STANDING -> {
                    for (int i = 0; i < copies; i++) {
                        pose.pushPose();
                        pose.translate(0.5, 0, 0.5);
                        pose.mulPose(Axis.YP.rotationDegrees(toward + (random.nextFloat() - 0.5f) * 40));
                        pose.translate((i - (copies - 1) / 2f) * 0.25, 0.25, (random.nextFloat() - 0.5f) * 0.15);
                        pose.scale(0.5f, 0.5f, 0.5f);
                        items.renderStatic(item, ItemDisplayContext.FIXED, light, overlay, pose, buffers, prop.getLevel(), i);
                        pose.popPose();
                    }
                }
                case FALLEN_BOOK -> {
                    // Built facing north; its north end lifted onto the lectern's foot.
                    pose.translate(0.5, 0, 0.5);
                    pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
                    pose.translate(-0.5, 0, -0.5);
                    pose.translate(0.5, 0, 7 / 16f);
                    pose.mulPose(Axis.XP.rotationDegrees(14));
                    pose.translate(-0.5, 0, -7 / 16f);
                    model(FALLEN_BOOK, state, pose, buffers, light, overlay);
                }
            }
            pose.popPose();
        }
    }
}
