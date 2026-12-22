package com.example.shatteredislands.client.boss;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.depths.ColossusFightView;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.world.depths.ColossusStrike;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Random;

/**
 * The Relic Colossus: a great armoured ball with one glowing eye and a burning gash of a mouth, slung
 * low between four massive limbs whose hooded knees stand higher than it does. The ball is a dark core under a shell of plates set in rings
 * around the eye. The limbs are beams and pistons with whatever the thing has gathered crushed onto
 * them: stone blocks, columns, slabs, girders, pipes, anvils, gears, shields and giant swords. The
 * same wreckage lies heaped on the shell, as armour.
 *
 * <p>One model pixel is a sixteenth of a block, as on blocks; the model is {@link RelicColossus#HEIGHT}
 * blocks tall. Every box is one of the {@link Piece}s, whose place in the texture is written there.
 * Textures: textures/entity/relic_colossus.png and relic_colossus_glow.png, painted by
 * tools/make_relic_colossus_textures.py, which reads the pieces from this file.
 *
 * <p>Bones, for posing it later: "body" (turns about the ball's middle), in it "eye" and, for each
 * limb, "{limb}_upper" holding "{limb}_middle" holding "{limb}_lower" holding "{limb}_claw" (and the middle one its "{limb}_hood"), with the
 * limbs named in {@link #LIMBS}. Each limb bone runs along its own +y, and has the wreckage on it on a child "armour",
 * which it sheds into a disc round it when it spins ({@link #setSpin}), its bare limbs lying in a square round it
 * ({@link #setSquare}); it leans back to cool ({@link #setRecline}).
 *
 * <p>In a fight the limbs reach far out (client/depths/ColossusFightView says where their feet are): each of
 * their bones then telescopes, drawn as several of itself sliding out of one another ({@link #drawLimb}). Out
 * of its cave all four are put so, to stand where they are while the ball moves, turns, rises and comes down.
 * The plate over the vent on its back opens ({@link #openVent}), for its cooling module; one front limb may be
 * lost ({@link #setLost}), and is then drawn by itself, lying where it fell ({@link #setManipulatorOnly}).
 */
