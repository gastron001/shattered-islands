package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.ModBlocks;
import com.example.shatteredislands.sunstone.Sunstone;
import com.example.shatteredislands.world.depths.DepthsShape.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A shape of DepthsShape as blocks ready to be placed: where each goes, from the shape's own middle,
 * and what it is. The ones something stands on or hangs from come before it.
 */
final class DepthsBlocks {
    private final long[] places;
    private final byte[] materials;
    private final BlockState[] states = new BlockState[Material.values().length];

    /** @param quarters quarter turns of the shape about its middle, clockwise seen from above */
    DepthsBlocks(Consumer<DepthsShape.Sink> shape, int quarters) {
        Map<Long, Material> blocks = new LinkedHashMap<>();
        shape.accept((x, y, z, material) -> {
            int rx = x, rz = z;
            for (int i = 0; i < quarters; i++) {
                int t = rx;
                rx = -rz;
                rz = t;
            }
            blocks.put(BlockPos.asLong(rx, y, rz), material);
        });
        places = new long[blocks.size()];
        materials = new byte[blocks.size()];
        int i = 0;
        // Fire last, on its bed.
        for (boolean fire : new boolean[] {false, true}) {
            for (Map.Entry<Long, Material> entry : blocks.entrySet()) {
                if ((entry.getValue() == Material.FIRE || entry.getValue() == Material.SMOKE) == fire) {
                    places[i] = entry.getKey();
                    materials[i++] = (byte) entry.getValue().ordinal();
                }
            }
        }
        for (Material material : Material.values()) {
            states[material.ordinal()] = state(material);
        }
    }

    int size() {
        return places.length;
    }

    BlockPos place(int i, BlockPos middle) {
        return middle.offset(BlockPos.getX(places[i]), BlockPos.getY(places[i]), BlockPos.getZ(places[i]));
    }

    BlockState state(int i) {
        return states[materials[i]];
    }

    private static BlockState state(Material material) {
        return switch (material) {
            case PAVING, BRICK, DECK -> Blocks.STONE_BRICKS.defaultBlockState();
            case PAVING_CRACKED, BRICK_CRACKED, DECK_CRACKED -> Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
            case TILES -> Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
            case GRAVEL -> Blocks.COBBLESTONE.defaultBlockState();
            case EARTH -> Blocks.COARSE_DIRT.defaultBlockState();
            case TUFF -> Blocks.TUFF.defaultBlockState();
            case SCORCHED -> Blocks.BLACKSTONE.defaultBlockState();
            case EMBLEM -> Sunstone.CHISELED_SUNSTONE.get().defaultBlockState();
            case INLAY -> Sunstone.SUNSTONE_BRICKS.get().defaultBlockState();
            case ROCK -> Blocks.DEEPSLATE.defaultBlockState();
            case ROCK_ROUGH -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            case ROCK_DARK -> Blocks.BLACKSTONE.defaultBlockState();
            case BASALT -> Blocks.SMOOTH_BASALT.defaultBlockState();
            case BRICK_MOSSY -> Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
            case DARK_BRICK -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case DARK_BRICK_CRACKED -> Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case DEEP_BRICK -> Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            case DEEP_BRICK_CRACKED -> Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
            // Burned wood, which fire leaves alone.
            case CHARRED -> Blocks.BLACK_TERRACOTTA.defaultBlockState();
            case CHARRED_X -> Blocks.BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
            case CHARRED_Z -> Blocks.BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
            case ASH -> Blocks.DEAD_FIRE_CORAL_BLOCK.defaultBlockState();
            case RUBBLE -> Blocks.COBBLESTONE.defaultBlockState();
            case RUBBLE_SLAB -> Blocks.COBBLESTONE_SLAB.defaultBlockState();
            case EMBERS -> Blocks.MAGMA_BLOCK.defaultBlockState();
            case FIRE_BED -> Blocks.NETHERRACK.defaultBlockState();
            case FIRE -> Blocks.FIRE.defaultBlockState();
            case SMOKE -> Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.SIGNAL_FIRE, true);
            case POST -> Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState();
            case GRASS -> Blocks.GRASS_BLOCK.defaultBlockState();
            case SOIL -> ModBlocks.SHATTERED_DIRT.get().defaultBlockState();
            case STONE -> ModBlocks.SHATTERED_STONE.get().defaultBlockState();
            case PILLAR -> Sunstone.SUNSTONE_PILLAR.get().defaultBlockState();
            case PARAPET -> Blocks.STONE_BRICK_WALL.defaultBlockState();
            case DECK_SLAB -> Blocks.STONE_BRICK_SLAB.defaultBlockState();
            case AIR -> Blocks.AIR.defaultBlockState();
        };
    }
}
