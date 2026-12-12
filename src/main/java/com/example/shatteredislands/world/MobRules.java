package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Only the mod's own mobs (sky pig, sky cow, sky sheep) spawn naturally on the Shattered Islands.
 * The biomes list nothing else, and this also drops anything other mods add to them.
 * In the Depths under the fog (see depths/Descent) nothing does.
 * Spawn eggs, spawners and commands still work for any mob.
 */
public final class MobRules {
    private MobRules() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(MobRules::onPotentialSpawns);
    }

    private static void onPotentialSpawns(LevelEvent.PotentialSpawns event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(ShatteredIslands.DIMENSION)) {
            return;
        }
        boolean depths = com.example.shatteredislands.world.depths.Descent.inDepths(level, event.getPos().getY());
        for (var entry : java.util.List.copyOf(event.getSpawnerDataList())) {
            if (depths || !BuiltInRegistries.ENTITY_TYPE.getKey(entry.type).getNamespace().equals(ShatteredIslands.MOD_ID)) {
                event.removeSpawnerData(entry);
            }
        }
    }
}
