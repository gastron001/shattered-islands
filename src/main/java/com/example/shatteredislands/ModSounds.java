package com.example.shatteredislands;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Rift sounds and the wind. Each event picks one of its clips at random (assets/shatteredislands/sounds.json); the
 * clips are cut from longer recordings by tools/cut_rift_sounds.py.
 */
public final class ModSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ShatteredIslands.MOD_ID);

    /** Fine crackling, four variants. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFT_CRACKLE = sound("rift.crackle");
    /** Heavier crackling with a low rumble, three variants. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFT_CRACKLE_BASS = sound("rift.crackle_bass");
    /** A single electric burst, five variants. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFT_STATIC = sound("rift.static");
    /** A warbling signal, two variants. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFT_SIGNAL = sound("rift.signal");
    /** The rift breaking open. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFT_SHATTER = sound("rift.shatter");
    /** Low drone around the central rift, about 8 seconds, two variants. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFT_HUM = sound("rift.hum");
    /** The Shattered Islands' wind, a 24-second loop (tools/make_wind_sound.py), see client/WindSound. */
    public static final DeferredHolder<SoundEvent, SoundEvent> WIND = sound("ambient.wind");
    /** Metal grinding from the colossus' place, now and then, three variants (client/world/ArenaGrind). */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_GRIND = sound("ambient.arena_grind");
    /** The colossus out of its cave, roaring like a machine: the arena clips pitched down and layered (see sound_sources). */
    public static final DeferredHolder<SoundEvent, SoundEvent> COLOSSUS_ROAR = sound("colossus.roar");

    private ModSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, name)));
    }

    static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
