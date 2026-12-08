package com.example.shatteredislands.landmarks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Only so the skeleton can be drawn with the vanilla skeleton's model (client/LandmarkRenderers). */
public class CorpseBlockEntity extends BlockEntity {
    public CorpseBlockEntity(BlockPos pos, BlockState state) {
        super(LandmarkBlocks.CORPSE_ENTITY.get(), pos, state);
    }
}
