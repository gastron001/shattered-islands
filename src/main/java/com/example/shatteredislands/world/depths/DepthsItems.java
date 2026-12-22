package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What is brought back up from the Depths. */
public final class DepthsItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    /** The Relic Colossus' own core, taken out of its wreck (ColossusStorm). */
    public static final DeferredItem<Item> COLOSSUS_CORE = ITEMS.registerSimpleItem("colossus_core",
            new Item.Properties().stacksTo(16).rarity(Rarity.EPIC).fireResistant());

    private DepthsItems() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
