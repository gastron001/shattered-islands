package com.example.shatteredislands.rift;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.solarium.SolariumSwordItem;
import com.example.shatteredislands.wings.SoaringRite;
import com.example.shatteredislands.entity.RiftCut;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rifts cut with the Solarium Sword. Set in a sword pedestal, the sword remembers it (each
 * pedestal has an id of its own, and a name engraved on it); used later, it lists the pedestals it
 * remembers and cuts a small rift to the one the player picks. Its other end opens beside that
 * pedestal at the same time, the mirror image of the first, leading back (both ends' ground is
 * kept loaded while the rift is open). Only players pass. The sword is not
 * strong enough to cut into another dimension: only pedestals in the player's own can be reached.
 *
 * <p>The sword's power works like the wings' (see Wings): a charge, in ticks, held by the sword
 * itself. Cutting a rift costs {@link #OPEN_COST}; keeping it open costs a tick of charge every
 * tick, so a full unenchanted sword holds one open for {@link #BASE_HOLD} ticks (30 s); each
 * level of Soaring adds {@link #HOLD_PER_LEVEL}. The rift closes when the charge runs out, when
 * the sword leaves its holder's inventory, or when they sneak and use the sword. A sword keeps
 * one rift at a time: cutting another closes the first. The charge comes back like the wings',
 * while the holder stands on the ground (or the sword rests in a pedestal), starting
 * {@link #RECHARGE_DELAY} ticks after the last rift closed, and slowly: at a rate that fills an
 * unenchanted sword from empty in five minutes, so a sword with Soaring, holding more, takes
 * longer to fill.
 */
public final class SwordRifts {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShatteredIslands.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ShatteredIslands.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ShatteredIslands.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ShatteredIslands.MOD_ID);

    /** The pedestals a sword remembers, newest first, as many as it was set in (forgotten only by hand). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<UUID>>> ANCHORS =
            COMPONENTS.registerComponentType("rift_anchors", builder -> builder.persistent(UUIDUtil.CODEC.listOf())
                    .networkSynchronized(UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list())));
    /** The sword's charge, in ticks; missing means full. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CHARGE =
            COMPONENTS.registerComponentType("sword_charge", builder -> builder.persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));
    /** Which sword this is, so the rift it keeps can find it again; given when it first cuts one. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> SWORD_ID =
            COMPONENTS.registerComponentType("sword_id", builder -> builder.persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC));

    /** Charge, in ticks: to cut a rift, to hold it open without Soaring, added per level of Soaring. */
    public static final int OPEN_COST = 100, BASE_HOLD = 600, HOLD_PER_LEVEL = 400;
    /** A rift is only cut with at least this much left to hold it by. */
    public static final int MIN_HOLD = 40;
    /** How often charge drawn by an open rift is written to the sword. */
    private static final int WRITE_EVERY = 10;
    /** Ticks after the last rift closed before the charge starts coming back (7 s). */
    public static final int RECHARGE_DELAY = 140;
    /**
     * Charge back: this much every this many ticks, which fills an unenchanted sword
     * (OPEN_COST + BASE_HOLD = 700) from empty in 6000 ticks, five minutes.
     */
    private static final int RECHARGE_STEP = 7, RECHARGE_EVERY = 60;
    /** Keeps the ground under both ends of an open rift loaded, renewed while it is open. */
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> RIFT_TICKET =
            net.minecraft.server.level.TicketType.create("shatteredislands_rift_cut",
                    java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 60);

    /** The pedestal's stone and its look (textures in the block model). The engraving is the same on all (SwordPedestalRenderer). */
    public enum Stone {
        STONE("stone", Blocks.STONE_BRICKS),
        DEEPSLATE("deepslate", Blocks.POLISHED_DEEPSLATE),
        BLACKSTONE("blackstone", Blocks.POLISHED_BLACKSTONE),
        SANDSTONE("sandstone", Blocks.CUT_SANDSTONE),
        /** Cut sunstone is polished granite dyed orange (see Sunstone), so the pedestal is too. */
        SUNSTONE("sunstone", Blocks.POLISHED_GRANITE, net.minecraft.world.level.material.MapColor.COLOR_ORANGE);

        public final String id;
        final net.minecraft.world.level.block.Block like;
        /** Its colour on maps, if not the one of the block it is like. */
        final net.minecraft.world.level.material.MapColor mapColour;

        Stone(String id, net.minecraft.world.level.block.Block like) {
            this(id, like, null);
        }

        Stone(String id, net.minecraft.world.level.block.Block like, net.minecraft.world.level.material.MapColor mapColour) {
            this.id = id;
            this.like = like;
            this.mapColour = mapColour;
        }

        BlockBehaviour.Properties properties() {
            BlockBehaviour.Properties properties = BlockBehaviour.Properties.ofFullCopy(like).noOcclusion();
            return mapColour == null ? properties : properties.mapColor(mapColour);
        }
    }

    public static final List<DeferredBlock<SwordPedestalBlock>> PEDESTALS = new ArrayList<>();

    static {
        for (Stone stone : Stone.values()) {
            DeferredBlock<SwordPedestalBlock> block = BLOCKS.registerBlock(stone.id + "_sword_pedestal",
                    properties -> new SwordPedestalBlock(properties, stone),
                    stone.properties());
            PEDESTALS.add(block);
            ITEMS.register(stone.id + "_sword_pedestal", () -> new BlockItem(block.get(), new Item.Properties()));
        }
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SwordPedestalBlockEntity>> PEDESTAL_ENTITY =
            BLOCK_ENTITIES.register("sword_pedestal", () -> BlockEntityType.Builder.of(SwordPedestalBlockEntity::new,
                    PEDESTALS.stream().map(DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));

    public static final DeferredHolder<EntityType<?>, EntityType<RiftCut>> RIFT_CUT = ENTITIES.register("rift_cut",
            () -> EntityType.Builder.<RiftCut>of(RiftCut::new, MobCategory.MISC).sized(RiftCut.WIDTH, RiftCut.HEIGHT)
                    .fireImmune().noSummon().clientTrackingRange(10).updateInterval(20).build("rift_cut"));

    /** Essence of magic: the air of the Rift Barrens, caught in a glass bottle (see RiftEssence); crafted with, the bottle is left. */
    public static final DeferredItem<Item> RIFT_ESSENCE = ITEMS.registerSimpleItem("rift_essence",
            new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON).craftRemainder(net.minecraft.world.item.Items.GLASS_BOTTLE));

    private SwordRifts() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ENTITIES.register(modBus);
        COMPONENTS.register(modBus);
        RiftEssence.register();
        SolariumSwordItem.register();
        NeoForge.EVENT_BUS.addListener(SwordRifts::onServerTick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent event) -> {
            OPEN.clear();
            CLOSED.clear();
        });
    }

    // ---- the sword's charge ----

    public static int maxCharge(ItemStack sword, Level level) {
        var soaring = SoaringRite.soaring(level);
        int soaringLevel = soaring == null ? 0 : Math.min(SoaringRite.MAX_LEVEL,
                net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(soaring, sword));
        return OPEN_COST + BASE_HOLD + HOLD_PER_LEVEL * soaringLevel;
    }

    public static int charge(ItemStack sword, Level level) {
        int max = maxCharge(sword, level);
        Integer charge = sword.get(CHARGE.get());
        return charge == null ? max : Math.max(0, Math.min(charge, max));
    }

    private static void setCharge(ItemStack sword, Level level, int charge) {
        if (charge >= maxCharge(sword, level)) {
            sword.remove(CHARGE.get());
        } else {
            sword.set(CHARGE.get(), Math.max(0, charge));
        }
    }

    /**
     * Called every tick for a sword at rest (in a pedestal, or with its holder on the ground): the
     * charge comes back, slowly, unless the sword keeps a rift open or closed one only lately.
     */
    public static void rest(ItemStack sword, Level level) {
        if (level.getGameTime() % RECHARGE_EVERY != 0 || !sword.has(CHARGE.get()) || keeping(sword)) {
            return;
        }
        UUID id = sword.get(SWORD_ID.get());
        Long closed = id == null ? null : CLOSED.get(id);
        if (closed != null && level.getGameTime() - closed < RECHARGE_DELAY) {
            return;
        }
        setCharge(sword, level, charge(sword, level) + RECHARGE_STEP);
    }

    public static List<UUID> anchors(ItemStack sword) {
        return sword.getOrDefault(ANCHORS.get(), List.of());
    }

    /** The sword now remembers this pedestal, first in its list. */
    static void remember(ItemStack sword, UUID pedestal) {
        List<UUID> list = new ArrayList<>(anchors(sword));
        list.remove(pedestal);
        list.add(0, pedestal);
        sword.set(ANCHORS.get(), List.copyOf(list));
    }

    // ---- the rifts kept open, each by one sword ----

    /**
     * A rift (both its ends) being kept open: who holds the sword, which sword, the charge drawn
     * since last written, where its ends stand, when it was cut, and its far end until that opens.
     */
    private static final class Open {
        final UUID holder, sword;
        final ResourceKey<Level> dimension;
        final BlockPos near, far;
        final long cutAt;
        int drawn;
        RiftCut waiting;

        Open(UUID holder, UUID sword, ResourceKey<Level> dimension, BlockPos near, RiftCut far, long cutAt) {
            this.holder = holder;
            this.sword = sword;
            this.dimension = dimension;
            this.near = near;
            this.far = far.blockPosition();
            this.waiting = far;
            this.cutAt = cutAt;
        }
    }

    /** Open rifts by pair id. Not saved: after a restart every rift closes (see RiftCut#tick). */
    private static final Map<UUID, Open> OPEN = new HashMap<>();
    /** When each sword's last rift closed (game time), by sword id: its charge waits a moment before coming back. */
    private static final Map<UUID, Long> CLOSED = new HashMap<>();

    public static boolean isOpen(UUID pair) {
        return pair != null && OPEN.containsKey(pair);
    }

    private static boolean keeping(ItemStack sword) {
        UUID id = sword.get(SWORD_ID.get());
        return id != null && OPEN.values().stream().anyMatch(open -> open.sword.equals(id));
    }

    /** Closes the rift this sword keeps, if any, settling the charge drawn for it; true if there was one. */
    static boolean close(ItemStack sword, Level level) {
        UUID id = sword.get(SWORD_ID.get());
        if (id == null) {
            return false;
        }
        boolean closed = false;
        for (Iterator<Open> it = OPEN.values().iterator(); it.hasNext(); ) {
            Open open = it.next();
            if (open.sword.equals(id)) {
                setCharge(sword, level, charge(sword, level) - open.drawn);
                it.remove();
                CLOSED.put(id, level.getGameTime());
                closed = true;
            }
        }
        return closed;
    }

    /** Every tick: each open rift draws a tick of charge from its sword, and closes if it cannot. */
    private static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (Iterator<Map.Entry<UUID, Open>> it = OPEN.entrySet().iterator(); it.hasNext(); ) {
            Open open = it.next().getValue();
            ServerPlayer holder = server.getPlayerList().getPlayer(open.holder);
            ItemStack sword = holder == null ? ItemStack.EMPTY : find(holder, open.sword);
            if (sword.isEmpty()) {
                it.remove();
                CLOSED.put(open.sword, now);
                continue;
            }
            // Drawn a tick at a time, but written to the sword only every few ticks: each change
            // re-sends the item to the player's game.
            int left = charge(sword, holder.level()) - ++open.drawn;
            if (left <= 0 || open.drawn >= WRITE_EVERY) {
                setCharge(sword, holder.level(), left);
                open.drawn = 0;
            }
            if (left <= 0) {
                it.remove();
                CLOSED.put(open.sword, now);
                holder.displayClientMessage(Component.translatable("shatteredislands.sword.spent").withStyle(ChatFormatting.GRAY), true);
                continue;
            }
            ServerLevel level = server.getLevel(open.dimension);
            if (level == null) {
                continue;
            }
            // Both ends' ground stays loaded, so each end can close with the rift.
            if (now % 20 == 0 || open.waiting != null) {
                for (BlockPos end : new BlockPos[]{open.near, open.far}) {
                    net.minecraft.world.level.ChunkPos chunk = new net.minecraft.world.level.ChunkPos(end);
                    level.getChunkSource().addRegionTicket(RIFT_TICKET, chunk, 2, chunk);
                }
            }
            // The far end opens as soon as its ground is loaded, as old as the near one.
            if (open.waiting != null && level.isPositionEntityTicking(open.far)) {
                open.waiting.setAge((int) (now - open.cutAt));
                level.addFreshEntity(open.waiting);
                open.waiting = null;
            }
        }
    }

    private static ItemStack find(Player player, UUID swordId) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Solarium.SOLARIUM_SWORD.get()) && swordId.equals(stack.get(SWORD_ID.get()))) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    // ---- every pedestal in the world, by id ----

    /** Where a pedestal is and what is engraved on it. */
    public record Pedestal(ResourceKey<Level> dimension, BlockPos pos, Direction facing, Component name) {}

    /** Kept with the overworld: every sword pedestal standing, so a sword can find one in an unloaded chunk. */
    public static final class Registry extends SavedData {
        private final Map<UUID, Pedestal> pedestals = new HashMap<>();

        public static Registry get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(Registry::new, Registry::load), "shatteredislands_sword_pedestals");
        }

        private static Registry load(CompoundTag tag, HolderLookup.Provider registries) {
            Registry registry = new Registry();
            for (Tag entry : tag.getList("pedestals", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) entry;
                ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(e.getString("dimension")));
                Component name = Component.Serializer.fromJson(e.getString("name"), registries);
                registry.pedestals.put(e.getUUID("id"), new Pedestal(dimension, BlockPos.of(e.getLong("pos")),
                        Direction.from2DDataValue(e.getInt("facing")), name == null ? Component.empty() : name));
            }
            return registry;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            pedestals.forEach((id, pedestal) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("id", id);
                e.putString("dimension", pedestal.dimension().location().toString());
                e.putLong("pos", pedestal.pos().asLong());
                e.putInt("facing", pedestal.facing().get2DDataValue());
                e.putString("name", Component.Serializer.toJson(pedestal.name(), registries));
                list.add(e);
            });
            tag.put("pedestals", list);
            return tag;
        }

        public Pedestal find(UUID id) {
            return pedestals.get(id);
        }

        void put(UUID id, Pedestal pedestal) {
            pedestals.put(id, pedestal);
            setDirty();
        }

        void remove(UUID id) {
            if (pedestals.remove(id) != null) {
                setDirty();
            }
        }
    }

    // ---- talking to the player's game ----

    /**
     * One remembered pedestal as the sword's list shows it: its dimension (none if it is gone), and distance -1 when
     * that is not the player's own, out of reach.
     */
    public record Destination(UUID id, Component name, java.util.Optional<ResourceLocation> dimension, int distance, boolean gone) {
        static final StreamCodec<RegistryFriendlyByteBuf, Destination> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Destination::id,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Destination::name,
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Destination::dimension,
                ByteBufCodecs.INT, Destination::distance,
                ByteBufCodecs.BOOL, Destination::gone,
                Destination::new);
    }

    /**
     * Server to client: open the list of destinations for the sword in this hand; its charge, whether that is enough to
     * cut, and the dimension the player is in.
     */
    public record ListPayload(int hand, int percent, boolean canCut, ResourceLocation here, List<Destination> destinations) implements CustomPacketPayload {
        public static final Type<ListPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift_destinations"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ListPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ListPayload::hand,
                ByteBufCodecs.VAR_INT, ListPayload::percent,
                ByteBufCodecs.BOOL, ListPayload::canCut,
                ResourceLocation.STREAM_CODEC, ListPayload::here,
                Destination.STREAM_CODEC.apply(ByteBufCodecs.list()), ListPayload::destinations,
                ListPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: cut a rift to this pedestal (open), or forget it (not open). */
    public record ChoosePayload(int hand, UUID id, boolean open) implements CustomPacketPayload {
        public static final Type<ChoosePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift_choose"));
        public static final StreamCodec<ByteBuf, ChoosePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ChoosePayload::hand,
                UUIDUtil.STREAM_CODEC, ChoosePayload::id,
                ByteBufCodecs.BOOL, ChoosePayload::open,
                ChoosePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Whether the sword holds enough charge to cut a rift and keep it a moment (its own rift closed first). */
    private static boolean canCut(ItemStack sword, Level level) {
        return charge(sword, level) >= OPEN_COST + MIN_HOLD;
    }

    /** The sword was used: show what it remembers. */
    public static void showDestinations(ServerPlayer player, InteractionHand hand, ItemStack sword) {
        showDestinations(player, hand, sword, false);
    }

    /** refresh: the list is open already (a pedestal was just forgotten); an empty one closes it. */
    private static void showDestinations(ServerPlayer player, InteractionHand hand, ItemStack sword, boolean refresh) {
        List<UUID> anchors = anchors(sword);
        if (anchors.isEmpty() && !refresh) {
            player.displayClientMessage(Component.translatable("shatteredislands.sword.no_pedestals").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Registry registry = Registry.get(player.server);
        List<Destination> list = new ArrayList<>();
        for (UUID id : anchors) {
            Pedestal pedestal = registry.find(id);
            if (pedestal == null) {
                list.add(new Destination(id, Component.empty(), java.util.Optional.empty(), -1, true));
            } else {
                int distance = pedestal.dimension().equals(player.level().dimension())
                        ? (int) Math.round(Math.sqrt(player.blockPosition().distSqr(pedestal.pos()))) : -1;
                list.add(new Destination(id, pedestal.name(), java.util.Optional.of(pedestal.dimension().location()), distance, false));
            }
        }
        int percent = Math.round(100f * charge(sword, player.level()) / maxCharge(sword, player.level()));
        PacketDistributor.sendToPlayer(player, new ListPayload(hand.ordinal(), percent, canCut(sword, player.level()),
                player.level().dimension().location(), list));
    }

    /** The player sneaked and used the sword: close the rift it keeps. */
    public static void closeByHand(ServerPlayer player, ItemStack sword) {
        boolean closed = close(sword, player.level());
        player.displayClientMessage(Component.translatable(closed ? "shatteredislands.sword.closed" : "shatteredislands.sword.no_rift")
                .withStyle(ChatFormatting.GRAY), true);
    }

    /** The player picked a pedestal from the list: cut the rift, or forget the pedestal. */
    public static void choose(ChoosePayload payload, ServerPlayer player) {
        InteractionHand hand = payload.hand() == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack sword = player.getItemInHand(hand);
        if (!sword.is(Solarium.SOLARIUM_SWORD.get()) || !anchors(sword).contains(payload.id())) {
            return;
        }
        if (!payload.open()) {
            List<UUID> list = new ArrayList<>(anchors(sword));
            list.remove(payload.id());
            sword.set(ANCHORS.get(), List.copyOf(list));
            showDestinations(player, hand, sword, true);
            return;
        }
        Pedestal pedestal = Registry.get(player.server).find(payload.id());
        if (pedestal == null) {
            player.displayClientMessage(Component.translatable("shatteredislands.sword.gone").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!pedestal.dimension().equals(player.level().dimension())) {
            player.displayClientMessage(Component.translatable("shatteredislands.sword.other_world").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!canCut(sword, player.level())) {
            player.displayClientMessage(Component.translatable("shatteredislands.sword.no_charge").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        close(sword, player.level());  // one rift at a time
        setCharge(sword, player.level(), charge(sword, player.level()) - OPEN_COST);
        UUID swordId = sword.get(SWORD_ID.get());
        if (swordId == null) {
            swordId = UUID.randomUUID();
            sword.set(SWORD_ID.get(), swordId);
        }
        open(player, hand, pedestal, swordId);
    }

    /**
     * Opens the rift a couple of steps in front of the player, facing them, and its other end
     * beside the pedestal (as soon as the ground there is loaded, see onServerTick), the mirror
     * image of the first: leaning the other way, as seen from the side one steps into each.
     */
    private static void open(ServerPlayer player, InteractionHand hand, Pedestal pedestal, UUID swordId) {
        ServerLevel level = player.serverLevel();
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 at = player.position().add(look.scale(2.0));
        if (!level.noCollision(RIFT_CUT.get().getDimensions().makeBoundingBox(at))) {
            at = player.position().add(look.scale(1.2));
        }
        // Coming back: in front of this rift, on the player's side, looking away from it.
        Vec3 back = at.subtract(look.scale(1.3));
        // Over there: the rift stands three blocks out from the pedestal's face, facing it; one
        // arrives between the two, looking at the pedestal.
        Vec3 face = Vec3.atBottomCenterOf(pedestal.pos());
        Vec3 out = new Vec3(pedestal.facing().getStepX(), 0, pedestal.facing().getStepZ());
        Vec3 exit = face.add(out.scale(3));
        Vec3 arrive = RiftCut.standable(level, face.add(out.scale(1.8)), pedestal.pos());
        float towardPedestal = pedestal.facing().getOpposite().toYRot();
        // A slash at a slant of its own, up to about 50 degrees either way from upright.
        float tilt = (level.random.nextFloat() * 2 - 1) * 0.87f;
        UUID pair = UUID.randomUUID();
        RiftCut near = RiftCut.end(level, pair, at, player.getYRot() + 180, tilt, arrive, towardPedestal);
        RiftCut far = RiftCut.end(level, pair, exit, towardPedestal, -tilt, back, player.getYRot() + 180);
        OPEN.put(pair, new Open(player.getUUID(), swordId, level.dimension(), BlockPos.containing(at), far,
                player.server.overworld().getGameTime()));
        level.addFreshEntity(near);
        player.swing(hand, true);
        level.playSound(null, at.x, at.y + 1, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1, 0.6f);
        level.playSound(null, at.x, at.y + 1, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1, 0.5f);
    }
}
