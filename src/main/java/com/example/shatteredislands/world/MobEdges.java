package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Mobs in the Shattered Islands do not walk off the islands. Vanilla pathfinding avoids big drops,
 * but mobs still stray over the edge while wandering, panicking or cutting corners, and below the
 * islands there is only the void. So a mob on the ground that is about to step where there is no
 * ground within {@link #SAFE_DROP} blocks below stops instead and picks a new path. Mobs knocked
 * back (hurt this moment) and mobs a player rides are left alone.
 */
public final class MobEdges {
    /** A drop of up to this many blocks is fine; deeper counts as the island's edge. */
    private static final int SAFE_DROP = 4;
    /** How far past its side a mob looks ahead, in blocks. */
    private static final double LOOK_AHEAD = 0.35;

    private MobEdges() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(MobEdges::onEntityTick);
    }

    private static void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || !mob.onGround()
                || mob.hurtTime > 0 || mob.getControllingPassenger() instanceof Player
                || !mob.level().dimension().equals(ShatteredIslands.DIMENSION)) {
            return;
        }
        Vec3 motion = mob.getDeltaMovement();
        double speed = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (speed < 1e-4) {
            return;
        }
        double reach = mob.getBbWidth() / 2 + LOOK_AHEAD + speed;
        double x = mob.getX() + motion.x / speed * reach;
        double z = mob.getZ() + motion.z / speed * reach;
        if (hasGround(mob.level(), x, mob.getY(), z)) {
            return;
        }
        mob.setDeltaMovement(0, motion.y, 0);
        mob.getNavigation().stop();
    }

    /** True if there is something to stand on (or water) at x, z within SAFE_DROP blocks below y. */
    private static boolean hasGround(Level level, double x, double y, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        // From the block at the feet (a step up is not a drop) down.
        int top = Mth.floor(y + 0.5);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int by = top; by >= top - 1 - SAFE_DROP && by >= level.getMinBuildHeight(); by--) {
            pos.set(bx, by, bz);
            BlockState state = level.getBlockState(pos);
            if (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
