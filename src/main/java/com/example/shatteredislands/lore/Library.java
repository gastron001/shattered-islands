package com.example.shatteredislands.lore;

import com.example.shatteredislands.ShatteredIslands;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The server's shared library: once anyone has had a book (or the Torn Note) in their inventory,
 * every player can open it from theirs (the book button there, client/LibraryScreen), and reading
 * it so counts as reading it in hand (Discovery). Kept with the world; volume 0 is the note.
 *
 * <p>The books and the note are written in a tongue nobody on the server can read, until someone has the
 * note and opens it: a spell on it works while anyone keeps it open (it waits, not starting over, while
 * nobody does), and over {@link #SPELL_TICKS} makes the writing understandable for everyone (client/LoreBookScreen shows it line by line). Until it is done no
 * page teaches anything.
 */
public final class Library extends SavedData {
    private static final String NAME = ShatteredIslands.MOD_ID + "_library";
    /**
     * The note's spell, in ticks of the note being open: first nothing can be seen to happen (WAIT_TICKS), then
     * the writing turns (TURN_TICKS); SPELL_TICKS is both.
     */
    public static final int WAIT_TICKS = 5 * 20, TURN_TICKS = 10 * 20, SPELL_TICKS = WAIT_TICKS + TURN_TICKS;
    /** How far into it those with the note open are told that something is strange about it. */
    private static final int HINT_TICKS = 20;
    private static final String SPELL_TAG = "note_spell", OLD_SPELL_TAG = "spell";
    private final TreeSet<Integer> volumes = new TreeSet<>();
    /** Those that someone in this world has read to the end (Discovery#bookDone). */
    private final TreeSet<Integer> finished = new TreeSet<>();
    /** How long the spell has worked, up to {@link #SPELL_TICKS}. */
    private int spell;
    /** Who has the note open now, while the spell is not done (not saved). */
    private final Set<UUID> readers = new HashSet<>();

    private Library() {}

    private static Library load(CompoundTag tag, HolderLookup.Provider registries) {
        Library library = new Library();
        for (int volume : tag.getIntArray("volumes")) {
            library.volumes.add(volume);
        }
        for (int volume : tag.getIntArray("finished")) {
            library.finished.add(volume);
        }
        // Earlier versions: a shorter spell (done at 100 ticks), or none kept: then, if the note was found, it is done.
        library.spell = tag.contains(SPELL_TAG) ? tag.getInt(SPELL_TAG)
                : tag.contains(OLD_SPELL_TAG) ? (tag.getInt(OLD_SPELL_TAG) >= 100 ? SPELL_TICKS : 0)
                : library.volumes.contains(Lore.NOTE_VOLUME) ? SPELL_TICKS : 0;
        return library;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putIntArray("volumes", new ArrayList<>(volumes));
        tag.putIntArray("finished", new ArrayList<>(finished));
        tag.putInt(SPELL_TAG, spell);
        return tag;
    }

    private static Library of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Library::new, Library::load, null), NAME);
    }

    /** Whether anyone on this server has found this volume. */
    public static boolean has(MinecraftServer server, int volume) {
        return of(server).volumes.contains(volume);
    }

    /** Someone has read this volume to its end. */
    static void finish(MinecraftServer server, int volume) {
        Library library = of(server);
        if (library.finished.add(volume)) {
            library.setDirty();
        }
    }

    /** How many of the books (Lore#BOOKS: not the legend, and the note goes without saying) someone in this world has read to the end. */
    public static int finished(MinecraftServer server) {
        return of(server).finished.size();
    }

    /** Whether the books can be read on this server by now. */
    public static boolean understood(MinecraftServer server) {
        return of(server).spell >= SPELL_TICKS;
    }

    /** A player opened or closed the note: the spell works while anyone has it open. */
    public static void noteOpen(ServerPlayer player, boolean open) {
        Library library = of(player.server);
        boolean mayOpen = player.getMainHandItem().is(Lore.NOTE.get()) || player.getOffhandItem().is(Lore.NOTE.get())
                || library.volumes.contains(Lore.NOTE_VOLUME);
        boolean before = library.working();
        if (open && mayOpen) {
            library.readers.add(player.getUUID());
        } else {
            library.readers.remove(player.getUUID());
        }
        if (library.working() != before) {
            PacketDistributor.sendToAllPlayers(payload(player.server));
        }
    }

    private boolean working() {
        return spell < SPELL_TICKS && !readers.isEmpty();
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            Library library = of(event.getServer());
            if (library.working()) {
                library.spell++;
                library.setDirty();
                if (library.spell == HINT_TICKS) {
                    for (UUID id : library.readers) {
                        ServerPlayer reader = event.getServer().getPlayerList().getPlayer(id);
                        if (reader != null) {
                            PacketDistributor.sendToPlayer(reader, new Discovery.LearnedPayload(
                                    Component.translatable("shatteredislands.note.strange").withStyle(ChatFormatting.LIGHT_PURPLE)));
                        }
                    }
                }
                if (library.spell >= SPELL_TICKS) {
                    library.readers.clear();
                    PacketDistributor.sendToAllPlayers(payload(event.getServer()));
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                noteOpen(player, false);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 7) {
                look(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                PacketDistributor.sendToPlayer(player, payload(player.server));
            }
        });
    }

    /** Any book in the player's inventory goes into the library (and everyone is told). */
    private static void look(ServerPlayer player) {
        Library library = of(player.server);
        boolean added = false;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() instanceof LoreBookItem book && library.volumes.add(book.volume())) {
                added = true;
            }
        }
        if (added) {
            library.setDirty();
            PacketDistributor.sendToAllPlayers(payload(player.server));
        }
    }

    private static Payload payload(MinecraftServer server) {
        Library library = of(server);
        return new Payload(new ArrayList<>(library.volumes), library.spell, library.working());
    }

    /** The volumes in the library, how long the note's spell has worked, and whether it is working now, to every client. */
    public record Payload(List<Integer> volumes, int spell, boolean working) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "library"));
        public static final StreamCodec<ByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Payload::volumes, ByteBufCodecs.VAR_INT, Payload::spell,
                ByteBufCodecs.BOOL, Payload::working, Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the player has opened (or closed) the note. */
    public record NotePayload(boolean open) implements CustomPacketPayload {
        public static final Type<NotePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "note_open"));
        public static final StreamCodec<ByteBuf, NotePayload> STREAM_CODEC = ByteBufCodecs.BOOL.map(NotePayload::new, NotePayload::open);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
