package com.example.shatteredislands;

import com.example.shatteredislands.lore.Lore;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Advancements earned by the whole server at once, for things that happen only once in a world:
 * finding each of the four books (book_1 to book_4) and the first rift opening (rift_opened).
 * Whoever does it, every player gets the advancement: those online at once, the others when they
 * next join. Each has a single "granted" criterion that nothing else can trigger
 * (data/shatteredislands/advancement); which ones the server has earned is kept with the world.
 * A player whose tree has not reached one yet (the books wait for the Torn Note to be read) gets
 * it once it has (AdvancementOrder).
 */
public final class SharedAdvancements extends SavedData {
    private static final String CRITERION = "granted";
    private final Set<String> earned = new LinkedHashSet<>();

    private SharedAdvancements() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                for (String id : get(player.server).earned) {
                    award(player, id);
                }
            }
        });
    }

    private static SharedAdvancements get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(SharedAdvancements::new, SharedAdvancements::load), "shatteredislands_shared_advancements");
    }

    /** The whole server earns it (once): every player online now, and the rest when they join. */
    public static void grant(MinecraftServer server, String id) {
        SharedAdvancements shared = get(server);
        if (!shared.earned.add(id)) {
            return;
        }
        shared.setDirty();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            award(player, id);
        }
    }

    /** One of the four books was found by someone: book_N for the whole server. */
    public static void foundBook(MinecraftServer server, ItemStack stack) {
        for (int volume = 1; volume <= Lore.BOOKS.size(); volume++) {
            if (stack.is(Lore.BOOKS.get(volume - 1).get())) {
                grant(server, "book_" + volume);
            }
        }
    }

    private static void award(ServerPlayer player, String id) {
        AdvancementHolder holder = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, id));
        if (holder != null) {
            player.getAdvancements().award(holder, CRITERION);
        }
    }

    private static SharedAdvancements load(CompoundTag tag, HolderLookup.Provider registries) {
        SharedAdvancements shared = new SharedAdvancements();
        for (Tag id : tag.getList("earned", Tag.TAG_STRING)) {
            shared.earned.add(id.getAsString());
        }
        return shared;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (String id : earned) {
            list.add(StringTag.valueOf(id));
        }
        tag.put("earned", list);
        return tag;
    }
}
