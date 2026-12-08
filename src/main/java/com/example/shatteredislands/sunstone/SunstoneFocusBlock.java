package com.example.shatteredislands.sunstone;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sunstone focus: a glowing sunstone block. Where world generation joins an island to one of its
 * fragments by magic (see Bridges), one sits at each end, and a stream of golden light flows
 * between them (client/SunstoneFocusRenderer). One placed by hand is only a light.
 */
public class SunstoneFocusBlock extends BaseEntityBlock {
    public static final MapCodec<SunstoneFocusBlock> CODEC = simpleCodec(SunstoneFocusBlock::new);

    public SunstoneFocusBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SunstoneFocusBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide && type == Sunstone.SUNSTONE_FOCUS_ENTITY.get()
                ? (l, pos, s, entity) -> ((SunstoneFocusBlockEntity) entity).clientTick()
                : null;
    }
}
