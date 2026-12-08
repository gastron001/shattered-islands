package com.example.shatteredislands.world;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Cloud: you can walk and fall through it, but inside it vertical movement is damped, so you
 * sink slowly and a fall is broken. Horizontal movement is unchanged. Comes in four densities
 * that look more or less see-through; placed clouds are density 1.
 */
public class CloudBlock extends TransparentBlock {
    public static final MapCodec<CloudBlock> CODEC = simpleCodec(CloudBlock::new);
    public static final int MAX_DENSITY = 3;
    /** 0 = thinnest and most see-through, 3 = thickest. Generated clouds get it from their size. */
    public static final IntegerProperty DENSITY = IntegerProperty.create("density", 0, MAX_DENSITY);

    /** Each tick inside a cloud, vertical speed is multiplied by this. */
    private static final double VERTICAL_DAMPING = 0.6;
    /** Fastest you can sink through a cloud, in blocks per tick (vanilla gravity adds 0.08 per tick). */
    private static final double MAX_SINK_SPEED = 0.1;

    public CloudBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(DENSITY, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DENSITY);
    }

    @Override
    protected MapCodec<? extends TransparentBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        Vec3 motion = entity.getDeltaMovement();
        double y = motion.y * VERTICAL_DAMPING;
        if (y < -MAX_SINK_SPEED) {
            y = -MAX_SINK_SPEED;
        }
        entity.setDeltaMovement(motion.x, y, motion.z);
        entity.resetFallDistance();
    }
}