public class RelicColossusModel extends HierarchicalModel<RelicColossus> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "relic_colossus"), "main");

    public static final String[] LIMBS = {"back_left_leg", "back_right_leg", "front_left_leg", "front_right_leg"};

    private static final int TEXTURE_WIDTH = 1024, TEXTURE_HEIGHT = 256;

    /** A box: where its faces are unfolded in the texture (u, v), and its width, height and depth. */
    private enum Piece {
        // The shell's plates, and the core under them.
        PLATE_ALLOY(232, 88, 42, 40, 5),
        PLATE_CIRCUIT(326, 88, 42, 40, 5),
        PLATE_VENT(420, 88, 42, 40, 5),
        PLATE_STONE(514, 88, 42, 40, 5),
        PLATE_GLYPH(608, 88, 42, 40, 5),
        PLATE_BRONZE(702, 88, 42, 40, 5),
        PLATE_RUNE(796, 88, 42, 40, 5),
        PLATE_CRACKED(890, 88, 42, 40, 5),
        CORE(204, 134, 40, 38, 4),
        RIB(44, 178, 45, 9, 8),
        // The eye.
        SOCKET_STONE(0, 88, 28, 16, 30),
        SOCKET_METAL(116, 88, 28, 16, 30),
        RIM(736, 134, 23, 7, 14),
        PUPIL(810, 134, 18, 18, 3),
        IRIS_INNER(904, 134, 19, 17, 3),
        IRIS_OUTER(948, 134, 19, 17, 3),
        LENS_EDGE(0, 178, 19, 17, 3),
        MAW(150, 178, 23, 11, 6),
        // The limbs' own machinery.
        JOINT(96, 0, 40, 40, 40),
        KNUCKLE(420, 134, 18, 18, 18),
        BEAM(0, 0, 24, 64, 24),
        PISTON(286, 0, 6, 64, 6),
        COLLAR(68, 134, 34, 9, 34),
        CLAW(454, 0, 20, 42, 16),
        TALON(292, 134, 15, 32, 9),
        CARAPACE(678, 0, 44, 46, 8),
        // What it has gathered.
        BRICKS(782, 0, 24, 24, 24),
        CHISELED(878, 0, 24, 24, 24),
        METAL_BLOCK(340, 134, 20, 20, 20),
        SLAB_STONE(526, 0, 30, 48, 8),
        SLAB_METAL(602, 0, 30, 48, 8),
        COLUMN(390, 0, 16, 48, 16),
        SPIRE(310, 0, 10, 56, 10),
        GIRDER(350, 0, 10, 56, 10),
        PIPE(974, 0, 8, 40, 8),
        SHIELD(0, 134, 30, 40, 4),
        GEAR_HUB(592, 134, 20, 20, 8),
        GEAR_BAR(208, 178, 38, 9, 6),
        ANVIL_TOP(492, 134, 32, 12, 18),
        ANVIL_WAIST(852, 134, 16, 10, 10),
        ANVIL_BASE(648, 134, 26, 8, 18),
        BLADE(256, 0, 12, 72, 3),
        HILT_GUARD(296, 178, 30, 6, 6),
        HILT_GRIP(984, 88, 5, 20, 5),
        // The cooling module under the vent: its case, the coils round it, the light at its end, its fins.
        MODULE_CASE(0, 200, 28, 28, 24),
        MODULE_COIL(110, 200, 32, 32, 4),
        MODULE_CAP(186, 200, 16, 16, 8),
        MODULE_FIN(240, 200, 3, 22, 18);

        final int u, v, w, h, d;

        Piece(int u, int v, int w, int h, int d) {
            this.u = u;
            this.v = v;
            this.w = w;
            this.h = h;
            this.d = d;
        }
    }

    /** The things it has gathered that can be crushed onto it. */
    private enum Relic { BRICKS, CHISELED, METAL_BLOCK, SLAB_STONE, SLAB_METAL, COLUMN, GIRDER, PIPE, SHIELD, GEAR, ANVIL, SWORD }

    // The ball: its middle's height above the ground, and the radius the shell's plates sit at.
    private static final float CENTRE = 226, SHELL = 112, CORE = 100;
    /** How high the middle of a foot's joint is. */
    private static final float FOOT = 49.4f;
    /** How far the ball is turned down, to look at what is in front of its feet. */
    private static final float TILT = 0.06f;
    /** The rings of plates around the eye: angle from the eye's direction in degrees, and plates in it. */
    private static final int[][] RINGS = {{42, 14}, {62, 16}, {82, 17}, {102, 17}, {122, 16}, {142, 13}, {162, 8}};

    /**
     * A limb's bones, from {@link #LIMBS}; how it points; its knee, shin and foot as built ({@link #GREAT} or
     * {@link #SMALL}); and where its foot is now, if not where it was built (see {@link #setFoot}).
     */
    private static final class Limb {
        final ModelPart upper, middle, hood, lower, claw;
        /** The wreckage on its upper, middle and lower bone; then the hood over its knee. */
        final ModelPart[] armour;
        final ModelPart[] fingers = new ModelPart[FINGERS.length];
        /** How far it lies in the square round the ball, 0 to 1 (see #setSquare). */
        float square;
        final Vector3f hip, side;
        final float[] built;
        final float upperLength, middleLength, lowerLength;
        Vector3f foot, palm = DOWN;
        float grip, laid, unfolded;
        boolean lost;

        Limb(ModelPart body, String name, float yaw, float[] built) {
            upper = body.getChild(name + "_upper");
            middle = upper.getChild(name + "_middle");
            hood = middle.getChild(name + "_hood");
            lower = middle.getChild(name + "_lower");
            claw = lower.getChild(name + "_claw");
            armour = new ModelPart[] {upper.getChild("armour"), middle.getChild("armour"), lower.getChild("armour"), hood};
            for (int i = 0; i < fingers.length; i++) {
                fingers[i] = claw.getChild("finger_" + i);
            }
            this.built = built;
            side = new Vector3f(sin(rad(yaw)), 0, cos(rad(yaw)));
            hip = Builder.at(side, HIP_OUT, HIP_HEIGHT);
            upperLength = (float) Math.hypot(built[0] - HIP_OUT, built[1] - HIP_HEIGHT);
            middleLength = (float) Math.hypot(built[2] - built[0], built[3] - built[1]);
            lowerLength = (float) Math.hypot(built[4] - built[2], built[3] - FOOT);
        }
    }

    /** A limb as built: how far out and up its knee is, its shin, and how far out its foot (model pixels). */
    private static final float[] GREAT = {206, 410.3f, 276, 300, 292}, SMALL = {196, 346, 258, 258, 270};

    private static final Vector3f DOWN = new Vector3f(0, 1, 0);

    /** Tells how light it is at a point of the whole model. */
    public interface Lighting {
        int at(Vector3f point);
    }

    /** Where a limb's hip is, out from the ball's middle and up. */
    private static final float HIP_OUT = 92, HIP_HEIGHT = CENTRE + 34;
    /** A claw's fingers: the ways they point, in degrees. */
    private static final float[] FINGERS = {-84, -30, 30, 84, 180};

    private final ModelPart root, colossus, body, eye, lid, hatch, module, cap;
    /** One of its magnetic manipulators, by itself: a rod, a little bigger than what one holds in a hand. */
    private final ModelPart rod;
    /** What is left of it in the storm (StormView): the two halves of its ball, and the rams between them. */
    public enum Husk { LOWER, UPPER, RAMS }

    private final ModelPart[] husks;
    /** Which of those is drawn, by itself; or null. */
    private Husk huskOnly;
    /** How far the lid swings up and out, hinged at its top (radians). */
    private static final float LID_OPEN = 1.75f;
    /** How big the rod is drawn, of its pieces' size. */
    private static final float ROD_SCALE = 0.4f;
    /** The cooling module's fins, each slid out from inside its case. */
    private final ModelPart[] fins = new ModelPart[4];
    /** How deep in the ball the module's middle is when it is in, and when it is all the way out (model pixels from its middle, toward its back). */
    private static final float MODULE_IN = 64, MODULE_OUT = 124;
    /** Where a fin is inside the case, and all the way out. */
    private static final float FIN_IN = -16, FIN_OUT = 6;
    /** The limbs, as in {@link #LIMBS} but the front ones first: left front, right front, left back, right back. */
    private final Limb[] limbs;
    /** Whether the legs it does not reach out with are not to be seen; and the rest of it but those it reaches out with. */
    private boolean legsHidden, bodyHidden;
    /** Where the ground is, if the ball has been raised or lowered over its feet (model pixels, down). */
    private float ground;
    /** Whether only the front limb it has lost is drawn, lying on the ground. */
    private boolean manipulatorOnly;
    private Lighting lighting;
    /** How far open its eye is when all of it is drawn: as the glow is (see RelicColossusRenderer#renderEye), or one would stick out of the other. */
    private float lids = 1;
    /** How far to the side the ball hangs from where it was built, with the hips. */
    private float lean;
    /** How far the limbs' wreckage has gone into the disc (0 to 1), and how far the disc has turned (radians). */
    private float shed, discTurn;
    /** How far the disc sags toward its back, overheated (radians). */
    private float droop;
    /** How far it leans back, its back down (radians). */
    private float recline;
    /** How high the disc is over the ground (model pixels), and where its pieces begin and end from the middle. */
    private static final float DISC_UP = 40, DISC_IN = 112, DISC_OUT = 272;
    /** Below 0, the whole model is drawn; else only its eye, open this far. */
    private float eyeOnly = -1;
    /** The colour all of it is drawn in, if not its own. */
    private int shade = -1;
    /** The light a layer of glow is drawn with (EyesLayer). */
    private static final int GLOW_LIGHT = 15728640;

    public RelicColossusModel(ModelPart root) {
        this.root = root;
        this.colossus = root.getChild("colossus");
        this.body = colossus.getChild("body");
        this.eye = body.getChild("eye");
        this.lid = body.getChild("vent").getChild("lid");
        this.rod = root.getChild("rod");
        this.husks = new ModelPart[] {root.getChild("husk_lower"), root.getChild("husk_upper"), root.getChild("husk_rams")};
        rod.visible = false;
        for (ModelPart husk : husks) {
            husk.visible = false;
        }
        rod.xScale = rod.yScale = rod.zScale = ROD_SCALE;
        this.hatch = body.getChild("hatch");
        this.module = body.getChild("module");
        this.cap = module.getChild("cap");
        for (int i = 0; i < fins.length; i++) {
            fins[i] = module.getChild("fin" + i).getChild("blade");
        }
        this.limbs = new Limb[] {new Limb(body, LIMBS[2], ColossusStrike.LEG_YAW[0], GREAT), new Limb(body, LIMBS[3], ColossusStrike.LEG_YAW[1], GREAT),
                new Limb(body, LIMBS[0], ColossusStrike.LEG_YAW[2], SMALL), new Limb(body, LIMBS[1], ColossusStrike.LEG_YAW[3], SMALL)};
    }

    @Override
    public ModelPart root() {
        return root;
    }

    /** Draws only the eye from now on, its lids {@code open} from 0 to 1; below 0, everything again. */
    void setEyeOnly(float open) {
        eyeOnly = open;
    }

    /** Draws it in that colour from now on; -1 for its own. */
    void setShade(int shade) {
        this.shade = shade;
    }

    void showEye(boolean show) {
        eye.visible = show;
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int colour) {
        // Never red, however much it is hurt.
        overlay = OverlayTexture.NO_OVERLAY;
        if (shade != -1) {
            colour = shade;
        }
        if (manipulatorOnly || huskOnly != null) {
            ModelPart only = huskOnly != null ? husks[huskOnly.ordinal()] : rod;
            pose.pushPose();
            root.translateAndRotate(pose);
            only.visible = true;
            only.render(pose, buffer, light, overlay, colour);
            only.visible = false;
            pose.popPose();
            return;
        }
        if (eyeOnly < 0) {
            if (bodyHidden) {
                // Only the limbs that reach out of the dark (its eye is drawn by itself, over the dark: DepthsView).
                for (Limb limb : limbs) {
                    if (limb.foot != null) {
                        pose.pushPose();
                        root.translateAndRotate(pose);
                        colossus.translateAndRotate(pose);
                        drawLimb(limb, pose, buffer, light, overlay, colour);
                        pose.popPose();
                    }
                }
                return;
            }
            for (Limb limb : limbs) {
                limb.upper.visible = limb.foot == null && !limb.lost && !legsHidden;
            }
            eye.yScale = lids;
            super.renderToBuffer(pose, buffer, light, overlay, colour);
            eye.yScale = 1;
            for (Limb limb : limbs) {
                limb.upper.visible = true;
                if (limb.foot != null || limb.lost) {
                    pose.pushPose();
                    root.translateAndRotate(pose);
                    colossus.translateAndRotate(pose);
                    drawLimb(limb, pose, buffer, light, overlay, colour);
                    pose.popPose();
                }
            }
            return;
        }
        pose.pushPose();
        root.translateAndRotate(pose);
        colossus.translateAndRotate(pose);
        body.translateAndRotate(pose);
        eye.yScale = eyeOnly;
        eye.render(pose, buffer, light, overlay, colour);
        eye.yScale = 1;
        pose.popPose();
    }

    /** It stands still, but for what the fight has its eye and front limbs do. */
    @Override
    public void setupAnim(RelicColossus colossus, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float netHeadYaw, float headPitch) {
        if (manipulatorOnly || huskOnly != null) {
            return;
        }
        resetSpin();
        ColossusFightView.pose(this, colossus);
    }

    /** @param out how far the rams are out (blocks) */
    void setHusk(Husk only, float out) {
        huskOnly = only;
        husks[Husk.RAMS.ordinal()].yScale = out / 4;
    }

    public void setLids(float open) {
        lids = open;
    }

    /** Hangs the ball, and the hips with it, that far to the side (+x). */
    public void setLean(float lean) {
        this.lean = lean;
        body.x = body.getInitialPose().x + lean;
    }

    /** Turns the eye to look at a point of the whole model; null for straight ahead. */
    public void lookAt(Vector3f point) {
        eye.xRot = eye.yRot = 0;
        if (point != null) {
            Vector3f to = new Vector3f(point).sub(lean, -CENTRE, -82);
            eye.yRot = Math.clamp((float) Math.atan2(-to.x, -to.z), -0.5f, 0.5f);
            eye.xRot = Math.clamp((float) Math.asin(to.y / to.length()) - TILT, -0.35f, 0.35f);
        }
    }

    /**
     * Puts a front limb's foot somewhere.
     *
     * @param limb 0 the left one, 1 the right one
     * @param foot the ground it stands on, or would, as a point of the whole model; null for as it was built
     * @param palm the way the sole, or the claw's palm, faces (0, 1, 0 being down): the foot is what is before it
     * @param grip how far the claw is closed, 0 to 1; below 0, spread wide
     * @param laid how far the whole leg lies along the ground, 0 to 1
     */
    public void setFoot(int limb, Vector3f foot, Vector3f palm, float grip, float laid) {
        limbs[limb].foot = foot;
        limbs[limb].palm = palm;
        limbs[limb].grip = grip;
        limbs[limb].laid = laid;
        limbs[limb].unfolded = 0;
    }

    /**
     * Straightens a limb from how {@link #setFoot} has it stand: every bone of it, and the claw, swings outward and up
     * about the joint before it, at 1 pointing straight up over the hip.
     */
    public void setUnfolded(int limb, float unfolded) {
        limbs[limb].unfolded = unfolded;
    }

    /**
     * The spin: how far the wreckage on its limbs has gone from them into a disc round it (0 on them; to
     * ColossusStrike#LOOSE coming loose; 1 in the disc), and how far that disc has turned (radians).
     */
    public void setSpin(float shed, float discTurn, float droop) {
        this.shed = shed;
        this.discTurn = discTurn;
        this.droop = droop;
    }

    /** How far a limb has gone from where its foot would have it into the square round the ball, 0 to 1. */
    public void setSquare(int limb, float square) {
        limbs[limb].square = square;
    }

    /** Leans it back, its back down, by so much (radians). */
    public void setRecline(float recline) {
        this.recline = recline;
        body.xRot = body.getInitialPose().xRot - recline;
    }

    /** None of what it does in a fight: as it stands. */
    public void resetSpin() {
        setSpin(0, 0, 0);
        setRecline(0);
        for (int limb = 0; limb < limbs.length; limb++) {
            setSquare(limb, 0);
        }
    }

    /** All legs as they were built. */
    public void resetFeet() {
        for (int limb = 0; limb < limbs.length; limb++) {
            setFoot(limb, null, DOWN, 0, 0);
        }
        ground = 0;
    }

    /** Where the ground is from where its feet would be as built: below that if the ball has been raised (model pixels, down). */
    public void setGround(float y) {
        ground = y;
    }

    /** Opens the plate over the vent in its back, 0 shut to 1 open: it swings up and out, hinged at its top edge. */
    public void openVent(float open) {
        // Under it, the core is open as well, for the module to come out of.
        hatch.visible = open < 0.05f;
        lid.yRot = -LID_OPEN * open;
    }

    /**
     * Puts the cooling module out of the open vent: from inside the ball, it slides out (once the lid is open, see
     * {@link #openVent}: the first {@link #LID_PART} of the way), then spreads its fins.
     *
     * @param out    how far it is out, 0 in (not drawn) to 1
     * @param turn   how far the light at its end has turned (radians)
     * @param jolt   how hard it shakes, just hit, -1 to 1
     * @param broken whether it is broken: its light out, its fins in
     */
    public void setModule(float out, float turn, float jolt, boolean broken) {
        PartPose in = module.getInitialPose();
        float slide = smoothstep((out - LID_PART) / 0.5f), spread = broken ? 0 : smoothstep((out - LID_PART - 0.5f) / (0.5f - LID_PART));
        module.visible = slide > 0.01f;
        module.x = in.x + 2.5f * jolt;
        module.y = in.y - 1.5f * jolt;
        module.z = in.z + (MODULE_OUT - MODULE_IN) * slide;
        module.xRot = in.xRot + 0.06f * jolt;
        module.yRot = in.yRot;
        module.zRot = in.zRot;
        cap.visible = !broken;
        cap.zRot = turn;
        for (ModelPart fin : fins) {
            fin.y = Mth.lerp(spread, FIN_IN, FIN_OUT);
        }
    }

    /** How much of the way out the module is the lid opening, before it slides out. */
    public static final float LID_PART = 0.3f;

    private static float smoothstep(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** Whether it has lost its right front limb, but for a stump. */
    public void setLost(boolean lost) {
        limbs[1].lost = lost;
    }

    /** Draws only that limb from now on, lying on the ground by itself; or all of it again. */
    void setManipulatorOnly(boolean only) {
        manipulatorOnly = only;
    }

    /** Hides the legs, but a front limb whose foot has been put somewhere. */
    public void hideLegs(boolean hide) {
        legsHidden = hide;
    }

    /** Hides all of it but a front limb whose foot has been put somewhere (and the eye, which is drawn by itself). */
    public void hideBody(boolean hide) {
        bodyHidden = hide;
    }

    /** How light it is where the limbs reach; null for as light as it is at the colossus. */
    public void setLighting(Lighting lighting) {
        this.lighting = lighting;
    }

    /** A limb reaching for where its foot is: as it was built when that is where it was built. */
    private void drawLimb(Limb limb, PoseStack pose, VertexConsumer buffer, int light, int overlay, int colour) {
        Vector3f hip = new Vector3f(limb.hip).add(lean, 0, 0);
        if (limb.lost) {
            // Torn off at the knee.
            Vector3f knee = new Vector3f(limb.side).mul(78).add(hip).add(0, -34, 0);
            telescope(limb.upper, limb.middle, null, hip, knee, limb.side, 1, limb.upperLength, pose, buffer, light, overlay, colour);
            return;
        }
        // The joint of the foot, from here on.
        float[] built = limb.built;
        Vector3f palm = limb.palm, foot = new Vector3f(palm).mul(-FOOT).add(limb.foot);
        Vector3f side = new Vector3f(foot.x - hip.x, 0, foot.z - hip.z);
        float out = Math.max(1, side.length()), raised = -FOOT - foot.y, reach = built[4] - HIP_OUT;
        side.div(out);
        // The further it reaches, the nearer the knee is to the hip, and the shin to the middle.
        float far = Math.clamp((out - reach) / 420, 0, 1);
        far = far * far * (3 - 2 * far);
        float kneeOut = (built[0] - HIP_OUT) / reach, shinOut = (built[2] - HIP_OUT) / reach;
        Vector3f knee = new Vector3f(side).mul(out * Mth.lerp(far, kneeOut, kneeOut * 0.63f))
                .add(hip.x, -Mth.lerp(far, built[1], built[1] + 15) - 0.35f * raised, hip.z);
        Vector3f shin = new Vector3f(side).mul(out * Mth.lerp(far, shinOut, shinOut * 0.87f))
                .add(hip.x, -Mth.lerp(far, built[3], built[3] + 10) - 0.75f * raised, hip.z);
        // Lying on the ground, the knee is on it as well.
        knee.lerp(new Vector3f(side).mul(Math.min(440, out * 0.45f)).add(hip.x, ground - 74, hip.z), limb.laid);
        if (limb.square > 0) {
            // In the square round the ball: the knee on its corner, the shin along its side to the foot.
            int index = java.util.Arrays.asList(limbs).indexOf(limb);
            float a = rad(ColossusStrike.CORNER[index]);
            Vector3f corner = new Vector3f(sin(a), 0, cos(a)).mul((float) ColossusStrike.SQUARE * 16).add(0, ground - 26, 0);
            knee.lerp(corner, limb.square);
            shin.lerp(new Vector3f(corner).lerp(new Vector3f(foot.x, ground - 26, foot.z), 0.5f), limb.square);
        }
        // A palm that faces sideways has the forearm behind it, not above it.
        float level = 1 - Math.clamp(palm.y, 0, 1);
        shin.lerp(new Vector3f(palm).mul(-190).add(foot).add(0, -70 * (1 - limb.laid), 0), level);
        Quaternionf down = turn(new Vector3f(0, 1, 0), side);
        Quaternionf hand = turn(palm, new Vector3f(side).mul(1 - level).add(0, -level, 0));
        // The forearm may go another way than the rest of the limb.
        Vector3f ahead = new Vector3f(foot.x - shin.x, 0, foot.z - shin.z);
        Vector3f lowerSide = ahead.length() > 4 ? ahead.normalize() : side;
        if (limb.unfolded > 0) {
            Vector3f upperBone = unfold(new Vector3f(knee).sub(hip), side, limb.unfolded, limb.upperLength);
            Vector3f middleBone = unfold(new Vector3f(shin).sub(knee), side, limb.unfolded, limb.middleLength);
            Vector3f lowerBone = unfold(new Vector3f(foot).sub(shin), side, limb.unfolded, limb.lowerLength);
            knee = upperBone.add(hip);
            shin = middleBone.add(knee);
            foot = lowerBone.add(shin);
            float a = (float) Math.PI * (1 - limb.unfolded);
            hand = turn(new Vector3f(side).mul(sin(a)).add(0, -Mth.cos(a), 0), new Vector3f(side).mul(-Mth.cos(a)).add(0, -sin(a), 0));
        }

        boolean shedding = shed > 0.001f;
        for (ModelPart armour : limb.armour) {
            armour.visible = !shedding;
        }
        Quaternionf upperTurn = telescope(limb.upper, limb.middle, null, hip, knee, side, 1, limb.upperLength, pose, buffer, light, overlay, colour);
        Quaternionf middleTurn = telescope(limb.middle, limb.hood, limb.lower, knee, shin, side, -1, limb.middleLength, pose, buffer, light, overlay, colour);
        limb.hood.visible = !shedding;  // shown again by the telescope
        draw(limb.hood, knee, down, 0, 1, pose, buffer, light, overlay, colour);
        Quaternionf lowerTurn = telescope(limb.lower, limb.claw, null, shin, foot, lowerSide, -1, limb.lowerLength,
                pose, buffer, light, overlay, colour);
        if (shedding) {
            for (ModelPart armour : limb.armour) {
                armour.visible = true;
            }
            int index = java.util.Arrays.asList(limbs).indexOf(limb);
            Vector3f[] from = {hip, knee, shin, knee};
            Quaternionf[] turns = {upperTurn, middleTurn, lowerTurn, down};
            float[] lengths = {limb.upperLength, limb.middleLength, limb.lowerLength, 0};
            for (int i = 0; i < 4; i++) {
                drawShed(limb.armour[i], index * 4 + i, from[i], turns[i], lengths[i], pose, buffer, light, overlay, colour);
            }
        }
        for (ModelPart finger : limb.fingers) {
            finger.xRot = 0.75f * limb.grip;
        }
        draw(limb.claw, foot, hand, 0, 1, pose, buffer, light, overlay, colour);
        for (ModelPart finger : limb.fingers) {
            finger.xRot = 0;
        }
    }

    /** A bone swung up, in the upright plane it lies in, and drawn in to its own length if it was drawn out: so far, 0 to 1. */
    private static Vector3f unfold(Vector3f bone, Vector3f side, float s, float length) {
        float whole = bone.length(), angle = (float) Math.atan2(bone.dot(side), -bone.y);
        if (angle < -Math.PI / 2) {
            angle += 2 * (float) Math.PI;  // pointing down and a little back: outward and up from there too
        }
        angle *= 1 - s;
        return new Vector3f(side).mul(sin(angle)).add(0, -Mth.cos(angle), 0).mul(Mth.lerp(s, whole, Math.min(whole, length)));
    }

    /**
     * Wreckage from a limb ({@code piece} of the 16 there are), on its way from where it is on it (its part at
     * {@code at}, turned so) into its place in the disc, as far as {@link #shed} has it: loosening first, lifting off a
     * little and shaking, then flown over in an arc, as though pulled by a magnet.
     */
    private void drawShed(ModelPart armour, int piece, Vector3f at, Quaternionf turn, float length, PoseStack pose, VertexConsumer buffer,
                          int light, int overlay, int colour) {
        float loose = (float) ColossusStrike.LOOSE, lift = Math.min(1, shed / loose), fly = smoothstep((shed - loose) / (1 - loose));
        // Its place in the disc: lying flat, along a spoke of it, turning with it.
        float angle = discTurn + piece * (float) Math.PI * 2 / 16 + (piece % 4 == 3 ? 0.2f : 0);
        Vector3f spoke = new Vector3f(sin(angle), 0, cos(angle));
        boolean hood = length <= 0;
        Vector3f there = new Vector3f(spoke).mul(hood ? DISC_OUT - 60 : DISC_IN).add(0, ground - DISC_UP, 0);
        Quaternionf flat = hood ? turn(new Vector3f(0, 1, 0), spoke) : turn(spoke, new Vector3f(0, -1, 0));
        if (droop > 0) {
            // Sagging toward the back (+z), about its middle.
            Quaternionf sag = new Quaternionf().rotateX(-droop);
            Vector3f middle = new Vector3f(0, ground - DISC_UP, 0);
            there.sub(middle).rotate(sag).add(middle);
            flat = sag.mul(flat);
        }
        float stretch = hood ? 1 : Math.min(1.3f, (DISC_OUT - DISC_IN) / Math.max(1, length));
        // Loosening: lifted off and shaking.
        float shake = lift * (1 - fly) * 0.06f * (float) Math.sin((piece * 7.3f + shed * 300));
        Vector3f off = new Vector3f(at).add(0, -14 * lift, 0);
        Vector3f place = off.lerp(there, fly).add(0, -90 * (float) Math.sin(fly * Math.PI), 0);
        Quaternionf now = new Quaternionf(turn).rotateZ(shake).slerp(flat, fly);
        if (lighting != null && light != LightTexture.FULL_BRIGHT && light != GLOW_LIGHT) {
            light = lighting.at(place);
        }
        pose.pushPose();
        pose.translate(place.x / 16, place.y / 16, place.z / 16);
        pose.mulPose(now);
        pose.scale(1, Mth.lerp(fly, 1, stretch), 1);
        PartPose built = armour.storePose();
        armour.loadPose(PartPose.ZERO);
        armour.render(pose, buffer, light, overlay, colour);
        armour.loadPose(built);
        pose.popPose();
    }

    /**
     * A bone between two points: as many of it as it takes, one sliding out of the other; the turn it is drawn with.
     *
     * @param face which side of it is its front: 1 the lower, -1 the upper
     */
    private Quaternionf telescope(ModelPart bone, ModelPart child, ModelPart otherChild, Vector3f from, Vector3f to, Vector3f side, int face, float length,
                           PoseStack pose, VertexConsumer buffer, int light, int overlay, int colour) {
        Vector3f along = new Vector3f(to).sub(from);
        float whole = along.length(), over = along.dot(side) / whole, up = -along.y / whole;
        Quaternionf turn = turn(along, new Vector3f(side).mul(up * face).add(0, over * face, 0));
        int count = Math.max(1, (int) Math.ceil(whole / length - 0.02f));
        child.visible = false;
        if (otherChild != null) {
            otherChild.visible = false;
        }
        for (int i = 0; i < count; i++) {
            draw(bone, from, turn, count == 1 ? 0 : (whole - length) * i / (count - 1), Math.min(1, whole / length),
                    pose, buffer, light, overlay, colour);
        }
        child.visible = true;
        if (otherChild != null) {
            otherChild.visible = true;
        }
        return turn;
    }

    /** A bone at a point of the whole model, turned so, moved {@code on} along itself. */
    private void draw(ModelPart bone, Vector3f at, Quaternionf turn, float on, float stretch, PoseStack pose, VertexConsumer buffer,
                      int light, int overlay, int colour) {
        Vector3f place = turn.transform(new Vector3f(0, on, 0)).add(at);
        if (lighting != null && light != LightTexture.FULL_BRIGHT && light != GLOW_LIGHT) {
            light = lighting.at(place);
        }
        pose.pushPose();
        pose.translate(place.x / 16, place.y / 16, place.z / 16);
        pose.mulPose(turn);
        pose.scale(1, stretch, 1);
        PartPose built = bone.storePose();
        bone.loadPose(PartPose.ZERO);
        bone.render(pose, buffer, light, overlay, colour);
        bone.loadPose(built);
        pose.popPose();
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        // Always the same wreck.
        new Builder(new Random(7301)).build(mesh.getRoot());
        return LayerDefinition.create(mesh, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    /** A part with where it is and how it is turned in the whole model, so its children can be placed by that. */
    private record Bone(PartDefinition part, Vector3f at, Quaternionf turn) {
        /** A child standing at a point of the whole model (y down, 0 the ground), turned that way in it. */
        Bone child(String name, Vector3f childAt, Quaternionf childTurn) {
            Quaternionf back = new Quaternionf(turn).conjugate();
            Vector3f offset = back.transform(new Vector3f(childAt).sub(at));
            return new Bone(part.addOrReplaceChild(name, CubeListBuilder.create(), pose(offset, back.mul(childTurn))),
                    childAt, childTurn);
        }
    }

    private static PartPose pose(Vector3f at, Quaternionf turn) {
        // The angles in the order a ModelPart turns in (z, y, x). Not Quaternionf#getEulerAnglesZYX: in the
        // version the game ships it is wrong for turns past a quarter.
        Matrix3f m = turn.get(new Matrix3f());
        return PartPose.offsetAndRotation(at.x, at.y, at.z, (float) Math.atan2(m.m12(), m.m22()),
                (float) Math.asin(Math.clamp(-m.m02(), -1f, 1f)), (float) Math.atan2(m.m01(), m.m00()));
    }

    /** The turn that points +y along {@code along} and the front (-z) as near to {@code front} as it can. */
    private static Quaternionf turn(Vector3f along, Vector3f front) {
        Vector3f y = new Vector3f(along).normalize();
        Vector3f z = new Vector3f(front).negate();
        z.sub(new Vector3f(y).mul(z.dot(y))).normalize();
        Vector3f x = new Vector3f(y).cross(z);
        return new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
    }

    /** The direction {@code theta} away from the front and {@code phi} around it (0 left, -90 up), in radians. */
    private static Vector3f out(float theta, float phi) {
        return new Vector3f(sin(theta) * cos(phi), sin(theta) * sin(phi), -cos(theta));
    }

    /** The turn of something lying on a ball there: its front faces out, its +y runs away from the eye. */
    private static Quaternionf lying(float theta, float phi) {
        return turn(new Vector3f(cos(theta) * cos(phi), cos(theta) * sin(phi), sin(theta)), out(theta, phi));
    }

    private static float sin(float a) {
        return (float) Math.sin(a);
    }

    private static float cos(float a) {
        return (float) Math.cos(a);
    }

    private static float rad(float degrees) {
        return (float) Math.toRadians(degrees);
    }

    private static final class Builder {
        private final Random random;
        private int parts;

        Builder(Random random) {
            this.random = random;
        }

        /** Between -{@code most} and {@code most}. */
        private float stray(float most) {
            return (random.nextFloat() * 2 - 1) * most;
        }

        private Quaternionf strayTurn(float most) {
            return new Quaternionf().rotateXYZ(stray(most), stray(most), stray(most));
        }

        private PartDefinition add(PartDefinition parent, CubeListBuilder boxes, Vector3f at, Quaternionf turn) {
            return parent.addOrReplaceChild("p" + parts++, boxes, pose(at, turn));
        }

        private static CubeListBuilder box(CubeListBuilder boxes, Piece piece, float x, float y, float z) {
            return boxes.texOffs(piece.u, piece.v).addBox(x, y, z, piece.w, piece.h, piece.d);
        }

        /** The piece around the middle of its part. */
        private static CubeListBuilder centred(Piece piece) {
            return box(CubeListBuilder.create(), piece, -piece.w / 2f, -piece.h / 2f, -piece.d / 2f);
        }

        /** The piece standing out to the front from its part. */
        private static CubeListBuilder plate(Piece piece) {
            return box(CubeListBuilder.create(), piece, -piece.w / 2f, -piece.h / 2f, -piece.d);
        }

        void build(PartDefinition top) {
            // An entity's model has its feet at y = 24.
            Bone root = new Bone(top.addOrReplaceChild("colossus", CubeListBuilder.create(), PartPose.offset(0, 24, 0)),
                    new Vector3f(), new Quaternionf());
            Bone body = root.child("body", new Vector3f(0, -CENTRE, 0), new Quaternionf().rotateX(TILT));
            shell(body.part);
            eye(body.part);
            wreckage(body.part);
            rod(top);
            husk(top);

            leg(body, LIMBS[0], ColossusStrike.LEG_YAW[2], false);
            leg(body, LIMBS[1], ColossusStrike.LEG_YAW[3], false);
            leg(body, LIMBS[2], ColossusStrike.LEG_YAW[0], true);
            leg(body, LIMBS[3], ColossusStrike.LEG_YAW[1], true);
        }

        // ---- The ball ----

        private void shell(PartDefinition body) {
            for (int ring = 0; ring < RINGS.length; ring++) {
                float theta = rad(RINGS[ring][0]);
                int count = RINGS[ring][1];
                for (int i = 0; i < count; i++) {
                    float phi = (i + (ring % 2) * 0.5f) / count * 2 * (float) Math.PI;
                    add(body, plate(Piece.CORE), out(theta, phi).mul(CORE), lying(theta, phi));
                    // A few plates are gone, and the core shows.
                    if (ring > 0 && random.nextFloat() < 0.07f) {
                        continue;
                    }
                    add(body, plate(shellPiece(ring)), out(theta, phi).mul(SHELL + random.nextFloat() * 3.5f),
                            lying(theta, phi).mul(strayTurn(0.025f)));
                }
            }
            float back = (float) Math.PI;
            // The core under the vent opens with it (see #openVent), for the cooling module (#setModule).
            body.addOrReplaceChild("hatch", plate(Piece.CORE), pose(new Vector3f(0, 0, CORE), lying(back, 0)));
            // The lid over it, hinged at its top edge (its part's +x is up the ball's back: see #openVent).
            PartDefinition vent = body.addOrReplaceChild("vent", CubeListBuilder.create(), pose(new Vector3f(0, -Piece.PLATE_VENT.w / 2f, SHELL + 2), lying(back, 0)));
            vent.addOrReplaceChild("lid", box(CubeListBuilder.create(), Piece.PLATE_VENT, -Piece.PLATE_VENT.w, -Piece.PLATE_VENT.h / 2f,
                    -Piece.PLATE_VENT.d), PartPose.ZERO);
            module(body, back);
            // Bronze girdles between rings of plates; one is broken in places.
            girdle(body, 92, 17, 0);
            girdle(body, 132, 15, 0.25f);
        }

        /**
         * A magnetic manipulator by itself, lying on the ground (along x): a shaft with a pommel, a heavy head, and two
         * prongs out of it. Drawn smaller than built (see #ROD_SCALE), and only on its own.
         */
        private void rod(PartDefinition top) {
            CubeListBuilder rod = box(CubeListBuilder.create(), Piece.PIPE, -4, -20, -4);
            box(rod, Piece.GEAR_HUB, -10, -28, -4);
            box(rod, Piece.KNUCKLE, -9, 20, -9);
            box(rod, Piece.HILT_GRIP, -8, 38, -2.5f);
            box(rod, Piece.HILT_GRIP, 3, 38, -2.5f);
            // On its side on the ground (an entity's model has its feet at y = 24).
            top.addOrReplaceChild("rod", rod, PartPose.offsetAndRotation(0, 24 - 9 * ROD_SCALE, 0, 0, 0, (float) Math.PI / 2));
        }

        /**
         * What is left in the storm (measured as StormShape has it): its ball, opened along the middle into two halves,
         * each clean and whole, with a rim of ribs where they part, the lower with a deck in it; and the rams that hold
         * the one off the other. Each is a part of its own round the ball's middle, as the two move ({@link Husk}).
         */
        private void husk(PartDefinition top) {
            float radius = (float) com.example.shatteredislands.world.depths.StormShape.SHELL * 16;
            float deck = (float) (com.example.shatteredislands.world.depths.StormShape.CORE_Y - com.example.shatteredislands.world.depths.StormShape.DECK) * 16;
            Vector3f down = new Vector3f(0, 1, 0);
            PartDefinition[] halves = new PartDefinition[2];
            for (int half = 0; half < 2; half++) {
                PartDefinition part = halves[half] = top.addOrReplaceChild(half == 0 ? "husk_lower" : "husk_upper", CubeListBuilder.create(), PartPose.offset(0, 24, 0));
                float way = half == 0 ? 1 : -1;
                for (int ring = 0; ring < 7; ring++) {
                    float a = rad(ring * 11.8f);
                    int count = ring == 0 ? 1 : (int) Math.ceil(2 * Math.PI * radius * sin(a) / 40.5f);
                    for (int i = 0; i < count; i++) {
                        float around = (i + (ring % 2) * 0.5f) / count * 2 * (float) Math.PI;
                        Vector3f out = new Vector3f(sin(a) * sin(around), way * cos(a), sin(a) * cos(around));
                        Vector3f along = ring == 0 ? new Vector3f(1, 0, 0) : new Vector3f(out).mul(out.dot(down)).sub(down);
                        Piece piece = ring == 6 ? i % 4 == 0 ? Piece.PLATE_GLYPH : Piece.PLATE_BRONZE : ring == 3 ? i % 2 == 0 ? Piece.PLATE_RUNE : Piece.PLATE_ALLOY
                                : i % 4 == 1 ? Piece.PLATE_CIRCUIT : ring % 2 == 0 ? Piece.PLATE_ALLOY : Piece.PLATE_STONE;
                        add(part, plate(piece), new Vector3f(out).mul(radius + (i % 2) * 0.6f), turn(along, out));
                    }
                }
                // Where they part: a ring of ribs outside, one inside, and between them the edge, flat.
                float edge = 46 * way;
                for (int side = 0; side < 3; side++) {
                    float r = side == 0 ? radius - 3 : side == 1 ? radius - 20 : radius - 8;
                    int count = (int) Math.ceil(2 * Math.PI * r / 46);
                    for (int i = 0; i < count; i++) {
                        float around = (i + side * 0.5f) / count * 2 * (float) Math.PI;
                        Vector3f out = new Vector3f(sin(around), 0, cos(around)), front = side == 0 ? out : side == 1 ? new Vector3f(out).negate() : new Vector3f(0, -way, 0);
                        Vector3f at = new Vector3f(out).mul(r).add(0, edge + (side == 2 ? 4 * way : 0), 0);
                        // A rib is wide along its x: along the ring.
                        add(part, plate(Piece.RIB), at, turn(side == 2 ? out : new Vector3f(0, 1, 0), front));
                    }
                }
                for (int rib = 0; rib < 8; rib++) {
                    // Inside, ribs from the edge up to the pole.
                    float around = (rib + 0.5f) / 8 * 2 * (float) Math.PI;
                    for (int i = 0; i < 4; i++) {
                        float a = rad(64 - i * 15.5f);
                        Vector3f out = new Vector3f(sin(a) * sin(around), way * cos(a), sin(a) * cos(around));
                        add(part, centred(Piece.GIRDER), new Vector3f(out).mul(radius - 9), turn(new Vector3f(out).mul(out.dot(down)).sub(down), out));
                    }
                }
            }
            // The deck: plates laid flat, their fronts up.
            for (int ring = 0; ring < 5; ring++) {
                float r = ring * 36.5f;
                int count = ring == 0 ? 1 : (int) Math.ceil(2 * Math.PI * r / 38);
                for (int i = 0; i < count; i++) {
                    float around = (float) i / count * 2 * (float) Math.PI + ring;
                    Vector3f side = new Vector3f(sin(around), 0, cos(around));
                    Piece piece = i % 7 == 3 ? Piece.PLATE_CIRCUIT : i % 5 == 2 ? Piece.PLATE_VENT : (i + ring) % 3 == 0 ? Piece.PLATE_STONE : Piece.PLATE_ALLOY;
                    add(halves[0], plate(piece), new Vector3f(side).mul(r).add(0, deck + 5 - ring * 0.25f - (i % 3) * 0.08f, 0), turn(side, new Vector3f(0, -1, 0)));
                }
            }
            // What held the core from above: a column down from the pole, and three talons spread from its end.
            for (int i = 0; i < 2; i++) {
                add(halves[1], centred(Piece.COLUMN), new Vector3f(0, -radius + 30 + i * 46, 0), new Quaternionf());
            }
            add(halves[1], centred(Piece.COLLAR), new Vector3f(0, -radius + 54, 0), new Quaternionf());
            add(halves[1], centred(Piece.JOINT), new Vector3f(0, -radius + 108, 0), new Quaternionf());
            for (int i = 0; i < 3; i++) {
                float around = i / 3f * 2 * (float) Math.PI;
                Vector3f side = new Vector3f(sin(around), 0, cos(around));
                add(halves[1], centred(Piece.TALON), new Vector3f(side).mul(24).add(0, -radius + 138, 0), turn(new Vector3f(side).mul(0.35f).add(0, 1, 0), side));
            }
            // The rams, from the lower edge up (stretched as far as they are out: see #setHusk).
            PartDefinition rams = top.addOrReplaceChild("husk_rams", CubeListBuilder.create(), PartPose.offset(0, 24 + 52, 0));
            for (int i = 0; i < 4; i++) {
                float around = rad(45 + i * 90);
                Vector3f side = new Vector3f(sin(around), 0, cos(around));
                add(rams, centred(Piece.PISTON), new Vector3f(side).mul(radius - 12).add(0, -32, 0), new Quaternionf());
                add(halves[0], centred(Piece.GIRDER), new Vector3f(side).mul(radius - 12).add(0, 44, 0), new Quaternionf());
                add(halves[1], centred(Piece.GIRDER), new Vector3f(side).mul(radius - 12).add(0, -44, 0), new Quaternionf());
            }
        }

        /**
         * The cooling module, inside the ball under the vent: a case with coils round it and pipes back into the ball, a
         * light at its far end that turns, and four fins inside the case that slide out. Its part's front (-z) faces out
         * of the back, the way it comes out.
         */
        private void module(PartDefinition body, float back) {
            PartDefinition module = body.addOrReplaceChild("module", CubeListBuilder.create(), pose(new Vector3f(0, 0, MODULE_IN), lying(back, 0)));
            CubeListBuilder shell = box(CubeListBuilder.create(), Piece.MODULE_CASE, -14, -14, -24);
            box(shell, Piece.MODULE_COIL, -16, -16, -8);
            box(shell, Piece.MODULE_COIL, -16, -16, -19);
            module.addOrReplaceChild("case", shell, PartPose.ZERO);
            // The pipes run back from it, into the ball (their length along z).
            CubeListBuilder pipes = box(CubeListBuilder.create(), Piece.PIPE, 5, 0, -4);
            box(pipes, Piece.PIPE, -13, 0, -4);
            module.addOrReplaceChild("pipes", pipes, PartPose.rotation((float) Math.PI / 2, 0, 0));
            module.addOrReplaceChild("cap", box(CubeListBuilder.create(), Piece.MODULE_CAP, -8, -8, -8), PartPose.offset(0, 0, -24));
            for (int i = 0; i < 4; i++) {
                // Out through the case's corners, where it is deepest.
                PartDefinition holder = module.addOrReplaceChild("fin" + i, CubeListBuilder.create(),
                        PartPose.rotation(0, 0, (float) Math.PI / 4 + i * (float) Math.PI / 2));
                holder.addOrReplaceChild("blade", box(CubeListBuilder.create(), Piece.MODULE_FIN, -1.5f, 0, -22), PartPose.offset(0, FIN_IN, 0));
            }
        }

        private Piece shellPiece(int ring) {
            // Smooth metal near the eye, more and more stone toward the back.
            Piece[] metal = {Piece.PLATE_ALLOY, Piece.PLATE_ALLOY, Piece.PLATE_CIRCUIT, Piece.PLATE_VENT, Piece.PLATE_RUNE};
            Piece[] stone = {Piece.PLATE_STONE, Piece.PLATE_STONE, Piece.PLATE_GLYPH, Piece.PLATE_CRACKED, Piece.PLATE_BRONZE};
            Piece[] from = random.nextFloat() < 0.2f + ring * 0.09f ? stone : metal;
            return from[random.nextInt(from.length)];
        }

        private void girdle(PartDefinition body, float degrees, int count, float broken) {
            float theta = rad(degrees);
            for (int i = 0; i < count; i++) {
                if (random.nextFloat() >= broken) {
                    float phi = (i + 0.25f) / count * 2 * (float) Math.PI;
                    add(body, plate(Piece.RIB), out(theta, phi).mul(SHELL + 2), lying(theta, phi));
                }
            }
        }

        private void eye(PartDefinition body) {
            // The socket: a ring of blocks, stone and metal by turns, and a bronze rim inside it.
            int blocks = 14;
            for (int i = 0; i < blocks; i++) {
                float phi = (i + 0.5f) / blocks * 2 * (float) Math.PI;
                ringBox(body, i % 2 == 0 ? Piece.SOCKET_STONE : Piece.SOCKET_METAL, phi, 52, -122 - (i % 2) * 3);
                ringBox(body, Piece.RIM, phi, 45.5f, -119);
            }
            // Behind it, the hole it sits in: a dark well as wide as the rim, closed at the back, so that one
            // does not see past the eye into the hollow ball, even when the eye is turned to the side.
            int sides = 9;
            for (int i = 0; i < sides; i++) {
                float phi = (i + 0.25f) / sides * 2 * (float) Math.PI;
                Vector3f outward = new Vector3f(cos(phi), sin(phi), 0);
                // Each lies along the well, its front to the middle.
                add(body, box(CubeListBuilder.create(), Piece.CORE, -Piece.CORE.w / 2f, -Piece.CORE.h / 2f, 0),
                        new Vector3f(outward).mul(48).add(0, 0, -86),
                        turn(new Vector3f(outward).cross(0, 0, 1), new Vector3f(outward).negate()));
            }
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    add(body, plate(Piece.CORE), new Vector3f(x * Piece.CORE.w, y * Piece.CORE.h, -63), new Quaternionf());
                }
            }
            // The eye itself, a ball of plates in it that can turn.
            PartDefinition eye = body.addOrReplaceChild("eye", CubeListBuilder.create(), PartPose.offset(0, 0, -82));
            float radius = 40;
            add(eye, plate(Piece.PUPIL), new Vector3f(0, 0, -radius), new Quaternionf());
            Piece[] rings = {Piece.IRIS_INNER, Piece.IRIS_OUTER, Piece.LENS_EDGE};
            int[] counts = {8, 12, 14};
            for (int ring = 0; ring < rings.length; ring++) {
                float theta = rad(22 * (ring + 1));
                for (int i = 0; i < counts[ring]; i++) {
                    float phi = (float) i / counts[ring] * 2 * (float) Math.PI;
                    add(eye, plate(rings[ring]), out(theta, phi).mul(radius), lying(theta, phi));
                }
            }
        }

        /** A box of a ring facing forward: its lower side {@code inner} from the ring's middle, its front at {@code front}. */
        private void ringBox(PartDefinition body, Piece piece, float phi, float inner, float front) {
            add(body, box(CubeListBuilder.create(), piece, -piece.w / 2f, inner, 0), new Vector3f(0, 0, front),
                    new Quaternionf().rotateZ(phi - (float) Math.PI / 2));
        }

        // ---- Wreckage on the ball ----

        private void wreckage(PartDefinition body) {
            // A heavy brow over the eye, lower in the middle: it glowers.
            Quaternionf brow = new Quaternionf().rotateX(-0.12f);
            add(body, centred(Piece.SLAB_STONE), new Vector3f(27, -66, -128), new Quaternionf(brow).rotateZ(1.27f));
            add(body, centred(Piece.SLAB_METAL), new Vector3f(-28, -67, -127), new Quaternionf(brow).rotateZ(-1.25f));
            add(body, centred(Piece.CHISELED), new Vector3f(0, -62, -122), new Quaternionf(brow).rotateZ(0.78f));
            add(body, centred(Piece.SLAB_METAL), new Vector3f(60, -80, -101), new Quaternionf().rotateYXZ(-0.5f, -0.3f, 1.0f));
            add(body, centred(Piece.SLAB_STONE), new Vector3f(-62, -80, -100), new Quaternionf().rotateYXZ(0.5f, -0.3f, -1.0f));
            // The mouth: a grim gash of molten light under the eye, its corners turned down.
            for (int i = -3; i <= 3; i++) {
                float x = i * 20.5f, y = 83 + Math.abs(i) * 2.2f;
                Vector3f out = new Vector3f(x, y, -(float) Math.sqrt(SHELL * SHELL - x * x - y * y)).normalize();
                Vector3f down = new Vector3f(-0.1f * i * 0.5f, 1, 0);
                down.sub(new Vector3f(out).mul(down.dot(out)));
                add(body, plate(Piece.MAW), new Vector3f(out).mul(SHELL + 7), turn(down, out));
            }
            // A jaw of slabs under that.
            relic(body, Relic.SLAB_METAL, 71, 90, 1, 1.6f);
            relic(body, Relic.SLAB_STONE, 70, 64, 2, 1.1f);
            relic(body, Relic.SLAB_STONE, 70, 117, 2, -1.2f);

            // Heaps.
            heap(body, 88, -90, 34, 13);    // the crown
            heap(body, 78, -142, 24, 8);    // over the right front limb
            heap(body, 108, -38, 26, 8);    // behind the left front limb
            heap(body, 140, -70, 22, 7);    // the back
            heap(body, 120, 100, 26, 7);    // below

            // Run through with swords, and columns standing on the top.
            stuck(body, Relic.SWORD, 112, -112, -2, 0.25f);
            stuck(body, Relic.SWORD, 128, -40, 24, -0.3f);
            stuck(body, Relic.GIRDER, 66, -60, 12, 0.35f);
            stuck(body, Relic.COLUMN, 100, -78, 8, 0.2f);
            stuck(body, Relic.COLUMN, 104, -104, 2, -0.25f);
            add(body, centred(Piece.SPIRE), new Vector3f(-4, -121, 16), new Quaternionf().rotateX(-TILT));
        }

        private void heap(PartDefinition body, float theta, float phi, float spread, int count) {
            Relic[] all = Relic.values();
            for (int i = 0; i < count; i++) {
                // Nothing over the eye.
                float at = Math.max(58, theta + stray(spread));
                relic(body, all[(i * 5 + random.nextInt(3)) % all.length], at,
                        phi + stray(spread) / Math.max(0.4f, sin(rad(at))), random.nextFloat() * 6, stray(3.1f));
            }
        }

        /** A relic lying on the shell, at angles in degrees, {@code lift} above it and turned by {@code roll}. */
        private void relic(PartDefinition body, Relic relic, float theta, float phi, float lift, float roll) {
            float t = rad(theta), p = rad(phi);
            place(body, relic, out(t, p).mul(SHELL + 5 + lift), lying(t, p).rotateZ(roll).mul(strayTurn(0.16f)));
        }

        /** A long relic stuck into the shell, its middle {@code lift} above it. */
        private void stuck(PartDefinition body, Relic relic, float theta, float phi, float lift, float lean) {
            Vector3f out = out(rad(theta), rad(phi));
            place(body, relic, new Vector3f(out).mul(SHELL + lift),
                    turn(new Vector3f(out).negate(), new Vector3f(0.4f, 0, -1)).rotateZ(lean));
        }

        /** One of the relics, its middle (or its back, if flat) at the given place. */
        private void place(PartDefinition parent, Relic relic, Vector3f at, Quaternionf turn) {
            switch (relic) {
                case BRICKS -> add(parent, centred(Piece.BRICKS), at, turn);
                case CHISELED -> add(parent, centred(Piece.CHISELED), at, turn);
                case METAL_BLOCK -> add(parent, centred(Piece.METAL_BLOCK), at, turn);
                case SLAB_STONE -> add(parent, plate(Piece.SLAB_STONE), at, turn);
                case SLAB_METAL -> add(parent, plate(Piece.SLAB_METAL), at, turn);
                case COLUMN -> add(parent, centred(Piece.COLUMN), at, turn);
                case GIRDER -> add(parent, centred(Piece.GIRDER), at, turn);
                case PIPE -> add(parent, centred(Piece.PIPE), at, turn);
                case SHIELD -> add(parent, plate(Piece.SHIELD), at, turn);
                case GEAR -> {
                    PartDefinition gear = add(parent, plate(Piece.GEAR_HUB), at, turn);
                    for (int i = 0; i < 4; i++) {
                        // Each a little further in, so that where they cross they do not flicker.
                        add(gear, plate(Piece.GEAR_BAR), new Vector3f(0, 0, -0.9f + i * 0.2f),
                                new Quaternionf().rotateZ(i * (float) Math.PI / 4));
                    }
                }
                case ANVIL -> {
                    CubeListBuilder boxes = CubeListBuilder.create();
                    box(boxes, Piece.ANVIL_TOP, -16, -15, -14);
                    box(boxes, Piece.ANVIL_WAIST, -8, -3, -10);
                    box(boxes, Piece.ANVIL_BASE, -13, 7, -14);
                    add(parent, boxes, at, turn);
                }
                case SWORD -> {
                    // Point along +y.
                    CubeListBuilder boxes = CubeListBuilder.create();
                    box(boxes, Piece.BLADE, -6, -28, -1.5f);
                    box(boxes, Piece.HILT_GUARD, -15, -33, -3);
                    box(boxes, Piece.HILT_GRIP, -2.5f, -53, -2.5f);
                    add(parent, boxes, at, turn);
                }
            }
        }

        // ---- Limbs ----

        /**
         * A limb going out at {@code yaw} degrees (0 to the back, 90 to the left): up to a knee high over the
         * ball under a hood of armour, over, and down to a splayed foot. The front ones are the greater.
         */
        private void leg(Bone body, String name, float yaw, boolean great) {
            Vector3f side = new Vector3f(sin(rad(yaw)), 0, cos(rad(yaw)));
            float[] built = great ? GREAT : SMALL;
            Vector3f hip = at(side, HIP_OUT, HIP_HEIGHT), knee = at(side, built[0], built[1]), shin = at(side, built[2], built[3]),
                    foot = at(side, built[4], FOOT);
            Vector3f up = new Vector3f(side).add(0, -1, 0);
            Bone upper = segment(body, name + "_upper", hip, knee, up, great ? 5 : 3);
            Bone middle = segment(upper, name + "_middle", knee, shin, up, great ? 5 : 3);
            hood(middle.child(name + "_hood", knee, turn(new Vector3f(0, 1, 0), side)).part, great);
            Bone lower = segment(middle, name + "_lower", shin, foot, side, great ? 5 : 3);
            // The foot: broad claws splayed flat around a joint, with a spur behind.
            Bone claw = lower.child(name + "_claw", foot, turn(new Vector3f(0, 1, 0), side));
            joint(claw.part, 0.2f);
            for (int i = 0; i < FINGERS.length; i++) {
                finger(claw.part, "finger_" + i, rad(FINGERS[i]), 14, 1.2f, 0.62f);
            }
        }

        /** The hood over a knee: two tiers of plates flaring down around it, one on top, and fins standing out of it. */
        private void hood(PartDefinition knee, boolean great) {
            Piece piece = great ? Piece.CARAPACE : Piece.SLAB_METAL;
            float size = great ? 1 : 0.8f;
            for (int i = 0; i < 6; i++) {
                float around = rad(i * 60 + 30);
                petal(knee, i % 3 == 1 ? Piece.SLAB_STONE : piece, around, 44 * size, 6 * size, 0.42f);
                if (i < 5) {
                    petal(knee, piece, rad(i * 72), 27 * size, -25 * size, 1.25f);
                }
            }
            add(knee, plate(piece), new Vector3f(0, -35 * size, 0),
                    turn(new Vector3f(0.1f, 0.12f, -1), new Vector3f(0, -1, 0)));
            // Fins, swept up and back over the top.
            for (int i = -1; i <= 1; i++) {
                petal(knee, i == 0 ? piece : Piece.SLAB_METAL, rad(180 + i * 62), 34 * size, (i == 0 ? -48 : -38) * size, -0.5f);
            }
        }

        /** A plate around a knee, leaning: its foot {@code flare} further out than its top, for each unit down. */
        private void petal(PartDefinition knee, Piece piece, float around, float out, float y, float flare) {
            Vector3f outward = new Vector3f(sin(around), 0, -cos(around));
            add(knee, plate(piece), new Vector3f(outward).mul(out).add(0, y, 0),
                    turn(new Vector3f(outward).mul(flare).add(0, 1, 0), outward).mul(strayTurn(0.06f)));
        }

        private static Vector3f at(Vector3f side, float out, float height) {
            return new Vector3f(side).mul(out).add(0, -height, 0);
        }

        /**
         * A finger of a claw around the claw's +y, at {@code around} and {@code out} from its middle:
         * its first bone leaning {@code lean} outward, the talon on it {@code tip}.
         */
        private void finger(PartDefinition claw, String name, float around, float out, float lean, float tip) {
            PartDefinition base = claw.addOrReplaceChild(name, CubeListBuilder.create(),
                    PartPose.offsetAndRotation(0, 0, 0, 0, around, 0));
            PartDefinition bone = add(base, box(CubeListBuilder.create(), Piece.CLAW, -Piece.CLAW.w / 2f, 0, -Piece.CLAW.d / 2f),
                    new Vector3f(0, 4, -out), new Quaternionf().rotateX(-lean));
            PartDefinition knuckle = add(bone, centred(Piece.KNUCKLE), new Vector3f(0, Piece.CLAW.h, 0),
                    new Quaternionf().rotateX(0.78f));
            add(knuckle, box(CubeListBuilder.create(), Piece.TALON, -Piece.TALON.w / 2f, 2, -Piece.TALON.d / 2f), new Vector3f(),
                    new Quaternionf().rotateX(lean - tip - 0.78f));
        }

        /** A round joint: three cubes, each turned an eighth about an axis of its own. */
        private void joint(PartDefinition part, float turned) {
            float eighth = (float) Math.PI / 4;
            add(part, centred(Piece.JOINT), new Vector3f(), new Quaternionf().rotateY(turned).rotateX(eighth));
            add(part, centred(Piece.JOINT), new Vector3f(), new Quaternionf().rotateY(turned + eighth));
            add(part, centred(Piece.JOINT), new Vector3f(), new Quaternionf().rotateY(turned).rotateZ(eighth));
        }

        /** A limb's bone between two points of the whole model: a joint, the machinery, and the wreckage on it. */
        private Bone segment(Bone parent, String name, Vector3f from, Vector3f to, Vector3f front, int around) {
            Vector3f along = new Vector3f(to).sub(from);
            float length = along.length();
            Bone bone = parent.child(name, from, turn(along, front));
            PartDefinition part = bone.part;
            joint(part, 0);

            int beams = (int) Math.ceil(length / Piece.BEAM.h);
            for (int i = 0; i < beams; i++) {
                // Overlapping ones are turned a little apart, so that their sides do not flicker.
                float y = Piece.BEAM.h / 2f + (length - Piece.BEAM.h) * (beams == 1 ? 0 : (float) i / (beams - 1));
                Quaternionf turn = new Quaternionf().rotateY(i * 0.12f);
                add(part, centred(Piece.BEAM), new Vector3f(0, y, 0), turn);
                for (int side = -1; side <= 1; side += 2) {
                    add(part, centred(Piece.PISTON), new Vector3f(side * 17, y, 6), new Quaternionf().rotateZ(side * 0.03f));
                }
            }
            add(part, centred(Piece.COLLAR), new Vector3f(0, 24, 0), new Quaternionf());
            add(part, centred(Piece.COLLAR), new Vector3f(0, length - 24, 0), new Quaternionf().rotateY(0.4f));

            // Wreckage crushed around it, row by row, like scales: armour and limb in one.
            Relic[] flat = {Relic.SLAB_STONE, Relic.SLAB_METAL, Relic.SHIELD, Relic.SLAB_METAL, Relic.SLAB_STONE, Relic.GEAR};
            Relic[] bulky = {Relic.BRICKS, Relic.COLUMN, Relic.ANVIL, Relic.METAL_BLOCK, Relic.GIRDER, Relic.CHISELED,
                    Relic.PIPE, Relic.SWORD};
            int rows = Math.max(2, Math.round((length - 40) / 40));
            // On a part of its own, that it can shed (see #setSpin).
            part = part.addOrReplaceChild("armour", CubeListBuilder.create(), PartPose.ZERO);
            for (int row = 0; row < rows; row++) {
                float y = 34 + (length - 68) * row / (rows - 1);
                float start = stray(0.6f);
                for (int i = 0; i < around; i++) {
                    float angle = start + i * 2 * (float) Math.PI / around + stray(0.3f);
                    Relic relic = (row + i) % 2 == 0 ? flat[random.nextInt(flat.length)] : bulky[random.nextInt(bulky.length)];
                    Vector3f outward = new Vector3f(sin(angle), 0, -cos(angle));
                    place(part, relic, new Vector3f(outward).mul((around > 3 ? 20 : 15) + random.nextFloat() * 4).add(0, y + stray(6), 0),
                            turn(new Vector3f(0, 1, 0), outward).rotateZ(stray(0.3f)).rotateX(0.1f + stray(0.14f)));
                }
            }
            return bone;
        }
    }
}
