package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.entity.RelicColossus;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The fourth phase of a ColossusFight. Broken past mending, and still being broken, what runs the colossus reckons that
 * the best it can do is to destroy the trouble together with itself and the world it is in. A magnetic storm rises round
 * what is left of it (StormShape); it tears the manipulator out of the player's hands, and that, caught in it, holds it
 * open for them. They climb the rubble in it to its eye, over the fog, and there, between the beams the core gives off,
 * break the three power nodes with their own hands: one blow each. Then the core dies down, and is theirs to take; and
 * with nothing left to hold it up, all of it comes down, and they with it (a cutscene, client/depths/FallScene).
 *
 * <p>If the time runs out first, they see it burst from far off; time stands still for all but them, and runs back to
 * where the third phase began.
 */
final class ColossusStorm {
    enum Outcome { NONE, WON, AGAIN }

    static final String NODE_TAG = ColossusFight.MODULE_TAG + "_node", CORE_TAG = ColossusFight.MODULE_TAG + "_core";
    private static final double NODE_BOX = 2.2, CORE_BOX = 2.4, BEAM_REACH = 0.65;
    /** Between two burns by the beams; how near the player must be for there to be anything to strike at. */
    private static final int BURNS = 14, NEAR = 70;
    /** How often it is seen to that what carries the player is there: the city may not be out of its way at first. */
    private static final int BUILDS = 30;
    /** What it says as it begins, and when. */
    private static final int[] SAYS = {10, 80, 160};

    private final ColossusFight fight;
    private final ServerLevel sky;
    private final BlockPos middle;
    private final StormShape shape;
    /** When each piece of rubble that gives way was stepped on, on the storm's clock; below 0 if it is there. */
    private final int[] stepped;
    private final Interaction[] boxes = new Interaction[StormShape.NODES];
    private Interaction coreBox;
    /** The core, if there was no room for it: left with the player once they are back up. */
    private ItemStack owed = ItemStack.EMPTY;
    private int time, nodes, burnt = -100;
    /** Ticks since all nodes were broken, since the core was taken, and since the time ran out; below 0 if not. */
    private int sunk = -1, taken = -1, over = -1;

    ColossusStorm(ColossusFight fight, ServerLevel sky, BlockPos middle, StormShape shape, ServerPlayer player) {
        this.fight = fight;
        this.shape = shape;
        this.stepped = new int[shape.pads.size()];
        java.util.Arrays.fill(stepped, -1);
        this.sky = sky;
        this.middle = middle;
        tell(player, DescentPayloads.Storm.ON);
    }

    /** Whether the player still has the manipulator, and no hand free. */
    boolean handsFull() {
        return time < StormShape.PULLS;
    }

    StormShape shape() {
        return shape;
    }

    boolean taken() {
        return taken >= 0;
    }

    ItemStack owed() {
        return owed;
    }

    /** Whether nothing can hurt the player: the end of it all has come, one way or the other. */
    boolean untouchable() {
        return over >= 0 || sunk >= 0;
    }

    /** For the command: as if every node had been broken. */
    void end(ServerPlayer player) {
        while (sunk < 0 && over < 0) {
            breakNode(player, Integer.numberOfTrailingZeros(~nodes));
        }
    }

    /** For tests and the command: on to where only that many ticks are left. */
    void skipTo(ServerPlayer player, int left) {
        if (sunk < 0 && over < 0) {
            time = Math.max(time, StormShape.OPENS + StormShape.LENGTH - left);
            build();
            tell(player, DescentPayloads.Storm.ON);
        }
    }

    Outcome tick(ServerPlayer player, RelicColossus colossus, Vec3 at) {
        player.resetFallDistance();  // the storm carries them
        if (over >= 0) {
            return ++over >= StormShape.AGAIN ? Outcome.AGAIN : Outcome.NONE;
        }
        if (taken >= 0) {
            return falls(player);
        }
        hold(player, at);
        if (sunk >= 0) {
            if (++sunk >= StormShape.SINKS && (coreBox == null || coreBox.isRemoved())) {
                coreBox = fight.box(fight.origin().add(shape.core(sunk)).subtract(0, CORE_BOX / 2, 0), CORE_BOX, CORE_TAG);
            }
            return Outcome.NONE;
        }
        time++;
        if (time % 20 == 0) {
            tell(player, DescentPayloads.Storm.ON);  // the client counts for itself; this keeps it right
        }
        for (int i = 0; i < SAYS.length; i++) {
            if (time == SAYS[i]) {
                say(player, "storm." + (i + 1));
            }
        }
        if (time >= StormShape.OPENS - BUILDS && time % BUILDS == 0) {
            build();
        }
        crumble(player, at);
        if (time == StormShape.OPENS) {
            say(player, "storm.open");
        }
        int left = StormShape.OPENS + StormShape.LENGTH - time;
        if (left == 60 * 20 || left == 15 * 20) {
            say(player, "storm.left", left / 20);
        }
        if (time >= StormShape.OPENS) {
            boolean near = Math.hypot(at.x - shape.x, at.z - shape.z) < NEAR;
            for (int node = 0; near && node < boxes.length; node++) {
                if ((nodes >> node & 1) == 0 && (boxes[node] == null || boxes[node].isRemoved())) {
                    boxes[node] = fight.box(fight.origin().add(shape.node(node)).subtract(0, NODE_BOX / 2, 0), NODE_BOX, NODE_TAG);
                }
            }
            burn(player, colossus, at);
        }
        if (left <= 0) {
            burst(player);
        }
        return Outcome.NONE;
    }

