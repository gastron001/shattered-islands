package com.example.shatteredislands.world;

import com.example.shatteredislands.sunstone.SunstoneFocusBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Old worlds only: an invisible point inside the rock at the bottom of an island or fragment, where
 * a magic link used to come out of the stone, leaving a hole there. Links are kept as coordinates
 * now (MagicLinks), so each of these turns back into the island's stone as soon as it is loaded.
 */
public class MagicAnchorBlock extends BaseEntityBlock {
    public static final MapCodec<MagicAnchorBlock> CODEC = simpleCodec(MagicAnchorBlock::new);

    public MagicAnchorBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SunstoneFocusBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (l, pos, s, entity) -> l.setBlock(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(),
                net.minecraft.world.level.block.Block.UPDATE_ALL);
    }
}
