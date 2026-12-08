package com.example.shatteredislands.sunstone;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.world.MagicAnchorBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * Sunstone: a warm amber rock found in veins in the Shattered Islands and around the rift sword's
 * crater, only for building. It comes in a few shapes, made from it in a stonecutter (or by
 * crafting): polished, bricks, brick stairs, tiles, chiseled, a pillar and a glowing focus.
 * Bridges of it join islands to their fragments (see Bridges). Textures:
 * tools/make_sunstone_textures.py.
 *
 * <p>Replaces the earlier "sunstone ore", which becomes plain sunstone in old worlds.
 */
public final class Sunstone {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    private static final BlockBehaviour.Properties ROCK =
            BlockBehaviour.Properties.ofFullCopy(Blocks.STONE).mapColor(MapColor.COLOR_ORANGE);
    private static final BlockBehaviour.Properties CUT =
            BlockBehaviour.Properties.ofFullCopy(Blocks.POLISHED_GRANITE).mapColor(MapColor.COLOR_ORANGE);

    public static final DeferredBlock<Block> SUNSTONE = BLOCKS.registerSimpleBlock("sunstone", ROCK);
    public static final DeferredBlock<Block> POLISHED_SUNSTONE = BLOCKS.registerSimpleBlock("polished_sunstone", CUT);
    public static final DeferredBlock<Block> SUNSTONE_BRICKS = BLOCKS.registerSimpleBlock("sunstone_bricks", CUT);
    public static final DeferredBlock<Block> SUNSTONE_TILES = BLOCKS.registerSimpleBlock("sunstone_tiles", CUT);
    public static final DeferredBlock<Block> CHISELED_SUNSTONE = BLOCKS.registerSimpleBlock("chiseled_sunstone", CUT);
    public static final DeferredBlock<RotatedPillarBlock> SUNSTONE_PILLAR =
            BLOCKS.registerBlock("sunstone_pillar", RotatedPillarBlock::new, CUT);

    public static final DeferredBlock<StairBlock> SUNSTONE_BRICK_STAIRS = BLOCKS.registerBlock("sunstone_brick_stairs",
            properties -> new StairBlock(SUNSTONE_BRICKS.get().defaultBlockState(), properties), CUT);

    /** Glows; at the ends of magic links between islands and their fragments (see Bridges). */
    public static final DeferredBlock<SunstoneFocusBlock> SUNSTONE_FOCUS = BLOCKS.registerBlock("sunstone_focus",
            SunstoneFocusBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.POLISHED_GRANITE)
                    .mapColor(MapColor.GOLD).lightLevel(state -> 12));

    /** The invisible end of a magic link, inside the rock at the bottom of an island (see Bridges). No item. */
    public static final DeferredBlock<MagicAnchorBlock> MAGIC_ANCHOR = BLOCKS.registerBlock("magic_anchor",
            MagicAnchorBlock::new, BlockBehaviour.Properties.of().noCollission().noOcclusion().noLootTable()
                    .instabreak().isValidSpawn(Blocks::never).pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY));

    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, ShatteredIslands.MOD_ID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SunstoneFocusBlockEntity>> SUNSTONE_FOCUS_ENTITY =
            BLOCK_ENTITIES.register("sunstone_focus", () -> BlockEntityType.Builder.of(SunstoneFocusBlockEntity::new,
                    SUNSTONE_FOCUS.get(), MAGIC_ANCHOR.get()).build(null));

    /** In this order in the creative tab. */
    public static final List<DeferredBlock<?>> ALL = List.of(SUNSTONE, POLISHED_SUNSTONE, SUNSTONE_BRICKS,
            SUNSTONE_BRICK_STAIRS, SUNSTONE_TILES, CHISELED_SUNSTONE, SUNSTONE_PILLAR, SUNSTONE_FOCUS);

    static {
        for (DeferredBlock<?> block : ALL) {
            ITEMS.registerSimpleBlockItem(block);
        }
        // Old worlds: sunstone ore turns into sunstone.
        ResourceLocation oldOre = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "sunstone_ore");
        BLOCKS.addAlias(oldOre, SUNSTONE.getId());
        ITEMS.addAlias(oldOre, SUNSTONE.getId());
    }

    private Sunstone() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
    }
}
