package com.example.shatteredislands;

import com.example.shatteredislands.world.CloudBlock;
import com.example.shatteredislands.world.CrackedBlock;
import com.example.shatteredislands.world.ShatteredPlantBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.fml.ModList;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The island blocks of the mod's own: the cracked rock and soil, clouds, and warped grass. The
 * islands are otherwise vanilla blocks. Change their behaviour here.
 */
public final class ModBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    // Cracked rock and soil, where the world broke (see CrackedBlock): the vanilla block, cracked.
    // Whole ones are the vanilla blocks themselves. No items of their own: they drop the vanilla ones.
    public static final DeferredBlock<CrackedBlock> SHATTERED_STONE = BLOCKS.registerBlock("shattered_stone",
            properties -> new CrackedBlock(properties, () -> Blocks.STONE), BlockBehaviour.Properties.ofFullCopy(Blocks.STONE));
    public static final DeferredBlock<CrackedBlock> SHATTERED_DIRT = BLOCKS.registerBlock("shattered_dirt",
            properties -> new CrackedBlock(properties, () -> Blocks.DIRT), BlockBehaviour.Properties.ofFullCopy(Blocks.DIRT));
    public static final DeferredBlock<CrackedBlock> SHATTERED_COBBLESTONE = BLOCKS.registerBlock("shattered_cobblestone",
            properties -> new CrackedBlock(properties, () -> Blocks.COBBLESTONE), BlockBehaviour.Properties.ofFullCopy(Blocks.COBBLESTONE));
    public static final DeferredBlock<CrackedBlock> SHATTERED_ANDESITE = BLOCKS.registerBlock("shattered_andesite",
            properties -> new CrackedBlock(properties, () -> Blocks.ANDESITE), BlockBehaviour.Properties.ofFullCopy(Blocks.ANDESITE));

    /** With Sable installed, clouds also hold up physics structures that settle on them gently. */
    public static final DeferredBlock<CloudBlock> CLOUD = BLOCKS.registerBlock("cloud",
            properties -> ModList.get().isLoaded("sable") ? SableCompat.cloud(properties) : new CloudBlock(properties),
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .strength(0.2f)
                    .sound(SoundType.WOOL)
                    .noCollission()
                    .noOcclusion()
                    .isValidSpawn(Blocks::never)
                    .isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> false));

    /** The islands' own plant: short grass, in the colours of warped roots. */
    public static final DeferredBlock<ShatteredPlantBlock> SHATTERED_WARPED_GRASS = BLOCKS.registerBlock("shattered_warped_grass",
            ShatteredPlantBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.SHORT_GRASS));

    /** In this order in the mod's creative tab (see ModTab). */
    public static final List<DeferredBlock<?>> ALL = List.of(CLOUD, SHATTERED_WARPED_GRASS);

    static {
        for (DeferredBlock<?> block : ALL) {
            ITEMS.registerSimpleBlockItem(block);
        }
    }

    private ModBlocks() {}

    /** Kept in its own class so Sable's classes are only touched when Sable is installed. */
    private static final class SableCompat {
        static CloudBlock cloud(BlockBehaviour.Properties properties) {
            return new com.example.shatteredislands.compat.SableCloudBlock(properties);
        }
    }

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
    }
}
