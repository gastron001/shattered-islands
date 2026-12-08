package com.example.shatteredislands.landmarks;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The blocks of the landmarks (see Landmarks): the rift's great chains, the man who died there,
 * the telescope from the laboratory's observatory, and the things left lying about (props).
 */
public final class LandmarkBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ShatteredIslands.MOD_ID);

    public static final DeferredBlock<BigChainBlock> BIG_CHAIN = BLOCKS.registerBlock("big_chain", BigChainBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(8, 9).requiresCorrectToolForDrops()
                    .sound(SoundType.CHAIN).noOcclusion());
    public static final DeferredBlock<BrokenBigChainBlock> BROKEN_BIG_CHAIN = BLOCKS.registerBlock("broken_big_chain",
            BrokenBigChainBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(8, 9)
                    .requiresCorrectToolForDrops().sound(SoundType.CHAIN).noOcclusion());
    public static final DeferredBlock<CorpseBlock> CORPSE = BLOCKS.registerBlock("corpse", CorpseBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(0.8f).sound(SoundType.BONE_BLOCK)
                    .noOcclusion());
    public static final DeferredBlock<TelescopeBlock> TELESCOPE = BLOCKS.registerBlock("telescope", TelescopeBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(1.5f).sound(SoundType.COPPER)
                    .noOcclusion());
    public static final DeferredBlock<PropBlock> PROP = BLOCKS.registerBlock("prop", PropBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).instabreak().noCollission().noOcclusion().noLootTable()
                    .sound(SoundType.WOOL).pushReaction(PushReaction.DESTROY));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PropBlockEntity>> PROP_ENTITY =
            BLOCK_ENTITIES.register("prop", () -> BlockEntityType.Builder.of(PropBlockEntity::new, PROP.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CorpseBlockEntity>> CORPSE_ENTITY =
            BLOCK_ENTITIES.register("corpse", () -> BlockEntityType.Builder.of(CorpseBlockEntity::new, CORPSE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TelescopeBlockEntity>> TELESCOPE_ENTITY =
            BLOCK_ENTITIES.register("telescope", () -> BlockEntityType.Builder.of(TelescopeBlockEntity::new, TELESCOPE.get()).build(null));

    static {
        ITEMS.registerSimpleBlockItem(BIG_CHAIN);
        ITEMS.registerSimpleBlockItem(BROKEN_BIG_CHAIN);
        ITEMS.registerSimpleBlockItem(CORPSE);
        ITEMS.registerSimpleBlockItem(TELESCOPE);
    }

    private LandmarkBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
    }
}
