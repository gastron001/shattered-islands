package com.example.shatteredislands.client.wings;

import com.example.shatteredislands.wings.Wings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.WeakHashMap;

/** Draws the metal wings (MetalWings) on the winged animals, on players wearing Solarium Wings, and on armor stands. */
public final class WingLayers {
    /** How far open each creature's wings are, eased frame by frame so they do not snap. */
    private static final Map<LivingEntity, Float> OPEN = new WeakHashMap<>();

    private WingLayers() {}

    private static float open(LivingEntity entity, boolean airborne) {
        float now = OPEN.getOrDefault(entity, 0f);
        now += ((airborne ? 1 : 0) - now) * 0.12f;
        OPEN.put(entity, now);
        return now;
    }

    /**
     * On an animal's back: x, y, z (model pixels) of the point between the shoulders, and the
     * wings' size there. Babies get them at half size, like the rest of their body.
     */
    public static class Animal<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
        /**
         * The wings' roots, each this far from the middle of the back (model pixels, before the
         * layer's scale): out past the sides of the head, so it does not bump into them.
         */
        private static final float ANIMAL_SHOULDER = 9;
        private final MetalWings wings;
        private final float y, z, scale;

        public Animal(RenderLayerParent<T, M> parent, MetalWings wings, float y, float z, float scale) {
            super(parent);
            this.wings = wings;
            this.y = y;
            this.z = z;
            this.scale = scale;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing,
                           float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            if (entity.isInvisible()) {
                return;
            }
            pose.pushPose();
            if (entity.isBaby()) {
                pose.scale(0.5f, 0.5f, 0.5f);
                pose.translate(0, 1.5f, 0);
            }
            pose.translate(0, y / 16, z / 16);
            pose.scale(scale, scale, scale);
            boolean airborne = !entity.onGround() && entity.getDeltaMovement().y < -0.02;
            float[] motion = MetalWings.motion(true, ageInTicks);
            float open = open(entity, airborne);
            // Tip the wings back so the blades trail along the animal's back instead of hanging
            // down through its body; spread, they rise a little more.
            pose.mulPose(Axis.XP.rotation(Mth.lerp(open, 1.65f, 1.2f)));
            wings.setShoulderWidth(ANIMAL_SHOULDER);
            wings.pose(open, motion[1]);
            wings.render(pose, buffers, light);
            pose.popPose();
        }
    }

    /** On the back of a player wearing Solarium Wings (chest, Curios or Accessories slot): spread and flapping while they fly. */
    public static class Player extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private final MetalWings wings;

        public Player(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, MetalWings wings) {
            super(parent);
            this.wings = wings;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                           float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            if (player.isInvisible() || Wings.worn(player, true).isEmpty()) {
                return;
            }
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            pose.translate(0, 0.5f / 16, 2.6f / 16);   // high on the back, at the top of the shoulders
            pose.scale(0.75f, 0.75f, 0.75f);
            // Spread and beating only when they are flown, not in any fall: the client knows that of
            // its own player; of others, it is taken from being up off the ground and not dropping fast.
            boolean airborne = player == net.minecraft.client.Minecraft.getInstance().player ? player.getAbilities().flying
                    : !player.onGround() && !player.isFallFlying() && player.getY() - player.yo > -0.45;
            float[] motion = MetalWings.motion(true, ageInTicks * (player.getAbilities().flying ? 1.3f : 1));
            wings.pose(open(player, airborne), motion[1]);
            wings.render(pose, buffers, light);
            pose.popPose();
        }
    }

    /**
     * On the back of an armor stand wearing Solarium Wings in its chest slot, in the pose set on them
     * (see StandWings): folded, spread, or beating; eased from one to the next.
     */
    public static class Stand extends RenderLayer<net.minecraft.world.entity.decoration.ArmorStand,
            net.minecraft.client.model.ArmorStandArmorModel> {
        private final MetalWings wings;

        public Stand(RenderLayerParent<net.minecraft.world.entity.decoration.ArmorStand,
                net.minecraft.client.model.ArmorStandArmorModel> parent, MetalWings wings) {
            super(parent);
            this.wings = wings;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, net.minecraft.world.entity.decoration.ArmorStand stand,
                           float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            net.minecraft.world.item.ItemStack worn = stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
            // Shown on invisible stands too, as their armor is: a way to display them on their own.
            if (!worn.is(Wings.SOLARIUM_WINGS.get())) {
                return;
            }
            com.example.shatteredislands.wings.StandWings.Pose state = com.example.shatteredislands.wings.StandWings.pose(worn);
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            pose.translate(0, 0.5f / 16, 2.6f / 16);   // as on a player: high on the back
            pose.scale(0.75f, 0.75f, 0.75f);
            float flap = state == com.example.shatteredislands.wings.StandWings.Pose.BEATING
                    ? MetalWings.motion(true, ageInTicks)[1] : 0;
            wings.pose(open(stand, state != com.example.shatteredislands.wings.StandWings.Pose.FOLDED), flap);
            wings.render(pose, buffers, light);
            pose.popPose();
        }
    }
}
