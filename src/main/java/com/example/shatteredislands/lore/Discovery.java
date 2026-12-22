package com.example.shatteredislands.lore;

import com.example.shatteredislands.ModTab;
import com.example.shatteredislands.SharedAdvancements;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.wings.Wings;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * What each player has discovered, kept with the player (through deaths too) and told to their
 * game, which shows things only once found (see ModTab, JEI and EMI):
 * <ul>
 *   <li>{@link #VISITED}: been to the Shattered Islands (the mod's tab and items show).</li>
 *   <li>{@link #SOLARIUM}: mined solarium ore, or earned the solarium advancement (solarium items
 *       and recipes show in JEI and EMI).</li>
 *   <li>{@link #WINGS}: read the wings page of the Research Log long enough (the wings'
 *       recipe can be crafted and shows).</li>
 *   <li>{@link #STRUT}, {@link #HEART}: made a Solarium Strut, a Sunheart, or had a woken Solarium Ingot (they,
 *       and their recipes, show).</li>
 *   <li>{@link #MEMBRANE}: had a phantom membrane; until then the two in the wings' recipe are blacked out in the
 *       Research Log (client/LoreBookScreen).</li>
 *   <li>{@link #SWORD}: made a Solarium Sword (the Soaring rite shows it among what it is for).</li>
 *   <li>{@link #INGOT_READ}, {@link #RITE_READ}, {@link #TOOL_READ}, {@link #SWORD_READ}: read long enough the page of a
 *       book that shows how solarium is woken (book 1), the Soaring rite (book 2), the solarium
 *       multitool (book 3), the rift sword (book 4): those recipes show in JEI and EMI from then on; the multitool and its
 *       heads, and the sword, can only be crafted after (the sword also by whoever made one before).</li>
 *   <li>{@link #INGOT_MADE}: made a woken Solarium Ingot themselves (crafted, taken charged from a
 *       pedestal, or with Create, picked up); until then it looks unknown (see ModTab#unknown).
 *       {@link #DULL_FOUND}: had a dull ingot; until then, or until {@link #SOLARIUM}, it looks unknown too.</li>
 *   <li>{@link #WOKEN_FOUND}: had woken solarium (an ingot, nugget or block, however it came); until
 *       then the solarium nugget and block stay hidden (creative tab, JEI and EMI).</li>
 *   <li>{@link #SOARING_MADE}: had a book of Soaring (or performed the rite); until then, unless the
 *       rite has been read ({@link #RITE_READ}), such books and their anvil uses stay out of JEI and EMI.</li>
 *   <li>{@link #NOTE_READ}: read the Torn Note (Lore#NOTE), which starts the books' advancements.</li>
 *   <li>{@link #bookDone}: read a book to its end (its last opening kept open a while, see {@link #FINISHED});
 *       its tooltip then says what the reader makes of it (LoreBookItem).</li>
 * </ul>
 * Once a book's recipe has been read, the first time the player has one of the solarium things
 * those recipes go back to (ore, raw solarium, the ingots, nuggets), they are told it may be of
 * use ({@link NoticePayload}), once for each.
 */
public final class Discovery {
    public static final int VISITED = 1, SOLARIUM = 2, WINGS = 4, STRUT = 8, HEART = 16, SWORD = 32,
            INGOT_READ = 64, RITE_READ = 128, TOOL_READ = 256, INGOT_MADE = 512, SOARING_MADE = 1024, DULL_FOUND = 2048,
            NOTE_READ = 4096, WOKEN_FOUND = 8192, SWORD_READ = 16384;
    /** Well clear of the books' {@link #BOOK_DONE} flags, which other volumes' numbers would shift into. */
    public static final int MEMBRANE = 1 << 24;
    /** Books 1 to 4 read to the end: this flag, shifted by the book's number less one (see {@link #bookDone}). */
    private static final int BOOK_DONE = 32768;
    /** The "page" a {@link ReadPayload} names when the book's last opening has been read. */
    public static final int FINISHED = 0;

    /** The flag for having read book {@code volume} (1 to 4) to its end; the note's is {@link #NOTE_READ}. */
    public static int bookDone(int volume) {
        return volume == Lore.NOTE_VOLUME ? NOTE_READ : BOOK_DONE << (volume - 1);
    }
    /** Any of the recipes the books teach: once one is read, solarium found later may be of use. */
    private static final int ANY_LESSON = WINGS | INGOT_READ | RITE_READ | TOOL_READ | SWORD_READ;

    /** A page that teaches something when read long enough: the book and page (1-based), what it teaches, what it unlocks. */
    private record Lesson(int volume, int page, int flag, String message, List<ResourceLocation> recipes) {}

    private static final List<Lesson> LESSONS = List.of(
            new Lesson(Lore.WINGS_VOLUME, Lore.WINGS_PAGE, WINGS, "shatteredislands.wings.learned", List.of(Wings.RECIPE)),
            new Lesson(1, Lore.INGOT_PAGE, INGOT_READ, "shatteredislands.learned.ingot", List.of()),
            new Lesson(2, Lore.RITE_PAGE, RITE_READ, "shatteredislands.learned.rite", List.of()),
            new Lesson(3, Lore.TOOL_PAGE, TOOL_READ, "shatteredislands.learned.multitool", List.of(
                    id("solarium_multitool"), id("solarium_pickaxe_head"), id("solarium_axe_head"), id("solarium_shovel_head"))),
            new Lesson(4, Lore.SWORD_PAGE, SWORD_READ, "shatteredislands.learned.sword", List.of(id("solarium_sword"))));

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, path);
    }

    /** Server to client: the player has found something the books' recipes may need (a toast with it). */
    public record NoticePayload(ItemStack stack) implements CustomPacketPayload {
        public static final Type<NoticePayload> TYPE = new Type<>(id("notice"));
        public static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, NoticePayload> STREAM_CODEC =
                ItemStack.STREAM_CODEC.map(NoticePayload::new, NoticePayload::stack);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Things the books' recipes go back to, in the order a player tends to find them. */
    private static List<net.minecraft.world.item.Item> leads() {
        return List.of(Solarium.SOLARIUM_ORE.get().asItem(), Solarium.RAW_SOLARIUM.get(), Solarium.DULL_SOLARIUM_INGOT.get(),
                Solarium.SOLARIUM_INGOT.get(), Solarium.SOLARIUM_NUGGET.get());
    }

    private static final String NOTICED_TAG = "shatteredislands_noticed";

    /**
     * Every second: what the player carries. A dull ingot or a book of Soaring counts as found;
     * and once a book's recipe is read, each of the solarium things it goes back to brings a
     * notice, the first time they have it.
     */
    private static void lookThroughInventory(ServerPlayer player) {
        var inventory = player.getInventory();
        CompoundTag kept = persisted(player);
        net.minecraft.nbt.ListTag noticed = kept.getList(NOTICED_TAG, net.minecraft.nbt.Tag.TAG_STRING);
        boolean lessons = (flags(player) & ANY_LESSON) != 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(Solarium.DULL_SOLARIUM_INGOT.get())) {
                add(player, DULL_FOUND, true);
            }
            if (stack.is(Solarium.RAW_SOLARIUM.get()) || stack.is(Solarium.SOLARIUM_ORE.get().asItem())) {
                add(player, SOLARIUM, true);  // also without the advancement, which waits for its tree
            }
            if (stack.is(Solarium.SOLARIUM_INGOT.get())) {
                knowParts(player, true);
            }
            if (stack.is(net.minecraft.world.item.Items.PHANTOM_MEMBRANE)) {
                add(player, MEMBRANE, true);
            }
            if (stack.is(Solarium.SOLARIUM_INGOT.get()) || stack.is(Solarium.SOLARIUM_NUGGET.get())
                    || stack.is(Solarium.SOLARIUM_BLOCK.get().asItem())) {
                add(player, WOKEN_FOUND, true);
            }
            if (stack.getItem() instanceof LoreBookItem) {
                SharedAdvancements.foundBook(player.server, stack);  // for the whole server
            }
            if (stack.is(net.minecraft.world.item.Items.ENCHANTED_BOOK) && ModTab.soaringBook(stack)) {
                add(player, SOARING_MADE, true);
            }
            if (lessons && leads().contains(stack.getItem())) {
                net.minecraft.nbt.StringTag key = net.minecraft.nbt.StringTag.valueOf(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                if (!noticed.contains(key)) {
                    noticed.add(key);
                    kept.put(NOTICED_TAG, noticed);
                    PacketDistributor.sendToPlayer(player, new NoticePayload(stack.copyWithCount(1)));
                }
            }
        }
    }

    /** Server to client: something was learned from a book; shown over the open book (or above the hotbar). */
    public record LearnedPayload(Component message) implements CustomPacketPayload {
        public static final Type<LearnedPayload> TYPE = new Type<>(id("learned"));
        public static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, LearnedPayload> STREAM_CODEC =
                net.minecraft.network.chat.ComponentSerialization.TRUSTED_STREAM_CODEC.map(LearnedPayload::new, LearnedPayload::message)
                        .cast();

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
    private static final String FLAGS_TAG = "shatteredislands_discovered";
    // Earlier versions kept these two on their own.
    private static final String OLD_VISITED_TAG = "shatteredislands_visited";
    private static final String OLD_SOLARIUM_TAG = "shatteredislands_found_solarium";
    private static final ResourceLocation SOLARIUM_ADVANCEMENT =
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "solarium");

    private Discovery() {}

    /** Server to client: what the player has discovered (the flags above). */
    public record Payload(int flags) implements CustomPacketPayload {
        public static final Type<Payload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "discovery"));
        public static final StreamCodec<ByteBuf, Payload> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Payload::new, Payload::flags);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the player has read the wings page long enough. */
    public record ReadPayload(int volume, int page) implements CustomPacketPayload {
        public static final Type<ReadPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "read_page"));
        public static final StreamCodec<ByteBuf, ReadPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ReadPayload::volume, ByteBufCodecs.VAR_INT, ReadPayload::page, ReadPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                if (player.level().dimension().equals(ShatteredIslands.DIMENSION)) {
                    add(player, VISITED, false);
                }
                if (has(player, INGOT_MADE)) {
                    knowParts(player, false);  // made the ingot before the parts came with it
                }
                for (int volume = 1; volume <= Lore.BOOKS.size(); volume++) {
                    if (has(player, bookDone(volume))) {
                        Library.finish(player.server, volume);  // read before the world kept count of it
                    }
                }
                sync(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getTo().equals(ShatteredIslands.DIMENSION) && event.getEntity() instanceof ServerPlayer player) {
                add(player, VISITED, true);
            }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) -> {
            if (event.getState().is(Solarium.SOLARIUM_ORE.get()) && event.getPlayer() instanceof ServerPlayer player) {
                add(player, SOLARIUM, true);
            }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent event) -> {
            if (event.getAdvancement().id().equals(SOLARIUM_ADVANCEMENT) && event.getEntity() instanceof ServerPlayer player) {
                add(player, SOLARIUM, true);
            }
        });
        if (Refining.CREATE) {
            // With Create the woken ingot comes off its machines: whoever picks it up made it.
            NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Post event) -> {
                if (event.getOriginalStack().is(Solarium.SOLARIUM_INGOT.get()) && event.getPlayer() instanceof ServerPlayer player) {
                    add(player, INGOT_MADE, true);
                }
            });
        }
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
                lookThroughInventory(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.ItemCraftedEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ItemStack made = event.getCrafting();
                if (made.is(Wings.SOLARIUM_STRUT.get())) {
                    add(player, STRUT, true);
                } else if (made.is(Wings.SUNHEART.get())) {
                    add(player, HEART, true);
                } else if (made.is(Solarium.SOLARIUM_SWORD.get())) {
                    add(player, SWORD, true);
                } else if (made.is(Solarium.SOLARIUM_INGOT.get())) {
                    add(player, INGOT_MADE, true);
                    knowParts(player, true);
                }
            }
        });
    }

    /**
     * A player read a page long enough: if it is one that teaches, from the book in hand (or from
     * the server's library, see Library), they learn it.
     */
    public static void onRead(ReadPayload payload, ServerPlayer player) {
        if (!Library.understood(player.server)) {
            return;  // nobody can read any of it yet
        }
        if (payload.volume() == Lore.NOTE_VOLUME) {
            readNote(player);
            return;
        }
        if (payload.page() == FINISHED) {
            if (payload.volume() >= 1 && payload.volume() <= Lore.BOOKS.size()) {
                net.minecraft.world.item.Item book = Lore.BOOKS.get(payload.volume() - 1).get();
                if (player.getMainHandItem().is(book) || player.getOffhandItem().is(book) || Library.has(player.server, payload.volume())) {
                    add(player, bookDone(payload.volume()), true);
                    Library.finish(player.server, payload.volume());
                }
            }
            return;
        }
        for (Lesson lesson : LESSONS) {
            if (lesson.volume() != payload.volume() || lesson.page() != payload.page() || has(player, lesson.flag())) {
                continue;
            }
            ItemStack book = Lore.BOOKS.get(lesson.volume() - 1).get().getDefaultInstance();
            if (!player.getMainHandItem().is(book.getItem()) && !player.getOffhandItem().is(book.getItem())
                    && !Library.has(player.server, lesson.volume())) {
                return;
            }
            add(player, lesson.flag(), true);
            // The wings are only "metal wings" to who does not know the metal (ModTab#metalKnown).
            String message = lesson.flag() == WINGS && !has(player, INGOT_MADE) ? lesson.message() + ".unknown" : lesson.message();
            List<net.minecraft.world.item.crafting.RecipeHolder<?>> recipes = new java.util.ArrayList<>();
            for (ResourceLocation id : lesson.recipes()) {
                player.server.getRecipeManager().byKey(id).ifPresent(recipes::add);
            }
            player.awardRecipes(recipes);
            PacketDistributor.sendToPlayer(player, new LearnedPayload(Component.translatable(message).withStyle(ChatFormatting.GOLD)));
            player.level().playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1, 1.2f);
            return;
        }
    }

    /**
     * The player kept the note open long enough, holding it: they have read it, which starts the
     * books' advancement tree (note_read, for this player alone).
     */
    private static void readNote(ServerPlayer player) {
        if (has(player, NOTE_READ) || !player.getMainHandItem().is(Lore.NOTE.get()) && !player.getOffhandItem().is(Lore.NOTE.get())
                && !Library.has(player.server, Lore.NOTE_VOLUME)) {
            return;
        }
        add(player, NOTE_READ, true);
        net.minecraft.advancements.AdvancementHolder advancement = player.server.getAdvancements().get(id("note_read"));
        if (advancement != null) {
            player.getAdvancements().award(advancement, "read");
        }
        PacketDistributor.sendToPlayer(player, new LearnedPayload(Component.translatable("shatteredislands.learned.note").withStyle(ChatFormatting.GOLD)));
        player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1, 0.8f);
    }

    /** The player made something themselves that they had not before (see the flags above). */
    public static void made(Player player, int flag) {
        if (player instanceof ServerPlayer server) {
            add(server, flag, true);
        }
    }

    /** Whoever has had the woken ingot knows the wings' two parts made of it: the strut and the heart. */
    private static void knowParts(ServerPlayer player, boolean tell) {
        add(player, STRUT, tell);
        add(player, HEART, tell);
    }

    public static boolean has(Player player, int flag) {
        return (flags(player) & flag) != 0;
    }

    public static boolean visited(Player player) {
        return has(player, VISITED);
    }

    private static int flags(Player player) {
        CompoundTag data = persisted(player);
        int flags = data.getInt(FLAGS_TAG);
        if (data.getBoolean(OLD_VISITED_TAG)) {
            flags |= VISITED;
        }
        if (data.getBoolean(OLD_SOLARIUM_TAG)) {
            flags |= SOLARIUM;
        }
        return flags;
    }

    private static void add(ServerPlayer player, int flag, boolean tell) {
        int flags = flags(player);
        if ((flags & flag) == 0) {
            persisted(player).putInt(FLAGS_TAG, flags | flag);
            if (tell) {
                sync(player);
            }
        }
    }

    private static void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new Payload(flags(player)));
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
