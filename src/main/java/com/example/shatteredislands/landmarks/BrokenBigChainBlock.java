package com.example.shatteredislands.landmarks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * A great chain's link snapped through on one side (FACING), for good: nothing joins it there, nor
 * on its sides; only the side across from the break joins a link (see BigChainBlock), or hooks into a
 * solid block there. Joined to nothing, it is closed on that side. Placed, the break is away from what it is placed on.
 * The broken chains of the rift's pillars end in one. Models: tools/make_landmark_blocks.py.
 */
public class BrokenBigChainBlock extends Block {
    public static final MapCodec<BrokenBigChainBlock> CODEC = simpleCodec(BrokenBigChainBlock::new);
    /** The side it is broken on. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty TWISTED = BigChainBlock.TWISTED;
    /** The sides it goes on to: only ever the one across from the break (the others stay false). */
    private static final Map<Direction, BooleanProperty> JOINED = PipeBlock.PROPERTY_BY_DIRECTION;
    private static final Map<BlockState, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    public BrokenBigChainBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(TWISTED, false);
        for (BooleanProperty joined : JOINED.values()) {
            state = state.setValue(joined, false);
        }
        registerDefaultState(state);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TWISTED);
        JOINED.values().forEach(builder::add);
    }

    /** The link at (x, y, z), given which sides have chain to join and which a solid block to hook into. */
    public static BlockState connect(BlockState state, int x, int y, int z, Predicate<Direction> chain, Predicate<Direction> solid) {
        Direction broken = state.getValue(FACING);
        state = state.setValue(TWISTED, ((x + y + z) & 1) == 1);
        for (Direction d : Direction.values()) {
            state = state.setValue(JOINED.get(d), d == broken.getOpposite() && (chain.test(d) || solid.test(d)));
        }
        return state;
    }

    private static BlockState connect(BlockState state, LevelAccessor level, BlockPos pos) {
        return connect(state, pos.getX(), pos.getY(), pos.getZ(),
                d -> BigChainBlock.joins(level.getBlockState(pos.relative(d)), d.getOpposite()),
                d -> level.getBlockState(pos.relative(d)).isFaceSturdy(level, pos.relative(d), d.getOpposite()));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connect(defaultBlockState().setValue(FACING, context.getClickedFace()), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return connect(state, level, pos);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState turned = state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        for (Direction d : Direction.values()) {
            turned = turned.setValue(JOINED.get(rotation.rotate(d)), state.getValue(JOINED.get(d)));
        }
        return turned;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState turned = state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        for (Direction d : Direction.values()) {
            turned = turned.setValue(JOINED.get(mirror.mirror(d)), state.getValue(JOINED.get(d)));
        }
        return turned;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.computeIfAbsent(state, s -> {
            Direction broken = s.getValue(FACING);
            boolean alone = JOINED.values().stream().noneMatch(s::getValue);
            return BigChainBlock.shape(d -> d == broken || s.getValue(JOINED.get(d)) || alone && d == broken.getOpposite());
        });
    }
}
