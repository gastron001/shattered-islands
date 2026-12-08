package com.example.shatteredislands.client.wings;

import com.example.shatteredislands.ShatteredIslands;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * A pair of great wings of solarium blades: a gold shoulder joint and an upper arm to a gold
 * elbow, twin forearm rods to a gold wrist, a short hand past it, and from that frame a dense fan
 * of long tapering solarium blades in place of feathers — the longest along the hand, shorter
 * ones along the forearm and upper arm, with a row of short covert blades laid over them. At rest
 * half folded and swept back from the shoulders, standing out behind the body in a V; stretched
 * fully open in flight and beating forward and back. Worn by the winged animals (tilted so the
 * blades trail back over them) and
 * by players wearing Solarium Wings.
 * Texture: textures/entity/metal_wings.png (tools/make_wing_textures.py).
 *
 * <p>Each wing is built in its own vertical plane: the arm runs out along x, and the blades hang
 * from it, turned about z (toward +y, down) by an angle that differs folded and spread. Each blade sits at
 * its own depth (see {@link #MAIN_STEP}) so no two lie in one plane.
 */
public final class MetalWings {
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "metal_wings"), "main");
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/entity/metal_wings.png");

    private static final float UPPER_ARM = 10, FOREARM = 12, HAND = 7;
    private static final int GLOW = 8;
    /**
     * At rest, the angle of each bone (shoulder, elbow, wrist) in the wing's plane, 0 straight out,
     * +pi/2 straight down: half folded, the arm up, the forearm and hand bent down and out, so the
     * wing keeps its width; then the whole wing is swept back by {@link #REST_SWEEP}.
     */
    private static final float[] BONE_FOLDED = {-1.0f, 0.6f, 1.1f};
    /** At rest, how far each wing is turned back from the shoulders: a V seen from above, standing out behind. */
    private static final float REST_SWEEP = 0.9f;
    /** How far each wing's root sits from the middle of the back, in model pixels (see {@link #setShoulderWidth}). */
    private static final float SHOULDER = 2.5f;

    /**
     * One blade: the bone it grows from (0 upper arm, 1 forearm, 2 hand), where along it, how long,
     * its angle to the bone spread, its angle in the wing's plane folded (so it hangs down whatever
     * the bones do), and how far out it sits over the others.
     */
    private record Blade(int bone, float at, float length, float spread, float folded, float depth) {}

    private static final Blade[] BLADES = blades();
    /** A box's lower face (+y, down in a model), and all its faces but that. */
    private static final java.util.Set<net.minecraft.core.Direction> LOWER_EDGE = java.util.EnumSet.of(net.minecraft.core.Direction.UP),
            ALL_BUT_LOWER_EDGE = java.util.EnumSet.complementOf(java.util.EnumSet.of(net.minecraft.core.Direction.UP));
    /**
     * A blade's middle and tip without the face where each starts: it lies in the end face of the piece
     * before (z-fighting with it) and is hidden inside it anyway. That face is WEST on both wings, as a
     * mirrored box swaps its x sides.
     */
    private static final java.util.Set<net.minecraft.core.Direction> MIDDLE_FACES = java.util.EnumSet.complementOf(
            java.util.EnumSet.of(net.minecraft.core.Direction.UP, net.minecraft.core.Direction.WEST)),
            TIP_FACES = java.util.EnumSet.complementOf(java.util.EnumSet.of(net.minecraft.core.Direction.WEST));

    /**
     * Blades lie in parallel planes (they only turn in the wing's plane), so two at the same depth flicker
     * where they overlap (z-fighting): each sits at a depth of its own, {@link #MAIN_STEP} apart, and the
     * coverts in a layer of their own further out, clear of the upper arm's face.
     */
    private static final float MAIN_STEP = 0.066f, COVERT_DEPTH = 0.80f, COVERT_STEP = 0.022f;

    private static Blade[] blades() {
        java.util.List<Blade> list = new java.util.ArrayList<>();
        float[][] primary = {{7, 24}, {5.5f, 22}, {4, 20}, {2.5f, 18}, {1, 16}};          // along the hand, longest outermost
        for (int i = 0; i < primary.length; i++) {
            list.add(new Blade(2, primary[i][0], primary[i][1], 0.12f + 0.2f * i, 1.45f + 0.04f * i, MAIN_STEP * list.size()));
        }
        float[][] secondary = {{11, 15}, {8.5f, 14}, {6, 13}, {3.5f, 12}, {1, 11}};       // along the forearm
        for (int i = 0; i < secondary.length; i++) {
            list.add(new Blade(1, secondary[i][0], secondary[i][1], 1.1f + 0.07f * i, 1.6f + 0.03f * i, MAIN_STEP * list.size()));
        }
        float[][] tertiary = {{8.5f, 10}, {5.5f, 8.5f}, {2.5f, 7}};                       // along the upper arm
        for (int i = 0; i < tertiary.length; i++) {
            list.add(new Blade(0, tertiary[i][0], tertiary[i][1], 1.45f + 0.06f * i, 1.75f + 0.03f * i, MAIN_STEP * list.size()));
        }
        int covert = 0;
        for (float at : new float[]{5, 2}) {                                                // coverts laid over them
            list.add(new Blade(2, at, 7, 0.55f, 1.5f, COVERT_DEPTH + COVERT_STEP * covert++));
        }
        for (float at : new float[]{10, 7, 4, 1}) {
            list.add(new Blade(1, at, 7, 0.9f, 1.55f, COVERT_DEPTH + COVERT_STEP * covert++));
        }
        for (float at : new float[]{8, 4}) {
            list.add(new Blade(0, at, 5, 1.2f, 1.7f, COVERT_DEPTH + COVERT_STEP * covert++));
        }
        return list.toArray(new Blade[0]);
    }

    private final ModelPart[] mount = new ModelPart[2], wing = new ModelPart[2], elbow = new ModelPart[2], wrist = new ModelPart[2];
    private final ModelPart[][] blade = new ModelPart[2][BLADES.length];

    public MetalWings(ModelPart root) {
        String[] sides = {"right", "left"};
        for (int i = 0; i < 2; i++) {
            mount[i] = root.getChild(sides[i] + "_mount");
            wing[i] = mount[i].getChild(sides[i] + "_wing");
            elbow[i] = wing[i].getChild("elbow");
            wrist[i] = elbow[i].getChild("wrist");
            ModelPart[] bones = {wing[i], elbow[i], wrist[i]};
            for (int b = 0; b < BLADES.length; b++) {
                blade[i][b] = bones[BLADES[b].bone].getChild("blade_" + b);
            }
        }
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        for (int side = 0; side < 2; side++) {
            float s = side == 0 ? 1 : -1;   // right wing reaches +x, left wing -x
            boolean m = side == 1;
            // The mount only turns the whole wing back (rest) or not (spread): a part of its own, so
            // that turn comes after the wing has folded in its plane, not before.
            PartDefinition mountPart = root.addOrReplaceChild(side == 0 ? "right_mount" : "left_mount",
                    CubeListBuilder.create(), PartPose.offset(s * SHOULDER, 0, 0));
            PartDefinition shoulder = mountPart.addOrReplaceChild(side == 0 ? "right_wing" : "left_wing", CubeListBuilder.create()
                            .texOffs(0, 0).mirror(m).addBox(-1.5f, -1.5f, -1.5f, 3, 3, 3)                  // shoulder joint
                            .texOffs(32, 0).mirror(m).addBox(-0.5f, -0.5f, -3, 1, 1, 2)                     // socket into the back
                            .texOffs(0, 8).mirror(m).addBox(s > 0 ? 0 : -UPPER_ARM, -0.75f, -0.75f, UPPER_ARM, 1.5f, 1.5f),
                    PartPose.ZERO);
            PartDefinition elbowPart = shoulder.addOrReplaceChild("elbow", CubeListBuilder.create()
                            .texOffs(12, 0).mirror(m).addBox(-1.25f, -1.25f, -1.25f, 2.5f, 2.5f, 2.5f)     // elbow joint
                            .texOffs(0, 12).mirror(m).addBox(s > 0 ? 0 : -FOREARM, -1.5f, -0.5f, FOREARM, 1, 1)
                            .texOffs(0, 12).mirror(m).addBox(s > 0 ? 0 : -FOREARM, 0.5f, -0.5f, FOREARM, 1, 1),
                    PartPose.offset(s * UPPER_ARM, 0, 0));
            PartDefinition wristPart = elbowPart.addOrReplaceChild("wrist", CubeListBuilder.create()
                            .texOffs(24, 0).mirror(m).addBox(-1, -1, -1, 2, 2, 2)                           // wrist joint
                            .texOffs(0, 12).mirror(m).addBox(s > 0 ? 0 : -HAND, -0.5f, -0.5f, HAND, 1, 1),  // hand
                    PartPose.offset(s * FOREARM, 0, 0));
            PartDefinition[] bones = {shoulder, elbowPart, wristPart};
            for (int b = 0; b < BLADES.length; b++) {
                Blade bl = BLADES[b];
                float len = bl.length, base = len * 0.5f + 0.5f, mid = len * 0.3f, tip = len * 0.2f;
                // A blade tapers in three steps from a broad root to a needle point. The lower edge of the root
                // and of the middle is a face of its own, reading the root strip's darkest row (18): the red-orange
                // seen along the foot of the root's side, not the pale row its upper edge shows.
                float rootX = s > 0 ? -0.5f : -base + 0.5f, midX = s > 0 ? len * 0.5f : -len * 0.8f;
                bones[bl.bone].addOrReplaceChild("blade_" + b, CubeListBuilder.create()
                                .texOffs(0, 16).mirror(m).addBox(rootX, -0.8f, -0.25f, base, 1.6f, 0.5f, ALL_BUT_LOWER_EDGE)
                                .texOffs(0, 18).mirror(m).addBox(rootX, -0.8f, -0.25f, base, 1.6f, 0.5f, LOWER_EDGE)
                                .texOffs(0, 20).mirror(m).addBox(midX, -0.5f, -0.2f, mid, 1, 0.4f, MIDDLE_FACES)
                                .texOffs(0, 18).mirror(m).addBox(midX, -0.5f, -0.2f, mid, 1, 0.4f, LOWER_EDGE)
                                .texOffs(0, 24).mirror(m).addBox(s > 0 ? len * 0.8f : -len, -0.25f, -0.15f, tip, 0.5f, 0.3f, TIP_FACES),
                        PartPose.offset(s * bl.at, 0, bl.depth));
            }
        }
        return LayerDefinition.create(mesh, 64, 32);
    }

    /**
     * Poses the wings: {@code open} 0 at rest, half folded and swept back from the shoulders, 1
     * spread and fully stretched; {@code flap} the beat in radians, positive sweeping the wings
     * forward (toward the faces of the blades), negative back.
     */
    public void pose(float open, float flap) {
        float beat = flap * open;
        // The forward stroke is the power stroke: it reaches further, and the forearm and hand
        // whip round after it so the tips curl in toward the front; the stroke back is gentler.
        boolean power = beat > 0;
        for (int i = 0; i < 2; i++) {
            float s = i == 0 ? 1 : -1;   // +yRot turns the +x wing toward -z, the front
            mount[i].yRot = -s * Mth.lerp(open, REST_SWEEP, 0);
            wing[i].zRot = s * (Mth.lerp(open, BONE_FOLDED[0], -0.55f) + beat * 0.15f);
            wing[i].yRot = s * (Mth.lerp(open, -0.12f, -0.25f) + beat * (power ? 1.1f : 0.7f));
            wing[i].xRot = Mth.lerp(open, 0.2f, 0.15f);
            elbow[i].zRot = s * Mth.lerp(open, BONE_FOLDED[1] - BONE_FOLDED[0], 0.2f);
            elbow[i].yRot = s * beat * (power ? 0.6f : 0.3f);
            wrist[i].zRot = s * Mth.lerp(open, BONE_FOLDED[2] - BONE_FOLDED[1], -0.15f);
            wrist[i].yRot = s * beat * (power ? 0.7f : 0.3f);
            for (int b = 0; b < BLADES.length; b++) {
                Blade bl = BLADES[b];
                blade[i][b].zRot = s * Mth.lerp(open, bl.folded - BONE_FOLDED[bl.bone], bl.spread);
            }
        }
    }

    /**
     * Sets how far apart the wings' roots are: each this many model pixels from the middle of the
     * back. Players keep the default; the animals have them wider, out past their heads.
     */
    public void setShoulderWidth(float fromMiddle) {
        for (int i = 0; i < 2; i++) {
            mount[i].x = (i == 0 ? 1 : -1) * fromMiddle;
        }
    }

    public void render(PoseStack pose, MultiBufferSource buffers, int light) {
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        // Solarium gives off a little light of its own, so the wings never go fully dark.
        light = LightTexture.pack(Math.max(LightTexture.block(light), GLOW), LightTexture.sky(light));
        for (ModelPart part : mount) {
            part.render(pose, buffer, light, OverlayTexture.NO_OVERLAY);
        }
    }

    /** How open and how flapping the wings are now, for something that is or is not in the air. */
    public static float[] motion(boolean airborne, float ageInTicks) {
        float open = airborne ? 1 : 0;
        // Skewed so the forward (power) stroke takes about a third of each beat and the return the rest.
        float phase = ageInTicks * 0.6f;
        float flap = airborne ? Mth.sin(phase + 0.5f * Mth.sin(phase)) * 0.6f : Mth.sin(ageInTicks * 0.05f) * 0.03f;
        return new float[]{open, flap};
    }
}
