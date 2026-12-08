package dev.ryanhcode.sable.api.physics.callback;

import net.minecraft.core.BlockPos;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Compile-time stub of Sable's interface (sable-neoforge 2.0.3). Not packaged. */
public interface BlockSubLevelCollisionCallback {
    /**
     * @param pos the world block that was hit
     * @param otherPos the physics structure's block, may be null
     * @param impactVelocity the speed of the impact
     */
    CollisionResult sable$onCollision(BlockPos pos, BlockPos otherPos, Vector3d point, double impactVelocity);

    record CollisionResult(Vector3dc tangentMotion, boolean removeCollision) {
        public static final CollisionResult NONE = new CollisionResult(new Vector3d(), false);
    }
}
