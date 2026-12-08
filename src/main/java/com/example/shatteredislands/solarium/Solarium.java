package com.example.shatteredislands.solarium;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.sunstone.LiquidSunstone;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.SimpleTier;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Solarium, the metal the rift sword brings down: its ore lines the sword's crater (see
 * entity/RiftSword) and is also found, very rarely, in the Shattered Islands' rock, next to the
 * more common sunstone (see Sunstone), which is only for building.
 * Raw solarium (and its ore) blasts only into dull ingots, in a blast furnace alone (no furnace recipe), which must be charged with sunlight again to become
 * solarium ingots (see Refining); those make nuggets, blocks, an unbreakable sword and an
 * unbreakable multitool (pickaxe, axe, shovel and hoe in one) that strike softer than diamond. Textures: tools/make_solarium_textures.py.
 */
public final class Solarium {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    public static final DeferredBlock<DropExperienceBlock> SOLARIUM_ORE = BLOCKS.registerBlock("solarium_ore",
            properties -> new DropExperienceBlock(UniformInt.of(3, 7), properties),
            BlockBehaviour.Properties.ofFullCopy(Blocks.DIAMOND_ORE).mapColor(MapColor.GOLD));
    public static final DeferredBlock<Block> SOLARIUM_BLOCK = BLOCKS.registerBlock("solarium_block",
            Block::new, BlockBehaviour.Properties.ofFullCopy(Blocks.GOLD_BLOCK).strength(5, 6).lightLevel(state -> 6));

    public static final DeferredItem<Item> RAW_SOLARIUM = ITEMS.registerSimpleItem("raw_solarium");
    /** What smelting gives: solarium with its sunlight burnt out, to be charged again (see Refining). */
    public static final DeferredItem<Item> DULL_SOLARIUM_INGOT = ITEMS.register("dull_solarium_ingot",
            () -> new Item(new Item.Properties()) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                                            java.util.List<net.minecraft.network.chat.Component> tooltip,
                                            net.minecraft.world.item.TooltipFlag flag) {
                    tooltip.add(net.minecraft.network.chat.Component.translatable("item.shatteredislands.dull_solarium_ingot.tooltip")
                            .withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            });
    public static final DeferredItem<Item> SOLARIUM_INGOT = ITEMS.registerSimpleItem("solarium_ingot");
    public static final DeferredItem<Item> SOLARIUM_NUGGET = ITEMS.registerSimpleItem("solarium_nugget");
    /** The multitool's three heads, made apart and put together on a handle (taught by book 3, see Discovery). */
    public static final DeferredItem<Item> SOLARIUM_PICKAXE_HEAD = ITEMS.registerSimpleItem("solarium_pickaxe_head");
    public static final DeferredItem<Item> SOLARIUM_AXE_HEAD = ITEMS.registerSimpleItem("solarium_axe_head");
    public static final DeferredItem<Item> SOLARIUM_SHOVEL_HEAD = ITEMS.registerSimpleItem("solarium_shovel_head");

    /**
     * Woken solarium: mines as fast and as much as diamond but strikes softer (attack bonus 2.5 to
     * diamond's 3); enchants nearly like gold. Its tools never break (see {@link #unbreakable}), so
     * the use count here only matters to enchantments that read it.
     */
    public static final Tier TIER = new SimpleTier(BlockTags.INCORRECT_FOR_DIAMOND_TOOL,
            2400, 8.0f, 2.5f, 20, () -> Ingredient.of(SOLARIUM_INGOT.get()));

    /** Woken solarium never wears: its sword and multitool are unbreakable. */
    private static Item.Properties unbreakable() {
        return new Item.Properties().component(DataComponents.UNBREAKABLE, new Unbreakable(true));
    }

    public static final TagKey<Block> MINEABLE_MULTITOOL = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "mineable/multitool"));

    public static final DeferredItem<SolariumSwordItem> SOLARIUM_SWORD = ITEMS.register("solarium_sword",
            () -> new SolariumSwordItem(TIER, unbreakable().attributes(SwordItem.createAttributes(TIER, 3, -2.4f))));
    /** Pickaxe, axe, shovel and hoe in one (see SolariumMultitoolItem). */
    public static final DeferredItem<SolariumMultitoolItem> SOLARIUM_MULTITOOL = ITEMS.register("solarium_multitool",
            () -> new SolariumMultitoolItem(TIER, MINEABLE_MULTITOOL,
                    unbreakable().attributes(DiggerItem.createAttributes(TIER, 1.5f, -2.8f))));

    static {
        ITEMS.registerSimpleBlockItem(SOLARIUM_ORE);
        ITEMS.registerSimpleBlockItem(SOLARIUM_BLOCK);
        // The four solarium tools of old worlds became the multitool.
        for (String old : new String[]{"solarium_pickaxe", "solarium_axe", "solarium_shovel", "solarium_hoe"}) {
            ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, old), SOLARIUM_MULTITOOL.getId());
        }
    }

    private Solarium() {}

    /** True for the solarium items (ore, raw, dull ingot, ingot, nugget, block, sword, multitool). */
    /** The multitool and its three heads: crafted only once book 3 has taught them (see Discovery). */
    public static boolean isMultitoolPart(net.minecraft.world.item.Item item) {
        return item == SOLARIUM_MULTITOOL.get() || item == SOLARIUM_PICKAXE_HEAD.get() || item == SOLARIUM_AXE_HEAD.get()
                || item == SOLARIUM_SHOVEL_HEAD.get();
    }

    public static boolean isSolarium(net.minecraft.world.item.Item item) {
        return item == SOLARIUM_ORE.get().asItem() || item == RAW_SOLARIUM.get() || item == DULL_SOLARIUM_INGOT.get()
                || item == SOLARIUM_INGOT.get()
                || item == SOLARIUM_NUGGET.get() || item == SOLARIUM_BLOCK.get().asItem() || item == SOLARIUM_SWORD.get()
                || isMultitoolPart(item)
                || Refining.CREATE && item == LiquidSunstone.WAKING_INGOT.get();
    }

    private static final net.neoforged.neoforge.registries.DeferredRegister.DataComponents COMPONENTS =
            net.neoforged.neoforge.registries.DeferredRegister.createDataComponents(
                    net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE, com.example.shatteredislands.ShatteredIslands.MOD_ID);
    /** How wide a square the multitool works (see SolariumMultitoolItem#SIZES); missing means 1. */
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<Integer>> DIG_AREA = COMPONENTS.registerComponentType("dig_area",
            builder -> builder.persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        SolariumMultitoolItem.register();
    }
}
