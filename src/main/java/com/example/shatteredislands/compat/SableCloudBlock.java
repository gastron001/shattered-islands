package com.example.shatteredislands.compat;

import com.example.shatteredislands.world.CloudBlock;
import dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;

/**
 * Cloud that holds up Sable physics structures which settle on it gently. A structure that hits
 * it harder than {@link #MAX_SUPPORTED_IMPACT} passes through, like a player does.
 *
 * <p>Sable only tells the block how fast the structure hit it, not how heavy it is, so the
 * impact speed stands in for downward force: a slow touch-down is held, a hard landing or a
 * fast fall is not. Only loaded when Sable is installed.
 */
public class SableCloudBlock extends CloudBlock implements BlockWithSubLevelCollisionCallback {
    /** Impact speed in blocks per second above which a structure falls through. */
    public static final double MAX_SUPPORTED_IMPACT = 2.5;

    private static final BlockSubLevelCollisionCallback CALLBACK = (pos, otherPos, point, impactVelocity) ->
            Math.abs(impactVelocity) > MAX_SUPPORTED_IMPACT
                    ? new BlockSubLevelCollisionCallback.CollisionResult(new org.joml.Vector3d(), true)
                    : BlockSubLevelCollisionCallback.CollisionResult.NONE;

    public SableCloudBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockSubLevelCollisionCallback sable$getCallback() {
        return CALLBACK;
    }
}
