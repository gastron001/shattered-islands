package com.example.shatteredislands.solarium;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.sunstone.LiquidSunstone;
import com.example.shatteredislands.sunstone.SunstonePedestalBlock;
import com.example.shatteredislands.sunstone.SunstonePedestalBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * How smelted solarium gets its power back. Blasting raw solarium (or its ore; a blast furnace only,
 * there is no furnace recipe) only gives a Dull
 * Solarium Ingot (Solarium#DULL_SOLARIUM_INGOT): the fire drives the stored sunlight out. One of two
 * ways refills it, never both:
 * <ul>
 *   <li>without Create: left on a Sunstone Pedestal under open sky, it charges through the day
 *       ({@link SunstonePedestalBlockEntity});</li>
 *   <li>with Create: a sequenced assembly like the sturdy sheet's: filled by a spout with Liquid
 *       Sunstone (sunstone powder mixed into water), then pressed twice ({@link LiquidSunstone},
 *       which only exists then). A pedestal then charges nothing, but is still made: the Soaring
 *       rite needs it (see SoaringRite).</li>
 * </ul>
 * The Research Log (the first of the books, see Lore) describes whichever of the two is in use.
 */
public final class Refining {
    public static final boolean CREATE = ModList.get().isLoaded("create");

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ShatteredIslands.MOD_ID);

    public static final DeferredBlock<SunstonePedestalBlock> SUNSTONE_PEDESTAL = BLOCKS.registerBlock("sunstone_pedestal",
            SunstonePedestalBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.POLISHED_GRANITE)
                    .mapColor(MapColor.COLOR_ORANGE).noOcclusion());
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SunstonePedestalBlockEntity>> SUNSTONE_PEDESTAL_ENTITY =
            BLOCK_ENTITIES.register("sunstone_pedestal", () -> BlockEntityType.Builder.of(SunstonePedestalBlockEntity::new,
                    SUNSTONE_PEDESTAL.get()).build(null));

    static {
        ITEMS.registerSimpleBlockItem(SUNSTONE_PEDESTAL);
    }

    private Refining() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        if (CREATE) {
            LiquidSunstone.register(modBus);
        }
    }
}
