package com.example.shatteredislands.lore;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.rift.RiftData;
import com.example.shatteredislands.rift.RiftEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * A legend found in a stronghold's library, foretelling the rift. The first time any player walks into a
 * stronghold library (any stronghold; each has its End portal) while the world has had no rift, it is decided once and for good, with
 * {@link #CHANCE}, whether the legend is there: if it is, a book slides out of the nearest bookshelf and
 * glides into that player's hands. Never again after that, either way. Operators can call it with
 * {@code /shatteredislands legend}, for testing.
 *
 * <p>The book is a written book, in the reader's language: a tale of a peaceful land that some
 * calamity tore into the sky (a little of what the mod's books tell, much that never happened), ending
 * in a riddle. When the book first comes into a player's inventory the prophecy is made, once per world:
 * a night {@link #MIN_DAYS}-{@link #MAX_DAYS} days ahead, and a place over land at most
 * {@link #MAX_DISTANCE} blocks from the world's spawn. The riddle tells the night by full moons and the
 * place by paces from the spawn, facing sunrise, in Roman numerals. At nightfall of that day the rift
 * event begins there (RiftEvents#startAt), as if from the command, unless the world has had a rift by then.
 *
 * <p>A world that has its rift has the legend on its library shelf without anyone finding it (see #shelved):
 * its date smudged past reading, its paces leading to the rift that is there. Written so (by the command, or
 * as the creative tab's copy) it reads the same. Once written it is in the server's library
 * (client/lore/LibraryScreen), for everyone to read.
 */
public final class Legend {
    /** The chance, decided once per world, that the legend is in the library. */
    private static final float CHANCE = 0.6f;
    /** The prophecy: how many days ahead, and how far from the spawn (each way at least MIN_LEG). */
    private static final int MIN_DAYS = 30, MAX_DAYS = 50, MIN_DISTANCE = 300, MAX_DISTANCE = 1000, MIN_LEG = 50;
    /** Time of day the rift event starts on the foretold day: nightfall. */
    private static final int NIGHTFALL = 13000;
    /** Paces are told in tens. */
    private static final int ROUND = 10;
    /** The book's flight: first sliding out of the shelf, then gliding to the reader; given up after FLIGHT_TICKS. */
    private static final int SLIDE_TICKS = 6, FLIGHT_TICKS = 100;
    private static final double SLIDE_SPEED = 0.06, GLIDE_START = 0.16, GLIDE_GAIN = 0.05, GLIDE_MAX = 0.8;
    /** The shelf the book comes from: the nearest within this reach of the player, but no nearer than this. */
    private static final int SHELF_NEAREST = 5;
    /** Ticks between the strange feeling and the book coming out (5 s). */
    private static final int FEELING_TICKS = 100;
    private static final List<Feeling> FEELINGS = new ArrayList<>();

    /** A player who has the strange feeling; the book comes out of the shelf when it is up. */
    private static final class Feeling {
        final UUID reader;
        final Vec3 start;
        int left = FEELING_TICKS;

        Feeling(UUID reader, Vec3 start) {
            this.reader = reader;
            this.start = start;
        }
    }

    /**
     * Server to client: the reader's eyes follow the flying book with this entity id, quickly, zoomed a little,
     * the HUD hidden (client/lore/LegendCamera); id -1 lets go.
     */
    public record CameraPayload(int entity) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<CameraPayload> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "legend_camera"));
        public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, CameraPayload> STREAM_CODEC =
                net.minecraft.network.codec.ByteBufCodecs.VAR_INT.map(CameraPayload::new, CameraPayload::entity);

        @Override
        public Type<? extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> type() {
            return TYPE;
        }
    }
    /** How far from the player a bookshelf may be for the book to come out of it. */
    private static final int SHELF_REACH = 10;
    /** Marks a legend not yet written (its prophecy is made when someone first has it). */
    private static final String UNWRITTEN = "shatteredislands_legend";
    /** CUSTOM_DATA marker of the creative tab's copy: written without foretelling anything (see {@link #written}). */
    private static final String CREATIVE = "shatteredislands_legend_creative";
    private static final int STORY_PAGES = 9;

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final List<Flight> FLIGHTS = new ArrayList<>();

    private static final class Flight {
        final ItemEntity book;
        final UUID reader;
        int age;

        Flight(ItemEntity book, UUID reader) {
            this.book = book;
            this.reader = reader;
        }
    }

    private Legend() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Legend::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(Legend::onServerTick);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> {
            FLIGHTS.clear();
            FEELINGS.clear();
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                PacketDistributor.sendToPlayer(player, new Payload(Data.get(player.server).copy()));
            }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent event) -> event.getDispatcher().register(
                net.minecraft.commands.Commands.literal(ShatteredIslands.MOD_ID)
                        .then(net.minecraft.commands.Commands.literal("legend")
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    launch(player, player.level().dimension() == Level.OVERWORLD
                                            ? library(player.serverLevel(), player.blockPosition()) : null);
                                    context.getSource().sendSuccess(() -> Component.translatable("shatteredislands.legend.called"), true);
                                    return 1;
                                }))));
    }

    /** Server to client: the legend as written, once anyone has had it (empty before), for the library shelf. */
    public record Payload(ItemStack book) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "legend"));
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Payload> STREAM_CODEC =
                ItemStack.OPTIONAL_STREAM_CODEC.map(Payload::new, Payload::book);

        @Override
        public Type<? extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---- Finding it ----

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 10 != 3 || player.isSpectator()) {
            return;
        }
        writeCarried(player);
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }
        Data data = Data.get(player.server);
        // Once the world has its rift, the legend is on the library shelf already (see shelved), and no book flies.
        if (data.rolled || RiftData.get(level).hadRift() || level.canSeeSky(player.blockPosition())) {
            return;
        }
        BoundingBox library = library(level, player.blockPosition());
        if (library == null) {
            return;
        }
        data.rolled = true;
        data.setDirty();
        if (level.getRandom().nextFloat() < CHANCE) {
            launch(player, library);
        }
    }

    /** The stronghold library piece the position is in, or null. */
    private static BoundingBox library(ServerLevel level, BlockPos pos) {
        Structure stronghold = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(BuiltinStructures.STRONGHOLD);
        if (stronghold == null) {
            return null;
        }
        StructureStart start = level.structureManager().getStructureWithPieceAt(pos, stronghold);
        if (!start.isValid()) {
            return null;
        }
        for (StructurePiece piece : start.getPieces()) {
            if (piece instanceof StrongholdPieces.Library && piece.getBoundingBox().isInside(pos)) {
                return piece.getBoundingBox();
            }
        }
        return null;
    }

    /**
     * The book will come out of the bookshelf nearest the player within {@link #SHELF_REACH} blocks but no nearer
     * than {@link #SHELF_NEAREST}, in the library if they are in one (with none, the nearest at all; with none
     * at all, out of the air before them). First the player has a strange feeling about the place; the book
     * comes {@link #FEELING_TICKS} later.
     */
    private static void launch(ServerPlayer player, BoundingBox library) {
        BlockPos at = player.blockPosition();
        if (library == null) {
            library = BoundingBox.fromCorners(at.offset(-SHELF_REACH, -SHELF_REACH, -SHELF_REACH), at.offset(SHELF_REACH, SHELF_REACH, SHELF_REACH));
        }
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        BlockPos shelf = null, near = null;
        double best = Double.MAX_VALUE, nearBest = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                Math.max(library.minX(), at.getX() - SHELF_REACH), Math.max(library.minY(), at.getY() - SHELF_REACH),
                Math.max(library.minZ(), at.getZ() - SHELF_REACH),
                Math.min(library.maxX(), at.getX() + SHELF_REACH), Math.min(library.maxY(), at.getY() + SHELF_REACH),
                Math.min(library.maxZ(), at.getZ() + SHELF_REACH))) {
            double distance = pos.getCenter().distanceToSqr(eye);
            if (distance > SHELF_REACH * SHELF_REACH || !level.getBlockState(pos).is(Blocks.BOOKSHELF)) {
                continue;
            }
            if (distance >= SHELF_NEAREST * SHELF_NEAREST) {
                if (distance < best) {
                    best = distance;
                    shelf = pos.immutable();
                }
            } else if (distance < nearBest) {
                nearBest = distance;
                near = pos.immutable();
            }
        }
        if (shelf == null) {
            shelf = near;
        }
        Vec3 start;
        if (shelf != null) {
            // Just out of the shelf's face, on the player's side.
            Vec3 centre = shelf.getCenter();
            start = centre.add(eye.subtract(centre).normalize().scale(0.7));
        } else {
            start = eye.add(player.getLookAngle().scale(4));
        }
        FEELINGS.add(new Feeling(player.getUUID(), start));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 60, 20));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.empty()));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
                Component.translatable("shatteredislands.legend.feeling").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)));
        player.playNotifySound(SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 0.5f, 1.2f);
    }

    /** The feeling up, the book slides out of its shelf and flies to the player, whose eyes follow it. */
    private static void bookOut(ServerPlayer player, Vec3 start) {
        ServerLevel level = player.serverLevel();
        ItemEntity book = new ItemEntity(level, start.x, start.y - 0.15, start.z, unwritten());
        book.setNoGravity(true);
        book.setDeltaMovement(Vec3.ZERO);
        book.setPickUpDelay(SLIDE_TICKS);
        level.addFreshEntity(book);
        FLIGHTS.add(new Flight(book, player.getUUID()));
        PacketDistributor.sendToPlayer(player, new CameraPayload(book.getId()));
        level.playSound(null, start.x, start.y, start.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1, 0.7f);
        level.playSound(null, start.x, start.y, start.z, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.6f, 0.6f);
    }

    /** Counts down each strange feeling; a player gone or elsewhere by then loses the book (it was theirs alone). */
    private static void feelings(MinecraftServer server) {
        for (Iterator<Feeling> it = FEELINGS.iterator(); it.hasNext(); ) {
            Feeling feeling = it.next();
            if (--feeling.left > 0) {
                continue;
            }
            it.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(feeling.reader);
            if (player != null && player.isAlive() && player.level().dimension() == Level.OVERWORLD) {
                bookOut(player, feeling.start);
            }
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        feelings(server);
        flights(server);
        if (server.getTickCount() % 20 == 0) {
            foretold(server);
        }
    }

    /** Each flying book: out of the shelf slowly, then gliding faster and faster to its reader, who catches it. */
    private static void flights(MinecraftServer server) {
        for (Iterator<Flight> it = FLIGHTS.iterator(); it.hasNext(); ) {
            Flight flight = it.next();
            ItemEntity book = flight.book;
            ServerPlayer reader = server.getPlayerList().getPlayer(flight.reader);
            if (book.isRemoved()) {
                it.remove();  // caught
                if (reader != null) {
                    PacketDistributor.sendToPlayer(reader, new CameraPayload(-1));
                }
                continue;
            }
            flight.age++;
            if (reader == null || !reader.isAlive() || reader.level() != book.level() || flight.age > FLIGHT_TICKS) {
                // Nobody to fly to: it falls as any book would.
                book.setNoGravity(false);
                book.setPickUpDelay(0);
                it.remove();
                if (reader != null) {
                    PacketDistributor.sendToPlayer(reader, new CameraPayload(-1));
                }
                continue;
            }
            Vec3 target = reader.getEyePosition().add(0, -0.55, 0);
            Vec3 to = target.subtract(book.position());
            double distance = to.length();
            double speed = flight.age < SLIDE_TICKS ? SLIDE_SPEED
                    : Math.min(GLIDE_MAX, GLIDE_START + (flight.age - SLIDE_TICKS) * GLIDE_GAIN);
            Vec3 velocity = distance < 1e-4 ? Vec3.ZERO : to.scale(Math.min(speed, distance) / distance);
            // A little rise and fall, like pages on a draught.
            velocity = velocity.add(0, Math.sin(flight.age * 0.35) * 0.02, 0);
            book.setDeltaMovement(velocity);
            book.hurtMarked = true;
            ((ServerLevel) book.level()).sendParticles(ParticleTypes.ENCHANT, book.getX(), book.getY() + 0.3, book.getZ(),
                    2, 0.15, 0.15, 0.15, 0.4);
        }
    }

    // ---- The book ----

    /** The legend as it lies in the library, not yet written: its prophecy is made when someone has it. */
    private static ItemStack unwritten() {
        return unwritten(false);
    }

    /** The creative tab's copy (ModTab): it writes itself like the others, but schedules no rift. */
    public static ItemStack creative() {
        return unwritten(true);
    }

    private static ItemStack unwritten(boolean creative) {
        ItemStack book = new ItemStack(Lore.LEGEND.get());
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(UNWRITTEN, true);
        if (creative) {
            tag.putBoolean(CREATIVE, true);
        }
        book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return book;
    }

    private static boolean isUnwritten(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean(UNWRITTEN)
                && (stack.is(Lore.LEGEND.get()) || stack.is(Items.WRITTEN_BOOK));   // the latter: from before it had its own item
    }

    /** A legend written as a plain written book, before it had its own item: made the legend item, as it is now. */
    private static ItemStack updated(ItemStack stack) {
        WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (!stack.is(Items.WRITTEN_BOOK) || content == null || !"?".equals(content.author()) || !"Legend".equals(content.title().raw())) {
            return stack;
        }
        ItemStack legend = stack.transmuteCopy(Lore.LEGEND.get());
        legend.remove(DataComponents.CUSTOM_NAME);
        return legend;
    }

    /** Writes any legend the player carries that is still unwritten, making the prophecy if it is not made yet. */
    private static void writeCarried(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (isUnwritten(stack)) {
                ItemStack written = written(player.server, stack.get(DataComponents.CUSTOM_DATA).copyTag().getBoolean(CREATIVE));
                written.setCount(stack.getCount());
                inventory.setItem(slot, written);
            } else if (stack.is(Items.WRITTEN_BOOK) && updated(stack) != stack) {
                inventory.setItem(slot, updated(stack));
            }
        }
    }

    /**
     * Writes a legend. The world's prophecy is made now if it is not yet, and the first written goes into the
     * library; but a creative copy changes nothing: it repeats the prophecy if there is one, and otherwise tells
     * one of its own, made up and kept nowhere, so no rift comes of it (with a rift there already, its way leads there).
     */
    private static ItemStack written(MinecraftServer server, boolean creative) {
        Data data = Data.get(server);
        if (creative && !data.prophesied) {
            data = new Data();
        }
        data.prophesy(server);
        List<Filterable<Component>> pages = new ArrayList<>();
        for (int page = 1; page <= STORY_PAGES; page++) {
            pages.add(Filterable.passThrough(Component.translatable("shatteredislands.legend.page" + page)));
        }
        // When: by full moons from the day it was found, then nights more; the moon as it will be.
        int fullMoons = 0;
        long lastFull = data.fromDay;
        for (long day = data.fromDay + 1; day <= data.riftDay; day++) {
            if (day % 8 == 0) {
                fullMoons++;
                lastFull = day;
            }
        }
        Component moons = Component.literal(roman(fullMoons)), nights = Component.literal(roman((int) (data.riftDay - lastFull)));
        Component moon = Component.translatable("shatteredislands.legend.moon." + Math.floorMod(data.riftDay, 8));
        if (data.smudged) {
            // Found too late: the night has run and blurred past reading (scribbles of about the right length).
            moons = smudge(Component.literal("XIV"));
            nights = smudge(Component.literal("VII"));
            moon = smudge(moon);
        }
        pages.add(Filterable.passThrough(Component.translatable("shatteredislands.legend.when", moons, nights, moon)));
        // Where: from the spawn, facing sunrise (east, +x); left hand is north (-z).
        pages.add(Filterable.passThrough(Component.translatable("shatteredislands.legend.where",
                roman(Math.abs(data.dx)), Component.translatable(data.dx > 0 ? "shatteredislands.legend.ahead" : "shatteredislands.legend.behind"),
                roman(Math.abs(data.dz)), Component.translatable(data.dz < 0 ? "shatteredislands.legend.left" : "shatteredislands.legend.right"))));
        pages.add(Filterable.passThrough(Component.translatable("shatteredislands.legend.end")));
        // Its pages go into the item (the screen takes the when and where from there; the rest from its layout).
        ItemStack book = new ItemStack(Lore.LEGEND.get());
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Legend"), "", 0, pages, true));
        if (!creative && data.library.isEmpty()) {
            // The first written: into the server's library, for everyone.
            data.library = book.copy();
            data.setDirty();
            PacketDistributor.sendToAllPlayers(new Payload(data.copy()));
        }
        return book;
    }

    private static Component smudge(Component text) {
        return text.copy().withStyle(ChatFormatting.OBFUSCATED);
    }

    /**
     * A world that has had its rift has the legend in its library (client/lore/LibraryScreen) even if nobody ever
     * found it: written now, its date smudged and its way leading to the rift there (unless it was foretold first).
     */
    private static void shelved(MinecraftServer server) {
        Data data = Data.get(server);
        if (data.library.isEmpty() && RiftData.get(server.overworld()).hadRift()) {
            written(server, false);   // the first written goes onto the shelf
        }
    }

    /** Roman numerals, as old tales write numbers. */
    static String roman(int n) {
        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] marks = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        if (n == 0) {
            return "N";  // nulla
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            while (n >= values[i]) {
                out.append(marks[i]);
                n -= values[i];
            }
        }
        return out.toString();
    }

    // ---- The foretold night ----

    private static void foretold(MinecraftServer server) {
        shelved(server);
        Data data = Data.get(server);
        if (!data.prophesied || data.started) {
            return;
        }
        ServerLevel overworld = server.overworld();
        if (RiftData.get(overworld).hadRift()) {
            data.started = true;  // it came some other way first
            data.setDirty();
            return;
        }
        if (overworld.getDayTime() >= data.riftDay * 24000 + NIGHTFALL) {
            RiftEvents.startAt(server, data.x, data.z);
            data.started = true;
            data.setDirty();
        }
    }

    /** Kept with the world: whether the library has been tried, and the prophecy. */
    private static final class Data extends SavedData {
        boolean rolled, prophesied, started, smudged;
        /** The legend as first written, for the library; empty until then. */
        ItemStack library = ItemStack.EMPTY;

        ItemStack copy() {
            return library.copy();
        }
        long fromDay, riftDay;
        int x, z, dx, dz;

        static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(Data::new, Data::load), ShatteredIslands.MOD_ID + "_legend");
        }

        private static Data load(CompoundTag tag, HolderLookup.Provider registries) {
            Data data = new Data();
            data.rolled = tag.getBoolean("rolled");
            data.prophesied = tag.getBoolean("prophesied");
            data.started = tag.getBoolean("started");
            data.fromDay = tag.getLong("from_day");
            data.riftDay = tag.getLong("rift_day");
            data.x = tag.getInt("x");
            data.z = tag.getInt("z");
            data.dx = tag.getInt("dx");
            data.dz = tag.getInt("dz");
            data.smudged = tag.getBoolean("smudged");
            if (tag.contains("library")) {
                data.library = updated(ItemStack.parseOptional(registries, tag.getCompound("library")));
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("rolled", rolled);
            tag.putBoolean("prophesied", prophesied);
            tag.putBoolean("started", started);
            tag.putLong("from_day", fromDay);
            tag.putLong("rift_day", riftDay);
            tag.putInt("x", x);
            tag.putInt("z", z);
            tag.putInt("dx", dx);
            tag.putInt("dz", dz);
            tag.putBoolean("smudged", smudged);
            if (!library.isEmpty()) {
                tag.put("library", library.save(registries));
            }
            return tag;
        }

        /** Makes the prophecy, once: a night some days ahead, and a place over land near the spawn. */
        void prophesy(MinecraftServer server) {
            if (prophesied) {
                return;
            }
            ServerLevel overworld = server.overworld();
            RandomSource random = overworld.getRandom();
            fromDay = overworld.getDayTime() / 24000;
            BlockPos spawn = overworld.getSharedSpawnPos();
            int[] rifts = RiftData.get(overworld).all();
            if (rifts.length >= 3) {
                // Too late to foretell: a night that has gone, smudged, and the way to the rift that is there.
                riftDay = fromDay - MIN_DAYS - random.nextInt(MAX_DAYS - MIN_DAYS + 1);
                x = rifts[rifts.length - 3];
                z = rifts[rifts.length - 1];
                dx = x - spawn.getX();
                dz = z - spawn.getZ();
                smudged = true;
                started = true;
                prophesied = true;
                setDirty();
                return;
            }
            riftDay = fromDay + MIN_DAYS + random.nextInt(MAX_DAYS - MIN_DAYS + 1);
            if (riftDay % 8 == 0) {
                riftDay++;  // never on a full moon itself, so the riddle always counts nights after one
            }
            for (int attempt = 0; attempt < 60; attempt++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double distance = MIN_DISTANCE + random.nextDouble() * (MAX_DISTANCE - MIN_DISTANCE);
                int ox = Math.round((float) (Math.cos(angle) * distance) / ROUND) * ROUND;
                int oz = Math.round((float) (Math.sin(angle) * distance) / ROUND) * ROUND;
                if (Math.abs(ox) < MIN_LEG || Math.abs(oz) < MIN_LEG || Mth.length(ox, oz) > MAX_DISTANCE) {
                    continue;
                }
                dx = ox;
                dz = oz;
                Holder<Biome> biome = overworld.getUncachedNoiseBiome((spawn.getX() + ox) >> 2, 64 >> 2, (spawn.getZ() + oz) >> 2);
                if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_DEEP_OCEAN) && !biome.is(BiomeTags.IS_RIVER)) {
                    break;  // over land
                }
            }
            if (dx == 0 || dz == 0) {
                dx = 400;
                dz = -300;
            }
            x = spawn.getX() + dx;
            z = spawn.getZ() + dz;
            prophesied = true;
            setDirty();
            LOG.info("The legend foretells the rift at {} {} on day {}", x, z, riftDay);
        }
    }
}
