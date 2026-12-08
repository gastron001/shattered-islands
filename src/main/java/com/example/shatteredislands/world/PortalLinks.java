package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Pairs each Shattered Islands portal with its own Nether portal. A portal is identified by
 * its bottom corner. The pairs are saved with the Nether.
 */
public class PortalLinks extends SavedData {
    /**
     * Added to the Nether X coordinate, so that Shattered Islands portals do not end up next to
     * overworld ones (vanilla would then connect overworld travellers to them).
     */
    private static final int NETHER_X_OFFSET = 100_000;

    /** Nether portal corner -> Shattered Islands portal corner. */
    private final Map<BlockPos, BlockPos> links = new HashMap<>();

    public static boolean handles(ServerLevel level, BlockPos pos) {
        if (level.dimension().equals(ShatteredIslands.DIMENSION)) {
            return true;
        }
        return level.dimension().equals(Level.NETHER) && get(level).links.containsKey(corner(level, pos));
    }

    @Nullable
    public static DimensionTransition destination(ServerLevel level, Entity entity, BlockPos pos) {
        Direction.Axis axis = level.getBlockState(pos)
                .getOptionalValue(NetherPortalBlock.AXIS).orElse(Direction.Axis.X);
        return level.dimension().equals(ShatteredIslands.DIMENSION)
                ? toNether(level, entity, corner(level, pos), axis)
                : toSky(level, entity, corner(level, pos), axis);
    }

    @Nullable
    private static DimensionTransition toNether(ServerLevel sky, Entity entity, BlockPos skyPortal,
                                                Direction.Axis axis) {
        ServerLevel nether = sky.getServer().getLevel(Level.NETHER);
        if (nether == null) {
            return null;
        }
        PortalLinks data = get(nether);

        BlockPos linked = data.links.entrySet().stream()
                .filter(e -> e.getValue().equals(skyPortal))
                .map(Map.Entry::getKey)
                .findFirst().orElse(null);
        if (linked != null && isPortal(nether, linked)) {
            return arrive(entity, nether, linked);
        }

        // First trip, or the Nether side was broken: build it.
        BlockPos target = linked;
        if (target == null) {
            double scale = DimensionType.getTeleportationScale(sky.dimensionType(), nether.dimensionType());
            target = nether.getWorldBorder().clampToBounds(
                    skyPortal.getX() * scale + NETHER_X_OFFSET, skyPortal.getY(), skyPortal.getZ() * scale);
        }
        BlockPos built = build(nether, target, axis);
        if (built == null) {
            return null;
        }
        if (linked != null) {
            data.links.remove(linked);
        }
        data.links.put(built, skyPortal);
        data.setDirty();
        return arrive(entity, nether, built);
    }

    @Nullable
    private static DimensionTransition toSky(ServerLevel nether, Entity entity, BlockPos netherPortal,
                                             Direction.Axis axis) {
        ServerLevel sky = nether.getServer().getLevel(ShatteredIslands.DIMENSION);
        if (sky == null) {
            return null;
        }
        PortalLinks data = get(nether);
        BlockPos origin = data.links.get(netherPortal);
        if (!isPortal(sky, origin)) {
            // The origin portal was broken: rebuild it in the same place.
            origin = build(sky, origin, axis);
            if (origin == null) {
                return null;
            }
            data.links.put(netherPortal, origin);
            data.setDirty();
        }
        return arrive(entity, sky, origin);
    }

    @Nullable
    private static BlockPos build(ServerLevel level, BlockPos near, Direction.Axis axis) {
        Optional<BlockUtil.FoundRectangle> portal = level.getPortalForcer().createPortal(near, axis);
        return portal.map(found -> corner(level, found.minCorner)).orElse(null);
    }

    private static boolean isPortal(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.NETHER_PORTAL);
    }

    /** The lowest block at the negative end of the portal containing {@code pos}. */
    private static BlockPos corner(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.NETHER_PORTAL)) {
            return pos.immutable();
        }
        Direction back = Direction.get(Direction.AxisDirection.NEGATIVE, state.getValue(NetherPortalBlock.AXIS));
        BlockPos.MutableBlockPos cursor = pos.mutable();
        while (isPortal(level, cursor.below())) {
            cursor.move(Direction.DOWN);
        }
        while (isPortal(level, cursor.relative(back))) {
            cursor.move(back);
        }
        return cursor.immutable();
    }

    /** Puts the entity at the bottom middle of the portal. */
    private static DimensionTransition arrive(Entity entity, ServerLevel level, BlockPos corner) {
        Direction.Axis axis = level.getBlockState(corner).getValue(NetherPortalBlock.AXIS);
        Direction forward = Direction.get(Direction.AxisDirection.POSITIVE, axis);
        int width = 1;
        while (isPortal(level, corner.relative(forward, width))) {
            width++;
        }
        double along = (width - 1) / 2.0;
        Vec3 position = Vec3.atBottomCenterOf(corner)
                .add(forward.getStepX() * along, 0, forward.getStepZ() * along);
        return new DimensionTransition(level, position, Vec3.ZERO, entity.getYRot(), entity.getXRot(),
                DimensionTransition.PLAY_PORTAL_SOUND.then(DimensionTransition.PLACE_PORTAL_TICKET));
    }

    private static PortalLinks get(ServerLevel nether) {
        return nether.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(PortalLinks::new, PortalLinks::load), "shatteredislands_portals");
    }

    private static PortalLinks load(CompoundTag tag, HolderLookup.Provider registries) {
        PortalLinks data = new PortalLinks();
        for (Tag element : tag.getList("links", Tag.TAG_COMPOUND)) {
            CompoundTag link = (CompoundTag) element;
            data.links.put(BlockPos.of(link.getLong("nether")), BlockPos.of(link.getLong("sky")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        links.forEach((netherPortal, skyPortal) -> {
            CompoundTag link = new CompoundTag();
            link.putLong("nether", netherPortal.asLong());
            link.putLong("sky", skyPortal.asLong());
            list.add(link);
        });
        tag.put("links", list);
        return tag;
    }
}
