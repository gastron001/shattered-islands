package com.example.shatteredislands.landmarks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * One link of the great chains that bound the rift, each a block long and thick enough to hold a
 * sword falling out of the sky. A link is made of halves, one towards each side the chain goes on
 * to: a long half reaches into the next block and hooks through the link there, which is turned a
 * quarter round (twisted, by where it is, so neighbours always alternate). So chains join along
 * any axis, round corners and at branches, with a heavy ring where they turn. A link with no other
 * on one side ends there, closed (short), or hooked into a solid block it hangs from.
 * Models: tools/make_landmark_blocks.py.
 */
public class BigChainBlock extends Block {
    public static final MapCodec<BigChainBlock> CODEC = simpleCodec(BigChainBlock::new);

    public enum End implements StringRepresentable {
        NONE("none"), SHORT("short"), LONG("long");

        private final String name;

        End(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final BooleanProperty TWISTED = BooleanProperty.create("twisted");
    public static final Map<Direction, EnumProperty<End>> ENDS = new EnumMap<>(Direction.class);

    static {
        for (Direction direction : Direction.values()) {
            ENDS.put(direction, EnumProperty.create(direction.getName(), End.class));
        }
    }

    private static final Map<BlockState, VoxelShape> SHAPES = new ConcurrentHashMap<>();
    private static final VoxelShape MIDDLE = Block.box(4, 4, 4, 12, 12, 12);

    public BigChainBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(TWISTED, false);
        for (Direction direction : Direction.values()) {
            state = state.setValue(ENDS.get(direction), direction.getAxis() == Direction.Axis.Y ? End.SHORT : End.NONE);
        }
        registerDefaultState(state);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TWISTED);
        ENDS.values().forEach(builder::add);
    }

    /**
     * The link at (x, y, z), given which sides have chain (chain) and which have a solid block to
     * hook into (solid). With chain on one side only, the link runs on from it straight; with none,
     * along the axis it had (axis).
     */
    public static BlockState connect(BlockState state, int x, int y, int z, Direction.Axis axis,
                                     Predicate<Direction> chain, Predicate<Direction> solid) {
        state = state.setValue(TWISTED, ((x + y + z) & 1) == 1);
        int count = 0;
        Direction only = null;
        for (Direction direction : Direction.values()) {
            boolean joined = chain.test(direction);
            state = state.setValue(ENDS.get(direction), joined ? End.LONG : End.NONE);
            if (joined) {
                count++;
                only = direction;
            }
        }
        if (count == 0) {
            for (Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                Direction end = Direction.fromAxisAndDirection(axis, sign);
                state = state.setValue(ENDS.get(end), solid.test(end) ? End.LONG : End.SHORT);
            }
        } else if (count == 1) {
            // Hung from the side of something solid (along the axis it had, across the chain): hooked
            // into it round a corner. Otherwise on straight, closed or hooked into what is there.
            Direction hook = null;
            if (axis != only.getAxis()) {
                for (Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                    Direction side = Direction.fromAxisAndDirection(axis, sign);
                    if (hook == null && solid.test(side)) {
                        hook = side;
                    }
                }
            }
            if (hook != null) {
                state = state.setValue(ENDS.get(hook), End.LONG);
            } else {
                Direction end = only.getOpposite();
                state = state.setValue(ENDS.get(end), solid.test(end) ? End.LONG : End.SHORT);
            }
        }
        return state;
    }

    /** Whether a chain can join this block on this side of it: a link, or a broken one at its end across from the break. */
    public static boolean joins(BlockState state, Direction side) {
        return state.getBlock() instanceof BigChainBlock
                || state.getBlock() instanceof BrokenBigChainBlock && state.getValue(BrokenBigChainBlock.FACING).getOpposite() == side;
    }

    /** The axis a link lies along now (sideways first, so one hung from a wall remembers it), to keep. */
    public static Direction.Axis axisOf(BlockState state) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (state.getValue(ENDS.get(direction)) != End.NONE) {
                return direction.getAxis();
            }
        }
        for (Direction direction : Direction.values()) {
            if (state.getValue(ENDS.get(direction)) != End.NONE) {
                return direction.getAxis();
            }
        }
        return Direction.Axis.Y;
    }

    private BlockState connect(BlockState state, LevelAccessor level, BlockPos pos, Direction.Axis axis) {
        return connect(state, pos.getX(), pos.getY(), pos.getZ(), axis,
                d -> joins(level.getBlockState(pos.relative(d)), d.getOpposite()),
                d -> level.getBlockState(pos.relative(d)).isFaceSturdy(level, pos.relative(d), d.getOpposite()));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connect(defaultBlockState(), context.getLevel(), context.getClickedPos(), context.getClickedFace().getAxis());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return connect(state, level, pos, axisOf(state));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.computeIfAbsent(state, s -> shape(d -> s.getValue(ENDS.get(d)) != End.NONE));
    }

    /** The shape of a link with halves towards these sides. */
    static VoxelShape shape(Predicate<Direction> halves) {
        VoxelShape shape = MIDDLE;
        for (Direction d : Direction.values()) {
            if (!halves.test(d)) {
                continue;
            }
            double lo = 4, hi = 12;
            shape = Shapes.or(shape, switch (d) {
                case DOWN -> Block.box(lo, 0, lo, hi, 8, hi);
                case UP -> Block.box(lo, 8, lo, hi, 16, hi);
                case NORTH -> Block.box(lo, lo, 0, hi, hi, 8);
                case SOUTH -> Block.box(lo, lo, 8, hi, hi, 16);
                case WEST -> Block.box(0, lo, lo, 8, hi, hi);
                case EAST -> Block.box(8, lo, lo, 16, hi, hi);
            });
        }
        return shape;
    }
}
