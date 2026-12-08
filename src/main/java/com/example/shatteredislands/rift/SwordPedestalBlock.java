package com.example.shatteredislands.rift;

import com.example.shatteredislands.solarium.Solarium;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * A sword pedestal (see SwordRifts), in one of a few stones. Set a Solarium Sword in it and the
 * sword remembers it; take it back with an empty hand. Its front faces whoever placed it, and
 * carries the engraved name: the item's name if renamed at an anvil, else the biome's. A named
 * name tag used on it engraves its name instead.
 */
public class SwordPedestalBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /**
     * Half a block: four tiers stepping in, the front a framed plaque leaning back over them (where the
     * name is), the slot for the blade on top. Model: tools/make_sword_rifts.py.
     */
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(1, 0, 1, 15, 2, 15),
            Block.box(1.75, 2, 1.75, 14.25, 4, 14.25),
            Block.box(2.75, 4, 2.75, 13.25, 6, 13.25),
            Block.box(3.5, 6, 3.5, 12.5, 8, 12.5));

    private final SwordRifts.Stone stone;

    public SwordPedestalBlock(Properties properties, SwordRifts.Stone stone) {
        super(properties);
        this.stone = stone;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public SwordRifts.Stone stone() {
        return stone;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(properties -> new SwordPedestalBlock(properties, stone));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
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
        return new SwordPedestalBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != SwordRifts.PEDESTAL_ENTITY.get()) {
            return null;
        }
        return (l, pos, s, entity) -> ((SwordPedestalBlockEntity) entity).serverTick();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof SwordPedestalBlockEntity pedestal) {
            Component custom = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
            pedestal.engrave(server, custom);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (stack.is(net.minecraft.world.item.Items.NAME_TAG) && stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
                && level.getBlockEntity(pos) instanceof SwordPedestalBlockEntity named) {
            if (!level.isClientSide) {
                if (named.id() == null) {
                    named.engrave((ServerLevel) level, null);
                }
                Component newName = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
                named.rename((ServerLevel) level, newName);
                stack.consume(1, player);
                level.playSound(null, pos, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 1, 1);
                player.displayClientMessage(Component.translatable("shatteredislands.sword_pedestal.renamed",
                        newName.copy().withStyle(ChatFormatting.GOLD)), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!stack.is(Solarium.SOLARIUM_SWORD.get()) || !(level.getBlockEntity(pos) instanceof SwordPedestalBlockEntity pedestal)
                || !pedestal.sword().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            if (pedestal.id() == null) {
                pedestal.engrave((ServerLevel) level, null);  // placed some other way than by a player
            }
            ItemStack sword = stack.copyWithCount(1);
            SwordRifts.remember(sword, pedestal.id());
            pedestal.setSword(sword);
            stack.consume(1, player);
            level.playSound(null, pos, SoundEvents.TRIDENT_HIT_GROUND, SoundSource.BLOCKS, 1, 0.8f);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.8f, 1.2f);
            player.displayClientMessage(Component.translatable("shatteredislands.sword_pedestal.remembered",
                    pedestal.name().copy().withStyle(ChatFormatting.GOLD)), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SwordPedestalBlockEntity pedestal) || pedestal.sword().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            ItemStack taken = pedestal.sword();
            pedestal.setSword(ItemStack.EMPTY);
            if (!player.getInventory().add(taken)) {
                player.drop(taken, false);
            }
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 0.8f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof SwordPedestalBlockEntity pedestal) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, pedestal.sword());
            if (level instanceof ServerLevel server && pedestal.id() != null) {
                SwordRifts.Registry.get(server.getServer()).remove(pedestal.id());
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("shatteredislands.sword_pedestal.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("shatteredislands.sword_pedestal.rename").withStyle(ChatFormatting.DARK_GRAY));
    }
}
