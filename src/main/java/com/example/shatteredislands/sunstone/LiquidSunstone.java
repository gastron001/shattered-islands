package com.example.shatteredislands.sunstone;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Only with Create installed (see Refining): Sunstone Powder, milled from sunstone, and Liquid
 * Sunstone, one powder stirred into a bucket of water in a mixer (one part to twenty). A Dull
 * Solarium Ingot is woken by sequenced assembly, like Create's sturdy sheet: filled with 250 mB of
 * it by a spout, then pressed twice, passing through as a Waking Solarium Ingot. Recipes:
 * data/shatteredislands/recipe/create/. Nothing here is registered without Create, so touch these
 * fields only when {@link Refining#CREATE}.
 */
public final class LiquidSunstone {
    private static final DeferredRegister<FluidType> FLUID_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, ShatteredIslands.MOD_ID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    public static final DeferredItem<Item> SUNSTONE_POWDER = ITEMS.registerSimpleItem("sunstone_powder");
    /** A dull ingot part way through being woken on the belt (the sequenced assembly's transitional item). */
    public static final DeferredItem<Item> WAKING_INGOT = ITEMS.registerSimpleItem("waking_solarium_ingot",
            new Item.Properties().stacksTo(1));

    public static final DeferredHolder<FluidType, FluidType> TYPE = FLUID_TYPES.register("liquid_sunstone",
            () -> new FluidType(FluidType.Properties.create()
                    .descriptionId("fluid_type.shatteredislands.liquid_sunstone")
                    .lightLevel(8).density(1200).viscosity(1500)
                    .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL)
                    .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY)));

    public static final DeferredHolder<Fluid, FlowingFluid> SOURCE = FLUIDS.register("liquid_sunstone",
            () -> new BaseFlowingFluid.Source(properties()));
    public static final DeferredHolder<Fluid, FlowingFluid> FLOWING = FLUIDS.register("flowing_liquid_sunstone",
            () -> new BaseFlowingFluid.Flowing(properties()));

    public static final DeferredBlock<LiquidBlock> BLOCK = BLOCKS.registerBlock("liquid_sunstone",
            properties -> new LiquidBlock(SOURCE.get(), properties),
            BlockBehaviour.Properties.ofFullCopy(Blocks.WATER).mapColor(MapColor.GOLD).lightLevel(state -> 8));
    public static final DeferredItem<BucketItem> BUCKET = ITEMS.register("liquid_sunstone_bucket",
            () -> new BucketItem(SOURCE.get(), new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));

    private LiquidSunstone() {}

    private static BaseFlowingFluid.Properties properties() {
        return new BaseFlowingFluid.Properties(TYPE, SOURCE, FLOWING).bucket(BUCKET).block(BLOCK)
                .slopeFindDistance(3).levelDecreasePerBlock(2).tickRate(15);
    }

    public static void register(IEventBus modBus) {
        FLUID_TYPES.register(modBus);
        FLUIDS.register(modBus);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
    }
}
