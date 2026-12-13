package com.example.shatteredislands;

import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.entity.ShatteredCow;
import com.example.shatteredislands.entity.ShatteredPig;
import com.example.shatteredislands.entity.ShatteredSheep;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * Sky pig, sky cow and sky sheep: copies of the vanilla animals with their own IDs that never
 * take fall damage. They replace vanilla pigs, cows and sheep in the sky biomes.
 */
public final class ModEntities {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<ShatteredPig>> SHATTERED_PIG = ENTITIES.register("shattered_pig",
            () -> EntityType.Builder.of(ShatteredPig::new, MobCategory.CREATURE)
                    .sized(0.9F, 0.9F).passengerAttachments(0.86875F).clientTrackingRange(10).build("shattered_pig"));
    public static final DeferredHolder<EntityType<?>, EntityType<ShatteredCow>> SHATTERED_COW = ENTITIES.register("shattered_cow",
            () -> EntityType.Builder.of(ShatteredCow::new, MobCategory.CREATURE)
                    .sized(0.9F, 1.4F).eyeHeight(1.3F).passengerAttachments(1.36875F).clientTrackingRange(10)
                    .build("shattered_cow"));
    public static final DeferredHolder<EntityType<?>, EntityType<ShatteredSheep>> SHATTERED_SHEEP = ENTITIES.register("shattered_sheep",
            () -> EntityType.Builder.of(ShatteredSheep::new, MobCategory.CREATURE)
                    .sized(0.9F, 1.3F).eyeHeight(1.235F).passengerAttachments(1.2375F).clientTrackingRange(10)
                    .build("shattered_sheep"));

    /** The giant sword that falls out of a rift when it opens. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.example.shatteredislands.entity.RiftSword>> RIFT_SWORD =
            ENTITIES.register("rift_sword", () -> EntityType.Builder.<com.example.shatteredislands.entity.RiftSword>of(
                            com.example.shatteredislands.entity.RiftSword::new, MobCategory.MISC)
                    .sized(com.example.shatteredislands.entity.RiftSword.WIDTH, com.example.shatteredislands.entity.RiftSword.HEIGHT)
                    .fireImmune().clientTrackingRange(32).updateInterval(1).build("rift_sword"));

    /** A boss, see world/depths/ColossusFight. */
    public static final DeferredHolder<EntityType<?>, EntityType<RelicColossus>> RELIC_COLOSSUS = ENTITIES.register("relic_colossus",
            () -> EntityType.Builder.of(RelicColossus::new, MobCategory.MONSTER)
                    .sized(RelicColossus.WIDTH, RelicColossus.HEIGHT).eyeHeight(RelicColossus.EYE_HEIGHT).fireImmune()
                    .clientTrackingRange(32).build("relic_colossus"));

    // Spawn eggs, coloured like the vanilla ones.
    public static final DeferredItem<DeferredSpawnEggItem> SHATTERED_PIG_SPAWN_EGG = ITEMS.register("shattered_pig_spawn_egg",
            () -> new DeferredSpawnEggItem(SHATTERED_PIG, 0xF0A5A2, 0xDB635F, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> SHATTERED_COW_SPAWN_EGG = ITEMS.register("shattered_cow_spawn_egg",
            () -> new DeferredSpawnEggItem(SHATTERED_COW, 0x443626, 0xA1A1A1, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> SHATTERED_SHEEP_SPAWN_EGG = ITEMS.register("shattered_sheep_spawn_egg",
            () -> new DeferredSpawnEggItem(SHATTERED_SHEEP, 0xE7E7E7, 0xFFB5B5, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> RELIC_COLOSSUS_SPAWN_EGG = ITEMS.register("relic_colossus_spawn_egg",
            () -> new DeferredSpawnEggItem(RELIC_COLOSSUS, 0x3F464F, 0xFF7A1E, new Item.Properties()));

    private ModEntities() {}

    static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(ModEntities::attributes);
        modBus.addListener(ModEntities::spawnPlacements);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(SHATTERED_PIG.get(), Pig.createAttributes().build());
        event.put(SHATTERED_COW.get(), Cow.createAttributes().build());
        event.put(SHATTERED_SHEEP.get(), Sheep.createAttributes().build());
        event.put(RELIC_COLOSSUS.get(), RelicColossus.attributes().build());
    }

    /** Same rules as the vanilla animals: on ground the animal-spawnable tag covers, in enough light. */
    private static void spawnPlacements(RegisterSpawnPlacementsEvent event) {
        for (EntityType<? extends Animal> type : List.of(SHATTERED_PIG.get(), SHATTERED_COW.get(), SHATTERED_SHEEP.get())) {
            event.register(type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    Animal::checkAnimalSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        }
    }
}
