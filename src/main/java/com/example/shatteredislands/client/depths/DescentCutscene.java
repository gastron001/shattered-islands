package com.example.shatteredislands.client.depths;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.world.depths.DepthsShape;
import com.example.shatteredislands.world.depths.Descent;
import com.example.shatteredislands.world.depths.DescentPayloads;
import com.example.shatteredislands.world.depths.DescentPayloads.Tell;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The cutscene of a descent (see world/depths/Descent), played on the player's own client:
 * <ol>
 *   <li>{@link Part#JUMP}: the camera flies out of the player, back past a third person view, the player
 *       steps to the bridge's end and jumps, and the camera dives after them into the dark.</li>
 *   <li>{@link Part#WAIT}: black, until the server has moved the player over their arena and it is drawn.</li>
 *   <li>{@link Part#LAND}: the player lands facing the cave, before a camera that looks the other way, at
 *       them and the city behind them; they look around, and flinch; the camera turns round to the cave,
 *       where after a moment an eye opens; then it goes back into the player.</li>
 * </ol>
 * Where the player and the camera are is worked out from the time alone ({@link #player}, {@link #camera}).
 * The player cannot do anything meanwhile. CameraMixin puts the camera in place.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class DescentCutscene {
    public static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "descent");

    private enum Part { NONE, JUMP, WAIT, LAND }

    /** Where the camera is and looks, and whether the player is in the picture. */
    public record View(Vec3 at, float yaw, float pitch, boolean showPlayer) {}

    // The jump, in ticks: the camera is out, and the player leaps.
    private static final int OUT = 48, LEAP = 58;
    /** The fall stops here, in the dark under the fog, and waits (y). */
    private static final double DARK_Y = -24;
    /** The screen goes black as the player falls from the first to the second of these (y). */
    private static final float BLACK_FROM = 26, BLACK_TO = -14;
    // The landing: touching down, up again, looking left and right, the flinch, the camera on the cave,
    // the eye, the camera going back, the end.
    private static final int DOWN = 28, UP = 50, LEFT = 62, RIGHT = 92, AHEAD = 122, FLINCH = 140, CAVE = 152, CAVE_SEEN = 188,
            EYE = 214, BACK = 280, END = 322;
    /** Who has beaten the colossus only looks round, and then to where it lies: there is nothing in the cave any more. */
    private static final int QUIET_END = 166;
    /** The wait before the landing shows: at least this long, at most that (ticks). */
    private static final int WAIT_LOOK = 5, WAIT_MIN = 6 * WAIT_LOOK + 2, WAIT_MAX = 300;
    private static final double FALL_SPEED = Descent.DROP / (double) DOWN;
    /** Sight, in blocks, while the camera looks at the cave. */
    private static final float CAVE_SIGHT = 130;

    private static Part part = Part.NONE;
    private static int time;
    private static boolean toldDark;
    private static ClientLevel level;
    // The jump: where the player stood and looked, the bridge's last block, and which way it goes.
    private static Vec3 from = Vec3.ZERO, look = Vec3.ZERO, edge = Vec3.ZERO, ahead = Vec3.ZERO;
    private static float fromYaw, jumpYaw;
    /** The landing: where the player's feet come down. */
    private static Vec3 middle = Vec3.ZERO;

    private DescentCutscene() {}

    public static boolean active() {
        return part != Part.NONE;
    }

    /** Whether this cutscene or the one of a death down there has the player: no HUD, no hands. */
    static boolean handsOff() {
        return active() || DeathScene.active() || RiseScene.active() || GrabScene.active() || FallScene.active();
    }

    // ---- From the server ----

    public static void jump(DescentPayloads.Jump payload) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        minecraft.setScreen(null);
        level = minecraft.level;
        from = player.position();
        look = player.getLookAngle();
        fromYaw = player.getYRot();
        jumpYaw = fromYaw + Mth.wrapDegrees(payload.yaw() - fromYaw);
        ahead = Vec3.directionFromRotation(0, payload.yaw());
        // Onto the very last block, the one that sticks out.
        edge = Vec3.atBottomCenterOf(payload.edge()).add(ahead);
        player.getAbilities().flying = false;
        toldDark = false;
        time = 0;
        part = Part.JUMP;
    }

    /** The player has been moved over their arena: play the landing there once it can be seen. */
    static void land(BlockPos arena) {
        middle = Vec3.atBottomCenterOf(arena);
        level = Minecraft.getInstance().level;
        time = 0;
        part = Part.WAIT;
        DepthsView.setEye(0);
    }

    static void stop() {
        if (part == Part.NONE) {
            return;
        }
        part = Part.NONE;
        level = null;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.setForcedPose(null);
        }
        DepthsView.setSight(-1);
        DepthsView.setEye(1);
    }

    // ---- The player ----

    /** Where the player is, {@code t} ticks into the part. */
    private static Vec3 player(double t) {
        if (part == Part.JUMP) {
            if (t <= LEAP) {
                // Up to the edge.
                return from.lerp(edge, smooth((t - 14) / 26));
            }
            double s = t - LEAP;
            // A leap, then the fall, as fast as falling gets.
            double topSpeedAt = 36, fallen = 0.04 * Math.min(s, topSpeedAt) * Math.min(s, topSpeedAt)
                    + Math.max(0, s - topSpeedAt) * 0.08 * topSpeedAt;
            double y = edge.y + 0.46 * Math.min(s, topSpeedAt) - fallen;
            return edge.add(ahead.scale(8 * (1 - Math.exp(-s / 18)))).with(net.minecraft.core.Direction.Axis.Y, Math.max(DARK_Y, y));
        }
        if (part == Part.WAIT || t < DOWN) {
            return middle.add(0, part == Part.WAIT ? Descent.DROP : Descent.DROP - FALL_SPEED * t, 0);
        }
        if (RemainsView.there()) {
            return middle;
        }
        // The flinch: a small start backward, away from the cave.
        double start = smooth((t - FLINCH) / 5), hop = t > FLINCH && t < FLINCH + 5 ? 0.22 * Math.sin((t - FLINCH) / 5 * Math.PI) : 0;
        return middle.add(0, hop, 0.7 * start);
    }

    /** The player's body's yaw, their head's yaw and their pitch, {@code t} ticks into the part. */
    private static float[] turned(double t) {
        if (part == Part.JUMP) {
            float yaw = Mth.lerp((float) smooth(t / 18), fromYaw, jumpYaw);
            // A look down before the leap.
            float down = (float) (smooth((t - 34) / 8) * (1 - smooth((t - LEAP + 2) / 6)));
            float falling = (float) smooth((t - LEAP - 4) / 14);
            return new float[] {yaw, yaw, 45 * down + 55 * falling};
        }
        if (t < DOWN || part == Part.WAIT) {
            return new float[] {180, 180, 50};
        }
        // Facing -z, the cave: head low from the landing, then left, right, ahead.
        float pitch = (float) (38 * (1 - smooth((t - UP + 6) / 10)) - 8 * smooth((t - LEFT) / 10) * (1 - smooth((t - AHEAD) / 8)));
        float head = (float) (-62 * smooth((t - LEFT) / 12) + 126 * smooth((t - RIGHT) / 16) - 64 * smooth((t - AHEAD) / 10));
        float body = head * 0.35f;
        if (RemainsView.there()) {
            float round = Mth.wrapDegrees(atRemains() - 180) * (float) smooth((t - AHEAD) / 26);
            return new float[] {180 + body + round, 180 + head + round, pitch};
        }
        // The flinch, shoulders up; then eyes on the cave.
        double flinch = smooth((t - FLINCH) / 3) * (1 - smooth((t - FLINCH - 8) / 6));
        pitch += (float) (-14 * flinch - 6 * smooth((t - CAVE) / 9));
        head += (float) (18 * flinch);
        return new float[] {180 + body, 180 + head, pitch};
    }

    /** The way to what is left of the colossus, as a yaw. */
    private static float atRemains() {
        return (float) (Mth.atan2(-RemainsView.shape().x, RemainsView.shape().z) * Mth.RAD_TO_DEG);
    }

    private static void movePlayer(LocalPlayer player) {
        Vec3 before = player(Math.max(0, time - 1)), now = player(time);
        player.setPos(now);
        player.xo = player.xOld = before.x;
        player.yo = player.yOld = before.y;
        player.zo = player.zOld = before.z;
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        float[] was = turned(Math.max(0, time - 1)), is = turned(time);
        player.yBodyRotO = was[0];
        player.yBodyRot = is[0];
        player.yRotO = player.yHeadRotO = was[1];
        player.setYRot(is[1]);
        player.yHeadRot = is[1];
        player.xRotO = was[2];
        player.setXRot(is[2]);
        boolean falling = part == Part.JUMP ? time > LEAP : time < DOWN;
        boolean crouched = part == Part.JUMP ? time > LEAP - 9 && time <= LEAP
                : part == Part.LAND && (time >= DOWN && time < UP || !RemainsView.there() && time > FLINCH && time < FLINCH + 9);
        player.setForcedPose(crouched ? Pose.CROUCHING : Pose.STANDING);
        // Arms and legs flail in the fall, and walk the steps to the edge.
        double walked = before.multiply(1, 0, 1).distanceTo(now.multiply(1, 0, 1));
        player.walkAnimation.update(falling ? 0.9f : (float) Math.min(1, walked * 4), 0.4f);
    }

    // ---- The camera ----

    /** The view at this moment, or null when there is no cutscene. Called by CameraMixin. */
    public static View view(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (part == Part.NONE || player == null || minecraft.level != level) {
            return null;
        }
        // What was last put in place is the time now: the picture runs from the tick before it to it.
        double t = Math.max(0, time - 1 + partialTick);
        Vec3 eyes = new Vec3(0, player.getEyeHeight(Pose.STANDING), 0);
        return part == Part.JUMP ? jumpView(t, eyes) : part == Part.WAIT ? waitView() : landView(t, eyes);
    }

    private static View jumpView(double t, Vec3 eyes) {
        Vec3 self = player(t);
        Vec3 eye = from.add(eyes);
        Vec3 out = edge.add(ahead.scale(-8.5)).add(0, 4.2, 0);
        // Off at once, slowing down as it gets there, so that the player is in the picture from the start.
        double going = 1 - Math.pow(1 - Mth.clamp(t / OUT, 0, 1), 3);
        Vec3 at = eye.lerp(out, going);
        // First where the player looked, then past them over the edge, then at them as they go.
        Vec3 target = eye.add(look.scale(9)).lerp(edge.add(ahead.scale(4)).add(0, 0.4, 0), smooth(t / (OUT * 0.8)));
        target = target.lerp(self.add(0, 0.9, 0), smooth((t - LEAP + 6) / 12));
        double s = t - LEAP;
        if (s > 5) {
            // Out over the edge, and down after them: above and a little behind, catching up.
            Vec3 chase = player(Math.max(LEAP, t - 5)).add(ahead.scale(-1.6)).add(0, 7.5, 0);
            double over = smooth((s - 5) / 13), down = smooth((s - 15) / 20);
            at = new Vec3(Mth.lerp(over, at.x, chase.x), Mth.lerp(down, at.y, chase.y), Mth.lerp(over, at.z, chase.z));
        }
        return look(at, target, t, 0, outOfHead(at, self.add(eyes)));
    }

    private static View landView(double t, Vec3 eyes) {
        Vec3 self = player(t);
        boolean quiet = RemainsView.there();
        double shake = 0.9 * fade(t - DOWN, 14) + (quiet ? 0 : 0.5 * fade(t - FLINCH, 16) + 0.45 * fade(t - EYE, 30));
        // Between the player and the cave, low, the cave behind it: it sees their face, and the city behind them.
        Vec3 front = middle.add(-2.1, 1.35, -7.2).lerp(middle.add(-1.2, 1.7, -5.4), smooth((t - UP) / 80));
        View atPlayer = look(front, self.add(0, 1.25, 0), t, shake, true);
        if (quiet) {
            double back = smooth((t - AHEAD) / (QUIET_END - 2 - AHEAD));
            Vec3 eye = self.add(eyes), at = front.lerp(eye, back);
            float[] turned = turned(t);
            return new View(at, atPlayer.yaw() + Mth.wrapDegrees(turned[1] - atPlayer.yaw()) * (float) back, Mth.lerp((float) back, atPlayer.pitch(), turned[2]), outOfHead(at, eye));
        }
        if (t <= CAVE - 6) {
            return atPlayer;
        }
        // Round to the cave, on the spot, then slowly toward it, rising.
        Vec3 at = front.lerp(middle.add(-0.6, 4.2, -10), smooth((t - CAVE) / (CAVE_SEEN - CAVE)))
                .lerp(middle.add(0, 5, -16), smooth((t - CAVE_SEEN) / (BACK - CAVE_SEEN)));
        double back = smooth((t - BACK) / (END - BACK));
        Vec3 eye = self.add(eyes);
        // And back into the player, who is looking there too.
        at = at.lerp(eye, back);
        View atCave = look(at, middle.add(0, 13.5, DepthsShape.LAIR_Z + 6), t, shake, outOfHead(at, eye));
        float round = (float) smooth((t - CAVE + 6) / 26), home = (float) back;
        float yaw = atPlayer.yaw() + Mth.wrapDegrees(atCave.yaw() - atPlayer.yaw()) * round;
        float pitch = Mth.lerp(round, atPlayer.pitch(), atCave.pitch());
        float[] turned = turned(t);
        return new View(at, yaw + Mth.wrapDegrees(turned[1] - yaw) * home, Mth.lerp(home, pitch, turned[2]), atCave.showPlayer());
    }

    /** Whether the camera is far enough from the player's eyes not to see the head from inside. */
    private static boolean outOfHead(Vec3 camera, Vec3 eyes) {
        return camera.distanceToSqr(eyes) > 0.45 * 0.45;
    }

    /**
     * While the screen is black, the camera looks all around the landing, a few ticks each way: the game
     * only builds the parts of the world it has looked at, and draws nobody who is in a part not built.
     */
    private static View waitView() {
        Vec3 at = middle.add(-2.1, 1.35, -7.2);
        int way = time / WAIT_LOOK % 6;
        return way == 4 ? new View(at, 0, -80, true) : way == 5 ? new View(at, 0, 70, true) : new View(at, way * 90, 0, true);
    }

    /** Whether everything the landing begins with has been built: the ground, the cave, and all the way the player falls. */
    private static boolean built(net.minecraft.client.renderer.LevelRenderer renderer) {
        for (int y = -1; y <= Descent.DROP + 2; y += 8) {
            if (!renderer.isSectionCompiled(BlockPos.containing(middle.add(0, y, 0)))) {
                return false;
            }
        }
        return renderer.isSectionCompiled(BlockPos.containing(middle.add(0, -1, DepthsShape.MOUTH_Z))) && renderer.hasRenderedAllSections();
    }

    /** 1 at 0, gone after {@code length}, 0 before. */
    private static double fade(double t, double length) {
        return t < 0 || t > length ? 0 : 1 - t / length;
    }

    static View look(Vec3 at, Vec3 target, double t, double shake, boolean showPlayer) {
        Vec3 to = target.subtract(at);
        float yaw = (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
        yaw += (float) (shake * 1.6 * Math.sin(t * 2.7));
        pitch += (float) (shake * 2.2 * Math.sin(t * 3.9 + 1));
        return new View(at, yaw, Mth.clamp(pitch, -89.5f, 89.5f), showPlayer);
    }

    static double smooth(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    // ---- Going on ----

    /** No flying while a cutscene has the player, whether creative's or the wings'. */
    @SubscribeEvent
    static void onClientTickBefore(ClientTickEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && handsOff() && player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (part == Part.NONE || minecraft.isPaused()) {
            return;
        }
        if (player == null || minecraft.level != level || !player.isAlive()) {
            stop();
            return;
        }
        time++;
        switch (part) {
            case JUMP -> {
                movePlayer(player);
                if (time == LEAP) {
                    sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f, 0.6f);
                } else if (time == LEAP + 14) {
                    sound(SoundEvents.ELYTRA_FLYING, 0.5f, 0.8f);
                }
                if (!toldDark && player(time).y <= DARK_Y) {
                    toldDark = true;
                    PacketDistributor.sendToServer(new Tell(Tell.DARK));
                }
            }
            case WAIT -> {
                movePlayer(player);
                if (time >= WAIT_MIN && built(minecraft.levelRenderer) || time >= WAIT_MAX) {
                    CaveFront.build(minecraft);  // while the screen is black
                    part = Part.LAND;
                    time = 0;
                }
            }
            case LAND -> {
                movePlayer(player);
                tickLanding(minecraft, player);
            }
            default -> { }
        }
    }

    private static void tickLanding(Minecraft minecraft, LocalPlayer player) {
        if (time == DOWN) {
            minecraft.getSoundManager().stop(SoundEvents.ELYTRA_FLYING.getLocation(), null);
            sound(SoundEvents.PLAYER_BIG_FALL, 1, 0.8f);
            sound(SoundEvents.MACE_SMASH_GROUND, 0.7f, 0.7f);
            for (int i = 0; i < 60; i++) {
                double angle = level.random.nextDouble() * Math.PI * 2, speed = 0.1 + level.random.nextDouble() * 0.25;
                level.addParticle(i % 3 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE
                                : new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE_BRICKS.defaultBlockState()),
                        middle.x + Math.cos(angle) * 0.6, middle.y + 0.1, middle.z + Math.sin(angle) * 0.6,
                        Math.cos(angle) * speed * (i % 3 == 0 ? 0.3 : 1), 0.03, Math.sin(angle) * speed * (i % 3 == 0 ? 0.3 : 1));
            }
        } else if (time == LEFT || time == RIGHT) {
            sound(SoundEvents.AMBIENT_CAVE.value(), 0.5f, 0.7f);
        } else if (RemainsView.there()) {
            DepthsView.setSight(time < AHEAD ? DepthsView.SIGHT : (float) Mth.lerp(smooth((time - AHEAD) / 30.0), DepthsView.SIGHT, CAVE_SIGHT));
            if (time >= QUIET_END) {
                stop();
                player.setPos(middle);
                PacketDistributor.sendToServer(new Tell(Tell.DONE));
            }
            return;
        } else if (time == FLINCH) {
            sound(SoundEvents.WARDEN_STEP, 2, 0.5f);
            sound(SoundEvents.DEEPSLATE_BREAK, 1, 0.5f);
        } else if (time == EYE) {
            sound(SoundEvents.BEACON_ACTIVATE, 1.2f, 0.5f);
            sound(SoundEvents.WARDEN_AMBIENT, 2, 0.5f);
        } else if (time == EYE + 26) {
            sound(SoundEvents.WARDEN_HEARTBEAT, 2, 0.6f);
        }
        if (time == EYE) {
            DepthsView.startEye();
        }
        // The fog draws back while the camera looks at the cave, or the eye would not be seen.
        double open = smooth((time - CAVE) / 34.0) * (1 - smooth((time - BACK) / (double) (END - BACK)));
        DepthsView.setSight((float) Mth.lerp(open, DepthsView.SIGHT, CAVE_SIGHT));
        if (time >= END) {
            stop();
            player.setPos(middle.add(0, 0, 0.7));
            PacketDistributor.sendToServer(new Tell(Tell.DONE));
        }
    }

    private static void sound(SoundEvent sound, float volume, float pitch) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && level != null) {
            level.playLocalSound(player, sound, SoundSource.PLAYERS, volume, pitch);
        }
    }

    // ---- The screen ----

    /** Black as the fall goes into the dark, and bars above and below like a film's. */
    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        DeathScene.render(graphics, deltaTracker);
        RiseScene.render(graphics, deltaTracker);
        GrabScene.render(graphics, deltaTracker);
        FallScene.render(graphics, deltaTracker);
        if (part == Part.NONE) {
            return;
        }
        double t = Math.max(0, time - 1 + deltaTracker.getGameTimeDeltaPartialTick(false));
        double black = switch (part) {
            case JUMP -> smooth((BLACK_FROM - player(t).y) / (BLACK_FROM - BLACK_TO));
            case WAIT -> 1;
            default -> 1 - smooth(t / 16);
        };
        double bars = part == Part.JUMP ? smooth(t / 30) : part == Part.LAND ? 1 - smooth((t - END + 18) / 18) : 1;
        int width = graphics.guiWidth(), height = graphics.guiHeight(), bar = (int) Math.round(height * 0.11 * bars);
        if (bar > 0) {
            graphics.fill(0, 0, width, bar, 0xFF000000);
            graphics.fill(0, height - bar, width, height, 0xFF000000);
        }
        if (black > 0.003) {
            graphics.fill(0, 0, width, height, (int) (black * 255) << 24);
        }
    }

    /** No HUD but this and what is said in chat. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (handsOff() && !event.getName().equals(LAYER_ID) && !event.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CHAT)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onHand(RenderHandEvent event) {
        if (handsOff()) {
            event.setCanceled(true);
        }
    }

    // ---- The player's hands off ----

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onMovementInput(MovementInputUpdateEvent event) {
        if (!handsOff()) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (handsOff()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    /** Only the game menu, chat and what the game itself must show open meanwhile. */
    @SubscribeEvent
    static void onScreen(ScreenEvent.Opening event) {
        if (handsOff() && (event.getNewScreen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
                || event.getNewScreen() instanceof net.minecraft.client.gui.screens.advancements.AdvancementsScreen)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }
}