    private void burn(ServerPlayer player, RelicColossus colossus, Vec3 at) {
        if (player.isSpectator() || time - burnt < BURNS || at.y < StormShape.DECK - 1 || at.distanceTo(shape.core) > StormShape.SHELL) {
            return;
        }
        for (StormShape.Beam beam : shape.beams(time, Integer.bitCount(nodes))) {
            if (beam.burns() && shape.off(beam, at) < BEAM_REACH) {
                burnt = time;
                sky.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 1, 1.4f);
                fight.hit(player, colossus, 0.15f, ColossusFight.away(at, shape.x, shape.z, 0.3, 0.2));
                return;
            }
        }
    }

    /** Whoever gets far out of it all is put back on the ground before it (the client holds them too: StormView). */
    private void hold(ServerPlayer player, Vec3 at) {
        ((com.example.shatteredislands.mixin.ServerGamePacketListenerAccessor) player.connection).shatteredislands$setAboveGroundTickCount(0);
        double out = Math.hypot(at.x - shape.x, at.z - shape.z);
        if ((at.y < 60 ? shape.past(at.x, at.z) <= 5 : out < 50) && at.y > -6 && at.y < StormShape.CORE_Y + 40) {
            return;
        }
        Vec3 back = fight.origin().add(shape.x, 1, shape.z).add(shape.inward.scale(24));
        player.stopRiding();
        player.teleportTo(sky, back.x, back.y, back.z, player.getYRot(), 0);
        player.setDeltaMovement(Vec3.ZERO);
    }

    /** What gives way under the player: it shakes, is gone, and is back a little later. */
    private void crumble(ServerPlayer player, Vec3 at) {
        for (int i = 0; i < stepped.length; i++) {
            StormShape.Pad pad = shape.pads.get(i);
            if (!pad.falls()) {
                continue;
            }
            if (stepped[i] < 0) {
                if (player.onGround() && !player.isSpectator() && pad.under(at)) {
                    stepped[i] = time;
                    PacketDistributor.sendToPlayer(player, new DescentPayloads.Crumbles(i));
                }
            } else if (time == stepped[i] + StormShape.SHAKES) {
                StormShape.blocks(middle, pad).forEach(pos -> set(pos, Blocks.BARRIER, Blocks.AIR));
            } else if (time >= stepped[i] + StormShape.BACK) {
                stepped[i] = -1;
                StormShape.blocks(middle, pad).forEach(pos -> set(pos, Blocks.AIR, Blocks.BARRIER));
            }
        }
    }

    // ---- The nodes, and the core ----

    /** Someone has struck at, or reached for, a box: whether it was one of this storm's. */
    boolean touched(ServerPlayer player, Entity box, boolean struck) {
        if (player.isSpectator() || over >= 0) {
            return false;
        }
        if (box == coreBox && coreBox != null) {
            take(player);
            return true;
        }
        for (int node = 0; node < boxes.length; node++) {
            if (box == boxes[node] && struck && (nodes >> node & 1) == 0) {
                breakNode(player, node);
                return true;
            }
        }
        return false;
    }

    private void breakNode(ServerPlayer player, int node) {
        nodes |= 1 << node;
        if (boxes[node] != null) {
            boxes[node].discard();
            boxes[node] = null;
        }
        Vec3 at = fight.origin().add(shape.node(node));
        sky.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, true, at.x, at.y, at.z, 60, 0.5, 0.5, 0.5, 0.5);
        sky.sendParticles(player, ParticleTypes.LARGE_SMOKE, true, at.x, at.y, at.z, 16, 0.4, 0.4, 0.4, 0.05);
        sky.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.6f, 0.6f);
        sky.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2f, 1.2f);
        int left = StormShape.NODES - Integer.bitCount(nodes);
        if (left > 0) {
            say(player, "storm.node", left);
            tell(player, DescentPayloads.Storm.ON);
        } else {
            sunk = 0;
            say(player, "storm.off");
            tell(player, DescentPayloads.Storm.CORE);
        }
    }

    private void take(ServerPlayer player) {
        coreBox.discard();
        coreBox = null;
        taken = 0;
        if (fight.sunheart) {
            // Not made for that: it is burnt out, and goes to pieces as it is touched.
            Vec3 at = fight.origin().add(shape.core(sunk));
            sky.sendParticles(player, new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, new ItemStack(com.example.shatteredislands.wings.Wings.SUNHEART.get())),
                    true, at.x, at.y, at.z, 40, 0.3, 0.3, 0.3, 0.2);
            sky.sendParticles(player, ParticleTypes.FLAME, true, at.x, at.y, at.z, 40, 0.3, 0.3, 0.3, 0.15);
            sky.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 2, 0.6f);
            sky.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2f, 0.8f);
            say(player, "sunheart");
        } else {
            ItemStack core = new ItemStack(DepthsItems.COLOSSUS_CORE.get());
            if (!player.getInventory().add(core)) {
                owed = core;
            }
            sky.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 0.7f);
        }
        sky.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1, 0.6f);
        tell(player, DescentPayloads.Storm.TAKEN);
    }

    /** With the core gone the storm lets go of it all, and it comes down with the player; the client plays that, and moves them. */
    private Outcome falls(ServerPlayer player) {
        ((com.example.shatteredislands.mixin.ServerGamePacketListenerAccessor) player.connection).shatteredislands$setAboveGroundTickCount(0);
        int falling = ++taken - StormShape.LETS_GO;
        if (falling == 0) {
            sweep(sky, middle, shape);
            player.closeContainer();
            player.stopRiding();
            tell(player, DescentPayloads.Storm.FALLS);
        }
        if (falling == StormShape.DOWN + 24) {
            lay(sky, middle, shape);
        }
        if (falling < StormShape.FALLEN) {
            return Outcome.NONE;
        }
        Vec3 stands = fight.origin().add(shape.stands());
        if (player.position().distanceTo(stands) > 1.5) {
            player.teleportTo(sky, stands.x, stands.y, stands.z, (float) Math.toDegrees(Math.atan2(shape.inward.x, -shape.inward.z)), 0);
        }
        player.setDeltaMovement(Vec3.ZERO);
        return Outcome.WON;
    }

    /** The time has run out: the player sees it from far off. */
    private void burst(ServerPlayer player) {
        over = 0;
        discardBoxes();
        Vec3 at = fight.origin().add(shape.view);
        player.closeContainer();
        player.stopRiding();
        Vec3 way = shape.inward.scale(-1);
        player.teleportTo(sky, at.x + way.x * 1.6, at.y, at.z + way.z * 1.6, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), 34);
        player.setDeltaMovement(Vec3.ZERO);
        tell(player, DescentPayloads.Storm.BURSTS);
        fight.mend();
    }

    // ---- What carries the player ----

    private void build() {
        java.util.Set<BlockPos> gone = new java.util.HashSet<>();
        for (int i = 0; i < stepped.length; i++) {
            if (stepped[i] >= 0) {
                gone.addAll(StormShape.blocks(middle, shape.pads.get(i)));
            }
        }
        for (BlockPos pos : shape.blocks(middle)) {
            if (!gone.contains(pos)) {
                set(pos, Blocks.AIR, Blocks.BARRIER);
            }
        }
    }

    private void set(BlockPos pos, Block from, Block to) {
        set(sky, pos, from, to);
    }

    private static void set(ServerLevel sky, BlockPos pos, Block from, Block to) {
        if (sky.getBlockState(pos).is(from)) {
            sky.setBlock(pos, to.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** What lies there after it all can be walked on, and not through. */
    static void lay(ServerLevel sky, BlockPos middle, StormShape shape) {
        shape.remains(middle).forEach(pos -> set(sky, pos, Blocks.AIR, Blocks.BARRIER));
    }

    /** Takes it away again, whether or not it is there. */
    static void sweep(ServerLevel sky, BlockPos middle, StormShape shape) {
        shape.blocks(middle).forEach(pos -> set(sky, pos, Blocks.BARRIER, Blocks.AIR));
        shape.remains(middle).forEach(pos -> set(sky, pos, Blocks.BARRIER, Blocks.AIR));
    }

    /** What there is of it besides the barriers. Those stay until the arena is cleared (Descent#clear): someone may lie dying on them. */
    void stop() {
        discardBoxes();
    }

    private void discardBoxes() {
        for (int i = 0; i < boxes.length; i++) {
            if (boxes[i] != null) {
                boxes[i].discard();
                boxes[i] = null;
            }
        }
        if (coreBox != null) {
            coreBox.discard();
            coreBox = null;
        }
    }

    private void tell(ServerPlayer player, int what) {
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Storm(what, time, nodes, shape.x, shape.z));
    }

    /** A line in the chat from what runs the colossus: not its voice, only what the machine reports. */
    static void say(ServerPlayer player, String line, Object... with) {
        player.sendSystemMessage(Component.translatable("shatteredislands.colossus.system").withStyle(ChatFormatting.DARK_RED)
                .append(" ").append(Component.translatable("shatteredislands.colossus.system." + line, with).withStyle(ChatFormatting.GOLD)));
        player.playNotifySound(SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 1, 0.6f);
    }
}
