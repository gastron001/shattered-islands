package com.example.shatteredislands.world;

import com.example.shatteredislands.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/**
 * A vanilla rock or soil block, cracked: the world broke apart at the islands' edges, and all about
 * the rift, and the generator puts these there (see IslandChunkGenerator); everywhere else the
 * islands are the vanilla blocks themselves. It looks just like its vanilla block (no cracks are
 * drawn on it; tools/make_cracked_blocks.py), and is that block in every other way: it drops it
 * (loot tables), and picking it gives it.
 */
public class CrackedBlock extends Block {
    private final Supplier<Block> whole;

    public CrackedBlock(Properties properties, Supplier<Block> whole) {
        super(properties);
        this.whole = whole;
    }

    /** The vanilla block this is a cracked one of. */
    public Block whole() {
        return whole.get();
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(whole.get());
    }

    /** The vanilla block, or its cracked one if there is one and it should be cracked. */
    public static BlockState state(Block block, boolean cracked) {
        if (cracked) {
            if (block == Blocks.STONE) {
                return ModBlocks.SHATTERED_STONE.get().defaultBlockState();
            } else if (block == Blocks.DIRT) {
                return ModBlocks.SHATTERED_DIRT.get().defaultBlockState();
            } else if (block == Blocks.COBBLESTONE) {
                return ModBlocks.SHATTERED_COBBLESTONE.get().defaultBlockState();
            } else if (block == Blocks.ANDESITE) {
                return ModBlocks.SHATTERED_ANDESITE.get().defaultBlockState();
            }
        }
        return block.defaultBlockState();
    }
}
