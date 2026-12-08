package com.example.shatteredislands.landmarks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Something left lying about in the ruins: an item, as the block holds it (PropBlockEntity), drawn
 * lying on the floor, leaning against a wall, hanging on one or standing up (client/PropRenderer);
 * or the Mage's Notes, fallen face down off a lectern. Facing is towards what it leans or hangs on.
 * Use it to take the item; the block goes with it.
 *
 * <p>It may lie under a cobweb (web=covered): the first use pulls the web aside against the wall
 * (facing), the next takes the item, and half a minute after that the web is gone too.
 * Placed only by the landmarks (see Landmarks); it has no item of its own.
 */
public class PropBlock extends BaseEntityBlock {
    public static final MapCodec<PropBlock> CODEC = simpleCodec(PropBlock::new);

    public enum Pose implements StringRepresentable {
        LYING, LEANING, HANGING, STANDING, FALLEN_BOOK;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public enum Web implements StringRepresentable {
        NONE, COVERED, ASIDE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<Pose> POSE = EnumProperty.create("pose", Pose.class);
    public static final EnumProperty<Web> WEB = EnumProperty.create("web", Web.class);
    /** How long the pulled-aside web stays once the item is taken: half a minute. */
    private static final int WEB_LASTS = 600;

    public PropBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POSE, Pose.LYING).setValue(WEB, Web.NONE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POSE, WEB);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PropBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(WEB) == Web.COVERED) {
            return Shapes.block();
        }
        return switch (state.getValue(POSE)) {
            case LYING -> Block.box(2, 0, 2, 14, 2, 14);
            case FALLEN_BOOK -> Block.box(2, 0, 0, 14, 5, 14);
            case STANDING -> Block.box(4, 0, 4, 12, 9, 12);
            case LEANING, HANGING -> switch (state.getValue(FACING)) {
                case SOUTH -> Block.box(2, 0, 10, 14, 14, 16);
                case EAST -> Block.box(10, 0, 2, 16, 14, 14);
                case WEST -> Block.box(0, 0, 2, 6, 14, 14);
                default -> Block.box(2, 0, 0, 14, 14, 6);
            };
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return true;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PropBlockEntity prop)) {
            return InteractionResult.PASS;
        }
        if (state.getValue(WEB) == Web.COVERED) {
            // Pull the web aside first.
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(WEB, Web.ASIDE), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.WOOL_HIT, SoundSource.BLOCKS, 0.8f, 0.7f);
                ((ServerLevel) level).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBWEB.defaultBlockState()),
                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.02);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        ItemStack held = prop.item();
        if (held.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            prop.clearShown();
        } else {
            ItemStack taken = held.copy();
            prop.setItem(ItemStack.EMPTY);
            if (!player.addItem(taken)) {
                player.drop(taken, false);
            }
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4f, 1.2f);
            if (state.getValue(WEB) == Web.ASIDE) {
                level.scheduleTick(pos, this, WEB_LASTS);  // the web stays a while, then is gone
            } else {
                level.removeBlock(pos, false);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof PropBlockEntity prop && prop.item().isEmpty()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBWEB.defaultBlockState()),
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.01);
            level.removeBlock(pos, false);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof PropBlockEntity prop && !prop.item().isEmpty()) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), prop.item());
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof PropBlockEntity prop ? prop.item().copyWithCount(1) : ItemStack.EMPTY;
    }
}
