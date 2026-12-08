package com.example.shatteredislands;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;

/**
 * The mod's advancements are earned in tree order: one is not earned before the one it hangs under
 * (mixin/PlayerAdvancementsMixin). What a player does too early is not lost, though: it is kept
 * with them (through deaths too) and counts the moment the advancement above is earned, so
 * nothing has to be done twice (entering the islands before any rift opened, crafting the wings
 * before reading the note, and so on).
 */
public final class AdvancementOrder {
    private static final String PENDING_TAG = "shatteredislands_pending_advancements";

    private AdvancementOrder() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((AdvancementEvent.AdvancementEarnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                release(player);
            }
        });
    }

    /** Whether this advancement may be earned now: it is not the mod's, or the one above it is done. */
    public static boolean ready(ServerPlayer player, AdvancementHolder advancement) {
        if (!advancement.id().getNamespace().equals(ShatteredIslands.MOD_ID) || advancement.value().parent().isEmpty()) {
            return true;
        }
        AdvancementHolder parent = player.server.getAdvancements().get(advancement.value().parent().get());
        return parent == null || player.getAdvancements().getOrStartProgress(parent).isDone();
    }

    /** A criterion met too early: kept until the advancement above is earned. */
    public static void hold(ServerPlayer player, AdvancementHolder advancement, String criterion) {
        ListTag pending = pending(player);
        StringTag entry = StringTag.valueOf(advancement.id() + " " + criterion);
        if (!pending.contains(entry)) {
            pending.add(entry);
            persisted(player).put(PENDING_TAG, pending);
        }
    }

    /** Something was earned: whatever was waiting on it counts now (and what waited on that, in turn). */
    private static void release(ServerPlayer player) {
        ListTag pending = pending(player);
        for (int i = 0; i < pending.size(); i++) {
            String[] entry = pending.getString(i).split(" ", 2);
            ResourceLocation id = ResourceLocation.tryParse(entry[0]);
            AdvancementHolder advancement = id == null ? null : player.server.getAdvancements().get(id);
            if (advancement == null || entry.length < 2) {
                pending.remove(i--);
                persisted(player).put(PENDING_TAG, pending);
            } else if (ready(player, advancement)) {
                pending.remove(i--);
                persisted(player).put(PENDING_TAG, pending);
                player.getAdvancements().award(advancement, entry[1]);  // may release more, through this event again
                pending = pending(player);
                i = -1;  // the list may have changed underneath: start over
            }
        }
    }

    private static ListTag pending(Player player) {
        return persisted(player).getList(PENDING_TAG, Tag.TAG_STRING);
    }

    /** Player data that NeoForge carries over when the player respawns. */
    private static CompoundTag persisted(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) {
            data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        }
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }
}
