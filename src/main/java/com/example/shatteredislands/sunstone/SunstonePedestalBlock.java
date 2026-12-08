package com.example.shatteredislands.sunstone;

import com.example.shatteredislands.lore.Discovery;
import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.solarium.Solarium;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Sunstone pedestal: holds one item on its top (use an item on it to set it down, an empty hand to
 * take it back). A Dull Solarium Ingot set on it under open sky charges into a Solarium Ingot
 * through the day (see SunstonePedestalBlockEntity) — unless Create is installed (see Refining).
 */
public class SunstonePedestalBlock extends BaseEntityBlock {
    public static final MapCodec<SunstonePedestalBlock> CODEC = simpleCodec(SunstonePedestalBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(1, 0, 1, 15, 3, 15),     // foot
            Block.box(4, 3, 4, 12, 12, 12),    // column
            Block.box(2, 12, 2, 14, 15, 14));  // top

    public SunstonePedestalBlock(Properties properties) {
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SunstonePedestalBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != Refining.SUNSTONE_PEDESTAL_ENTITY.get()) {
            return null;
        }
        return level.isClientSide
                ? (l, pos, s, entity) -> ((SunstonePedestalBlockEntity) entity).clientTick()
                : (l, pos, s, entity) -> ((SunstonePedestalBlockEntity) entity).serverTick();
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SunstonePedestalBlockEntity pedestal) || !pedestal.held().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            pedestal.setHeld(stack.copyWithCount(1));
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SunstonePedestalBlockEntity pedestal) || pedestal.held().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            ItemStack taken = pedestal.held();
            pedestal.setHeld(ItemStack.EMPTY);
            if (taken.is(Solarium.SOLARIUM_INGOT.get())) {
                Discovery.made(player, Discovery.INGOT_MADE);  // woken by their own hand
            }
            if (!player.getInventory().add(taken)) {
                player.drop(taken, false);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof SunstonePedestalBlockEntity pedestal) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, pedestal.held());
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
