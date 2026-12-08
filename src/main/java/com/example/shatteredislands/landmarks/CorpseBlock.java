package com.example.shatteredislands.landmarks;

import com.example.shatteredislands.lore.Lore;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The man who died at the rift: a skeleton now (drawn with the vanilla skeleton's model, see
 * client/LandmarkRenderers), sitting with his back against the side of one of its pillars, legs
 * out (FACING: the way his legs point), a book on his knees under his hands: the
 * fourth volume (Lore#BOOKS). Take it, and he falls apart: a heap of bones is left (collapsed),
 * and stays. (The Torn Note is not here: it comes down with the rift sword, see entity/RiftSword.)
 */
public class CorpseBlock extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.EntityBlock {
    public static final MapCodec<CorpseBlock> CODEC = simpleCodec(CorpseBlock::new);
    public static final BooleanProperty COLLAPSED = BooleanProperty.create("collapsed");
    private static final VoxelShape SITTING = Block.box(1, 0, 1, 15, 14, 15), HEAP = Block.box(1, 0, 1, 15, 7, 15);

    public CorpseBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.SOUTH).setValue(COLLAPSED, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, COLLAPSED);
    }

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CorpseBlockEntity(pos, state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(COLLAPSED) ? HEAP : SITTING;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!state.getValue(COLLAPSED)) {
            // The book, from under his hands; and with it he goes to pieces.
            give(player, Lore.BOOKS.get(3).get().getDefaultInstance());
            level.setBlock(pos, state.setValue(COLLAPSED, true), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.SKELETON_DEATH, SoundSource.BLOCKS, 0.6f, 0.6f);
            level.playSound(null, pos, SoundEvents.BONE_BLOCK_BREAK, SoundSource.BLOCKS, 1, 0.8f);
            ((ServerLevel) level).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()),
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 30, 0.3, 0.4, 0.3, 0.05);
            player.displayClientMessage(Component.translatable("shatteredislands.corpse.book").withStyle(ChatFormatting.GRAY,
                    ChatFormatting.ITALIC), true);
            return InteractionResult.CONSUME;
        }
        player.displayClientMessage(Component.translatable("shatteredislands.corpse.empty").withStyle(ChatFormatting.GRAY), true);
        return InteractionResult.CONSUME;
    }

    private static void give(Player player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

}
