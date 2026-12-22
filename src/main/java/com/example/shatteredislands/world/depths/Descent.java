package com.example.shatteredislands.world.depths;

import com.example.shatteredislands.ModEntities;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.entity.RelicColossus;
import com.example.shatteredislands.mixin.ServerGamePacketListenerAccessor;
import com.example.shatteredislands.lore.Discovery;
import com.example.shatteredislands.wings.Wings;
import com.example.shatteredislands.world.DayClock;
import com.example.shatteredislands.world.FogFloor;
import com.example.shatteredislands.world.IslandChunkGenerator;
import com.example.shatteredislands.world.StaticSpot;
import com.example.shatteredislands.world.depths.DescentPayloads.Tell;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The way down through the static spot, the opening in the fog (see StaticSpot), to the Relic Colossus.
 *
 * <p>In the opening floats a small island, with a bridge that breaks off over the void, right in the
 * opening's middle (DepthsShape#island), built once the spot has appeared. At the bridge's end the player is asked
 * whether to jump. If they do, a cutscene plays on their own client (client/depths/DescentCutscene):
 * the jump, the fall into the dark, then the landing in the <em>Depths</em>, a ruined plaza before the
 * colossus' cave (DepthsShape#arena), far below the fog in the same dimension, which reaches down to
 * y -128 for it.
 *
 * <p>Everyone goes through it alone: each player gets an arena of their own with a colossus of their
 * own, while they are in it. The first lies right under the bridge's end; more are built, as needed, under
 * the fog elsewhere, too far from each other to be seen or heard, and used again once free. They all
 * look the same. Arenas cannot be broken or built in (but in creative).
 *
 * <p>As soon as they have landed, the fight begins (ColossusFight), in four phases. Once
 * they have come through them, the way out is back up from where they landed (before that, only dying, or
 * {@code /shatteredislands descent leave}). Whoever comes down again after that finds nobody to fight, but what is left
 * of the colossus, lying where it came down with them ({@link #beaten}). Given a core again, its own or a Sunheart, it
 * rebuilds itself, for {@link #REBUILDS} days; then it is as it was, and so is the fight.
 *
 * <p> The colossus' leap into the ruins between the two flattens them round
 * where it lands, in that arena, for good; the other phases are fought there, and the first always on the plaza.
 *
 * <p>Nobody dies down there, where nobody could go back for a grave: whoever is dealt a deadly blow goes
 * down, on one knee or on their back, a small rift opens under them and drops them on the island above, and
 * there they die, of that same blow (client/depths/DeathScene shows it). Only then do other mods hear of it.
 */
public final class Descent extends SavedData {
    /** The y of a player's feet on the arena's floor, and how high over it they come down from. */
    public static final int FLOOR = -112, DROP = 44;
    /** Below this y one is in the Depths, not yet in the fog (the arenas reach up to about -34). */
    public static final int DEPTHS_TOP = -4;
    /** Nobody flies higher than this out of an arena, and what falls past it from above is lost. */
    private static final int CEILING = -30, LOST_FROM = -8, LOST_TO = -28;
    /** How far from the island's middle one jumps: the bridge's last whole step. */
    private static final int JUMP_FROM = DepthsShape.BRIDGE_END - 1;
    /** How near the bridge's end one is asked to jump; and how far off one must go to be asked again. */
    private static final double ASK_WITHIN = 2.6, ASK_AGAIN = 6;
    /** The same for going back up, near where one landed. */
    private static final double LEAVE_WITHIN = 2.5, LEAVE_AGAIN = 14;
    /** An arena is readied once a player is this near the island's middle. */
    private static final double READY_WITHIN = 40;
    /** Arenas other than the first are at least this far from each other and from the world's middle (blocks). */
    private static final int APART = 640, FROM_MIDDLE = 900;
    /** Half the size of the area an arena takes up, to the sides and the front, and to the back. */
    private static final int REACH = DepthsShape.GROUND + 2, REACH_BACK = 128;
    /** Blocks placed each tick. */
    private static final int PLACED_PER_TICK = 8000;
    /** A cutscene whose client says nothing for this long is given up on, or taken as over (ticks). */
    private static final int FALL_TIMEOUT = 1800, LANDING_TIMEOUT = 900, DYING_TIMEOUT = 400, RISEN_TIMEOUT = 300;

    private static final TicketType<ChunkPos> TICKET =
            TicketType.create(ShatteredIslands.MOD_ID + "_descent", java.util.Comparator.comparingLong(ChunkPos::toLong));

    /** Keeps an arena's chunks there from the jump to the end of the landing. */
    private static final TicketType<ChunkPos> HOLD =
            TicketType.create(ShatteredIslands.MOD_ID + "_descent_hold", java.util.Comparator.comparingLong(ChunkPos::toLong));

    /** DYING: dealt a deadly blow, still in the arena; RISEN: back on the island, about to die. */
    private enum Stage {
        FALLING, LANDING, INSIDE, DYING, RISEN;

        boolean arriving() {
            return this == FALLING || this == LANDING;
        }

        boolean dying() {
            return this == DYING || this == RISEN;
        }
    }

    private static final class Session {
        final int slot;
        Stage stage = Stage.FALLING;
        /** Ticks in this stage; whether the fall has gone dark; whether they went off from where they landed. */
        int ticks;
        boolean dark, away;
        /** Whether they have survived the fight, and the fight while it goes on (not saved: it starts over). */
        boolean survived;
        ColossusFight fight;
        /** Ticks to leave of the fight's phase, as the command said; {@link #RISE_NOW}, {@link #GRAB_NOW}: on to the second or third; otherwise below 0, it has not. */
        int skipTo = -1;
        /** When dying: of what (not saved; null for the colossus), and whether they went down on their back. */
        DamageSource killer;
        boolean onBack;

        Session(int slot) {
            this.slot = slot;
        }
    }

    /**
     * The arena's shape as of now (DepthsShape): an arena built to another is left where it is, empty, and one of this
     * shape built elsewhere, as it is cheaper than clearing out what the old one had where the new one has nothing.
     */
    private static final int ARENA_VERSION = 3;

    /** What is left of a colossus: where, and the time till it has rebuilt itself (ticks); below 0 while it has no core. */
    private static final class Wreck {
        final StormShape at;
        long rebuilds;
        /** Whether the core it has been given is a Sunheart. */
        boolean sunheart;

        Wreck(StormShape at, long rebuilds) {
            this.at = at;
            this.rebuilds = rebuilds;
        }

        float built() {
            return rebuilds < 0 ? 0 : 1 - rebuilds / (float) REBUILDS;
        }

        int days() {
            return (int) ((rebuilds + Level.TICKS_PER_DAY - 1) / Level.TICKS_PER_DAY);
        }
    }

    /** How long a colossus takes to rebuild itself once it has a core again: 50 days, by the world's clock (nights slept through count). */
    private static final int REBUILD_DAYS = 50;
    private static final long REBUILDS = (long) REBUILD_DAYS * Level.TICKS_PER_DAY;
    /** Marks the box where a core can be put back in; and how big that is, and from how near one is told of it. */
    private static final String SOCKET_TAG = ShatteredIslands.MOD_ID + "_colossus_socket";
    private static final float SOCKET_BOX = 2.2f;
    private static final double SOCKET_NEAR = 7;

    private static final class Slot {
        final BlockPos middle;
        boolean built;
        final int version;
        /** Where the last phase's storm has torn its city away, till that is mended; null if nowhere. */
        StormShape torn;
        /** Whether nothing is in the way of a storm that rises there (not saved), by that place. */
        final Map<Long, Boolean> open = new HashMap<>();

        Slot(BlockPos middle, boolean built, int version) {
            this.middle = middle;
            this.built = built;
            this.version = version;
        }

        /** Whether it is of the arena's shape as of now; if not, it is not used again. */
        boolean current() {
            return version == ARENA_VERSION;
        }
    }

    // Saved: the island's middle (null before it is placed), its quarter turns and whether it is done;
    // the arenas; and who is in which.
    private BlockPos island;
    private int quarters;
    private boolean islandBuilt;
    private final List<Slot> slots = new ArrayList<>();
    private final Map<UUID, Session> sessions = new HashMap<>();
    /** Who has beaten the colossus, and what is left of it in their arena; until that has rebuilt itself, their compasses do not lead to it, and they do not hear it. */
    private final Map<UUID, Wreck> beaten = new HashMap<>();
    /** Whose colossus runs on a Sunheart since it has rebuilt itself: that burns up as they beat it, and leaves them no core. */
    private final Set<UUID> sunhearts = new HashSet<>();
    // Not saved.
    private final DayClock clock = new DayClock();
    private Job islandJob;
    /** What is being done to the arenas' blocks, one thing after another. */
    private final Map<Integer, java.util.ArrayDeque<Job>> slotJobs = new HashMap<>();
    private final Set<UUID> asked = new HashSet<>();
    /** Players to bring to the island once it is built (the visit command). */
    private final Set<UUID> visitors = new HashSet<>();

    /** The arena's blocks, worked out once, off the main thread; and those of it flattened. */
    private static CompletableFuture<DepthsBlocks> arenaBlocks, flatBlocks;

    private Descent() {}

    // ---- Saving ----

    private static Descent get(ServerLevel sky) {
        return sky.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(Descent::new, Descent::load), ShatteredIslands.MOD_ID + "_descent");
    }

    private static Descent load(CompoundTag tag, HolderLookup.Provider registries) {
        Descent descent = new Descent();
        if (tag.contains("island")) {
            descent.island = BlockPos.of(tag.getLong("island"));
            descent.quarters = tag.getInt("quarters");
            descent.islandBuilt = tag.getBoolean("island_built");
        }
        for (Tag each : tag.getList("slots", Tag.TAG_COMPOUND)) {
            CompoundTag slot = (CompoundTag) each;
            Slot loaded = new Slot(BlockPos.of(slot.getLong("middle")), slot.getBoolean("built"), slot.getInt("version"));
            loaded.torn = slot.contains("torn_x") ? new StormShape(slot.getInt("torn_x"), slot.getInt("torn_z")) : null;
            descent.slots.add(loaded);
        }
        for (Tag each : tag.getList("sessions", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) each;
            int slot = saved.getInt("slot");
            if (slot >= 0 && slot < descent.slots.size()) {
                Session session = new Session(slot);
                session.stage = Stage.INSIDE;
                session.survived = saved.getBoolean("survived");
                if (saved.getBoolean("dying")) {
                    session.stage = Stage.DYING;
                }
                descent.sessions.put(saved.getUUID("player"), session);
            }
        }
        for (Tag each : tag.getList("beaten", Tag.TAG_INT_ARRAY)) {
            // From before anything was left of it: where it would most likely have been.
            descent.beaten.put(net.minecraft.nbt.NbtUtils.loadUUID(each), new Wreck(StormShape.at(HuntPlace.FIRST), -1));
        }
        for (Tag each : tag.getList("remains", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) each;
            Wreck wreck = new Wreck(new StormShape(saved.getInt("x"), saved.getInt("z")),
                    saved.contains("rebuilds") ? saved.getLong("rebuilds") : -1);
            wreck.sunheart = saved.getBoolean("sunheart");
            descent.beaten.put(saved.getUUID("player"), wreck);
        }
        for (Tag each : tag.getList("sunhearts", Tag.TAG_INT_ARRAY)) {
            descent.sunhearts.add(net.minecraft.nbt.NbtUtils.loadUUID(each));
        }
        return descent;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (island != null) {
            tag.putLong("island", island.asLong());
            tag.putInt("quarters", quarters);
            tag.putBoolean("island_built", islandBuilt);
        }
        ListTag savedSlots = new ListTag();
        for (Slot slot : slots) {
            CompoundTag saved = new CompoundTag();
            saved.putLong("middle", slot.middle.asLong());
            saved.putBoolean("built", slot.built);
            saved.putInt("version", slot.version);
            if (slot.torn != null) {
                saved.putInt("torn_x", slot.torn.x);
                saved.putInt("torn_z", slot.torn.z);
            }
            savedSlots.add(saved);
        }
        tag.put("slots", savedSlots);
        ListTag savedSessions = new ListTag();
        sessions.forEach((player, session) -> {
            if (!session.stage.arriving()) {  // a fall is not taken up again
                CompoundTag saved = new CompoundTag();
                saved.putUUID("player", player);
                saved.putInt("slot", session.slot);
                saved.putBoolean("survived", session.survived);
                saved.putBoolean("dying", session.stage.dying());
                savedSessions.add(saved);
            }
        });
        tag.put("sessions", savedSessions);
        ListTag savedBeaten = new ListTag();
        beaten.forEach((player, wreck) -> {
            CompoundTag saved = new CompoundTag();
            saved.putUUID("player", player);
            saved.putInt("x", wreck.at.x);
            saved.putInt("z", wreck.at.z);
            saved.putLong("rebuilds", wreck.rebuilds);
            saved.putBoolean("sunheart", wreck.sunheart);
            savedBeaten.add(saved);
        });
        tag.put("remains", savedBeaten);
        ListTag savedSunhearts = new ListTag();
        sunhearts.forEach(player -> savedSunhearts.add(net.minecraft.nbt.NbtUtils.createUUID(player)));
        tag.put("sunhearts", savedSunhearts);
        return tag;
    }

    // ---- Events ----

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Descent::onServerTick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> arenaBlocks = flatBlocks = null);
        NeoForge.EVENT_BUS.addListener(Descent::onLoggedIn);
        NeoForge.EVENT_BUS.addListener(Descent::onLoggedOut);
        NeoForge.EVENT_BUS.addListener(Descent::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Descent::onDeadlyBlow);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Descent::onDeath);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Descent::onDrops);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Descent::onDamage);
        NeoForge.EVENT_BUS.addListener(Descent::onEntityTick);
        NeoForge.EVENT_BUS.addListener(Descent::onAttack);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Descent::onClickManipulator);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Descent::onClickCore);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Descent::onClickSocket);
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent event) -> keepStorm(event, event.getPlayer()));
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent event) -> keepStorm(event, event.getEntity()));
        // With the manipulator in their hands, a player has none left for anything else.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteract event) -> handsFull(event, event.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteractSpecific event) -> handsFull(event, event.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickBlock event) -> handsFull(event, event.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickItem event) -> handsFull(event, event.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.LeftClickBlock event) -> handsFull(event, event.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) -> handsFull(event, event.getEntity()));
        // The Depths stay as they are.
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent event) -> keep(event, event.getLevel(), event.getPos(), event.getPlayer()));
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent event) -> keep(event, event.getLevel(), event.getPos(), event.getEntity()));
        NeoForge.EVENT_BUS.addListener((BlockEvent.BlockToolModificationEvent event) -> keep(event, event.getLevel(), event.getPos(), event.getPlayer()));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem event) -> {
            // Buckets: what they pour is no block placed.
            if (event.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem) {
                keep(event, event.getLevel(), event.getPos(), event.getEntity());
            }
        });
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate event) ->
                event.getAffectedBlocks().removeIf(pos -> inDepths(event.getLevel(), pos.getY())));
    }

    private static void keep(ICancellableEvent event, LevelAccessor level, BlockPos pos, Entity who) {
        if (level instanceof Level real && inDepths(real, pos.getY()) && !(who instanceof Player player && player.isCreative())) {
            event.setCanceled(true);
        }
    }

    private static void handsFull(ICancellableEvent event, Player who) {
        if (who instanceof ServerPlayer player && inDepths(player.level(), player.getY())) {
            Session session = get(player.serverLevel()).sessions.get(player.getUUID());
            if (session != null && session.fight != null && session.fight.handsFull()) {
                event.setCanceled(true);
            }
        }
    }

    /** Whether this player is fighting the colossus and not to fly meanwhile, by whatever means (see Wings too). */
    public static boolean grounds(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator() || !player.level().dimension().equals(ShatteredIslands.DIMENSION)) {
            return false;
        }
        Session session = get(player.serverLevel()).sessions.get(player.getUUID());
        return session != null && session.fight != null;
    }

    /** What the storm carries the player with, and what they stand on, stays as it is up there too. */
    private static void keepStorm(ICancellableEvent event, Entity who) {
        if (who instanceof ServerPlayer player && !player.isCreative() && player.level().dimension().equals(ShatteredIslands.DIMENSION)) {
            Session session = get(player.serverLevel()).sessions.get(player.getUUID());
            if (session != null && session.fight != null && session.fight.storming()) {
                event.setCanceled(true);
            }
        }
    }

    /** Right click on the core of a colossus, come down in its wreck (ColossusStorm). */
    private static void onClickCore(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget().getTags().contains(ColossusStorm.CORE_TAG) && event.getEntity() instanceof ServerPlayer player) {
            Session session = get(player.serverLevel()).sessions.get(player.getUUID());
            if (session != null && session.fight != null && session.fight.stormTouched(player, event.getTarget(), false)) {
                event.setCanceled(true);
            }
        }
    }

    /** Right click on the box round the manipulator the colossus has left (ColossusFight#manipulatorClicked). */
    private static void onClickManipulator(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget().getTags().contains(ColossusFight.MANIPULATOR_TAG) && event.getEntity() instanceof ServerPlayer player) {
            Session session = get(player.serverLevel()).sessions.get(player.getUUID());
            if (session != null && session.fight != null && session.fight.manipulatorClicked(player, event.getTarget())) {
                event.setCanceled(true);
            }
        }
    }

    /** True for a height in the Depths, in the Shattered Islands. */
    public static boolean inDepths(Level level, double y) {
        return y < DEPTHS_TOP && level.dimension().equals(ShatteredIslands.DIMENSION);
    }

    /** True while a player is on their way down or in their arena, where the fog's bottom does not catch them. */
    public static boolean has(ServerPlayer player) {
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        return sky != null && get(sky).sessions.containsKey(player.getUUID());
    }

    /** Whether this player has beaten the colossus, and it is still broken. */
    public static boolean hasBeaten(ServerPlayer player) {
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        return sky != null && get(sky).beaten.containsKey(player.getUUID());
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        ServerLevel sky = event.getServer().getLevel(ShatteredIslands.DIMENSION);
        if (sky != null) {
            get(sky).tick(sky);
        }
    }

    private void tick(ServerLevel sky) {
        tickIsland(sky);
        rebuild(sky);
        slotJobs.values().removeIf(jobs -> {
            if (jobs.peek().tick(sky)) {
                jobs.poll().then.run();
                setDirty();
            }
            return jobs.isEmpty();
        });
        for (ServerPlayer player : List.copyOf(sky.getServer().getPlayerList().getPlayers())) {
            Session session = sessions.get(player.getUUID());
            if (session != null) {
                tickSession(sky, player, session);
            } else if (islandBuilt && player.level() == sky && player.isAlive() && !player.isSpectator()) {
                tickBridge(sky, player);
            }
        }
    }

    // ---- Rebuilding ----

    /** The wrecks that have a core again rebuild themselves, wherever their players are. */
    private void rebuild(ServerLevel sky) {
        long passed = clock.passed(sky.getServer());
        List<UUID> whole = new ArrayList<>();
        beaten.forEach((id, wreck) -> {
            if (wreck.rebuilds < 0) {
                return;
            }
            wreck.rebuilds = Math.max(0, wreck.rebuilds - passed);
            setDirty();
            // Not while they are down there with it; and when they are there to hear of it.
            if (wreck.rebuilds == 0 && !sessions.containsKey(id) && sky.getServer().getPlayerList().getPlayer(id) != null) {
                whole.add(id);
            }
        });
        for (UUID id : whole) {
            if (beaten.remove(id).sunheart) {
                sunhearts.add(id);
            }
            ServerPlayer player = sky.getServer().getPlayerList().getPlayer(id);
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Beaten(false));
            player.displayClientMessage(Component.translatable("shatteredislands.colossus.awake").withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC), false);
        }
    }

    /** The player is down there with what is left of it: the box where a core can be put, while there is none, and what to do about that. */
    private void tickWreck(ServerLevel sky, ServerPlayer player, Session session, BlockPos middle) {
        Wreck wreck = beaten.get(player.getUUID());
        StormShape torn = slots.get(session.slot).torn;
        if (session.ticks % 10 != 0 || wreck == null || torn == null || !torn.isAt(wreck.at.x, wreck.at.z)) {
            return;
        }
        Vec3 socket = Vec3.atBottomCenterOf(middle).add(wreck.at.socket());
        List<Entity> boxes = sky.getEntities((Entity) null, AABB.ofSize(socket, 6, 6, 6), entity -> entity.getTags().contains(SOCKET_TAG));
        if (wreck.rebuilds >= 0) {
            boxes.forEach(Entity::discard);
        } else if (boxes.isEmpty()) {
            ColossusFight.box(sky, socket.subtract(0, SOCKET_BOX / 2, 0), SOCKET_BOX, SOCKET_TAG);
        }
        if (player.getEyePosition().distanceTo(socket) < SOCKET_NEAR) {
            Component line;
            if (wreck.rebuilds == 0) {
                line = Component.translatable("shatteredislands.colossus.rebuild.done");
            } else if (wreck.rebuilds > 0) {
                line = Component.translatable("shatteredislands.colossus.rebuild.left", wreck.days());
            } else {
                // The Sunheart is not spoken of to who does not know of it yet.
                boolean knows = Discovery.has(player, Discovery.HEART);
                line = Component.translatable("shatteredislands.colossus.rebuild.hint" + (knows ? ".heart" : ""), Component.keybind("key.use"));
            }
            player.displayClientMessage(line, true);
        }
    }

    /** Right click where the core of a wreck was, with another: its own, or a Sunheart. */
    private static void onClickSocket(PlayerInteractEvent.EntityInteract event) {
        if (!event.getTarget().getTags().contains(SOCKET_TAG) || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack held = event.getItemStack();
        if (player.isSpectator() || !held.is(DepthsItems.COLOSSUS_CORE.get()) && !held.is(Wings.SUNHEART.get())) {
            return;
        }
        ServerLevel sky = player.serverLevel();
        Descent descent = get(sky);
        Session session = descent.sessions.get(player.getUUID());
        Wreck wreck = descent.beaten.get(player.getUUID());
        if (session == null || session.stage != Stage.INSIDE || !session.survived || wreck == null || wreck.rebuilds >= 0) {
            return;
        }
        event.setCanceled(true);
        wreck.sunheart = held.is(Wings.SUNHEART.get());
        held.consume(1, player);
        wreck.rebuilds = REBUILDS;
        descent.setDirty();
        Vec3 at = event.getTarget().position().add(0, SOCKET_BOX / 2, 0);
        event.getTarget().discard();
        sky.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2, 0.5f);
        sky.playSound(null, at.x, at.y, at.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.5f, 0.6f);
        sky.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 50, 0.6, 0.6, 0.6, 0.4);
        descent.tellRemains(player, session);
        ColossusStorm.say(player, "rebuild", REBUILD_DAYS);
    }

    // ---- The island ----

    private void tickIsland(ServerLevel sky) {
        if (islandJob != null) {
            if (islandJob.tick(sky)) {
                islandJob = null;
                islandBuilt = true;
                setDirty();
            }
            return;
        }
        if (islandBuilt) {
            if (!visitors.isEmpty()) {
                for (UUID id : visitors) {
                    ServerPlayer player = sky.getServer().getPlayerList().getPlayer(id);
                    if (player != null && !sessions.containsKey(id)) {
                        toIsland(sky, player);
                    }
                }
                visitors.clear();
            }
            return;
        }
        BlockPos spot = StaticSpot.appearedAt(sky);
        if (spot == null) {
            return;
        }
        if (island == null) {
            quarters = Math.floorMod(sky.getSeed() ^ spot.asLong(), 4);
            // The bridge's end is in the middle of the opening, right above where they will land.
            Vec3 back = ahead().scale(-JUMP_FROM);
            island = freeHeight(sky, spot.offset((int) back.x, 0, (int) back.z));
            setDirty();
        }
        int reach = DepthsShape.BRIDGE_END + 18;
        islandJob = new Job(CompletableFuture.completedFuture(new DepthsBlocks(DepthsShape::island, quarters)), island,
                new AABB(island).inflate(reach, 0, reach), true, PLACED_PER_TICK, 0, () -> { });
    }

    /** The lowest height over the fog, at {@code spot}, where no other island is in the way. */
    private static BlockPos freeHeight(ServerLevel sky, BlockPos spot) {
        int lowest = (int) FogFloor.TOP + 16;
        if (!(sky.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return spot.atY(lowest);
        }
        RandomState random = sky.getChunkSource().randomState();
        int reach = DepthsShape.BRIDGE_END + 8;
        for (int y = lowest; y < 290; y += 4) {
            int at = y;
            boolean free = true;
            for (int dx = -reach; dx <= reach && free; dx += 4) {
                for (int dz = -reach; dz <= reach && free; dz += 4) {
                    free = generator.columns(spot.getX() + dx, spot.getZ() + dz, random).stream()
                            .noneMatch(land -> land.bottom() <= at + 14 && land.top() >= at - 18);
                }
            }
            if (free) {
                return spot.atY(y);
            }
        }
        return spot.atY(lowest);
    }

    /** The bridge's direction, as a step in x and z. */
    private Vec3 ahead() {
        return switch (quarters) {
            case 0 -> new Vec3(1, 0, 0);
            case 1 -> new Vec3(0, 0, 1);
            case 2 -> new Vec3(-1, 0, 0);
            default -> new Vec3(0, 0, -1);
        };
    }

    /** Where one's feet are on the bridge's last whole step. */
    private Vec3 bridgeEnd() {
        return Vec3.atBottomCenterOf(island).add(ahead().scale(JUMP_FROM));
    }

    private DescentPayloads.Arena arena(Optional<BlockPos> middle, boolean landing) {
        return new DescentPayloads.Arena(middle, landing, island == null ? 0 : island.getY() - FLOOR, quarters);
    }

    private float bridgeYaw() {
        Vec3 ahead = ahead();
        return (float) (Mth.atan2(-ahead.x, ahead.z) * Mth.RAD_TO_DEG);
    }

    private void toIsland(ServerLevel sky, ServerPlayer player) {
        player.stopRiding();
        Vec3 at = Vec3.atBottomCenterOf(island);
        player.teleportTo(sky, at.x, at.y, at.z, bridgeYaw(), 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
    }

    /** Someone near the island: readies an arena for them, and asks them at the bridge's end. */
    private void tickBridge(ServerLevel sky, ServerPlayer player) {
        double off = player.position().distanceTo(Vec3.atBottomCenterOf(island));
        if (off > READY_WITHIN) {
            asked.remove(player.getUUID());
            return;
        }
        ready(sky, freeSlot(sky));
        double from = player.position().distanceTo(bridgeEnd());
        if (from > ASK_AGAIN) {
            asked.remove(player.getUUID());
        } else if (from < ASK_WITHIN && asked.add(player.getUUID())) {
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Ask(false));
        }
    }

    // ---- Arenas ----

    /** An arena nobody is in, found room for if there is none; only marked, not built. */
    private int freeSlot(ServerLevel sky) {
        Set<Integer> taken = new HashSet<>();
        sessions.values().forEach(session -> taken.add(session.slot));
        for (int i = 0; i < slots.size(); i++) {
            // The first is under the bridge, whatever is over it; the others are chosen (see room).
            if (!taken.contains(i) && slots.get(i).current() && (i > 0 || stormClear(sky, slots.get(i)))) {
                return i;
            }
        }
        setDirty();
        if (slots.isEmpty()) {
            slots.add(new Slot(BlockPos.containing(bridgeEnd()).atY(FLOOR), false, ARENA_VERSION));
            if (stormClear(sky, slots.get(0))) {
                return 0;
            }
        }
        slots.add(new Slot(room(sky), false, ARENA_VERSION));
        return slots.size() - 1;
    }

    /** A place for another arena: under the fog, far from the others, if possible with no island above to shade it. */
    private BlockPos room(ServerLevel sky) {
        BlockPos first = slots.get(0).middle;
        BlockPos fallback = null;
        for (int ring = 1; ring < 64; ring++) {
            for (int i = -ring; i <= ring; i++) {
                for (int j = -ring; j <= ring; j++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != ring) {
                        continue;
                    }
                    BlockPos at = new BlockPos(first.getX() + i * 160, FLOOR, first.getZ() + j * 160);
                    if (Math.hypot(at.getX(), at.getZ()) < FROM_MIDDLE
                            || slots.stream().anyMatch(slot -> slot.middle.distSqr(at) < (double) APART * APART)
                            || !sky.getWorldBorder().isWithinBounds(area(at))) {
                        continue;
                    }
                    if (!stormClear(sky, new Slot(at, false, ARENA_VERSION))) {
                        continue;
                    }
                    if (openAbove(sky, at)) {
                        return at;
                    }
                    if (fallback == null) {
                        fallback = at;
                    }
                }
            }
            if (fallback != null && ring > 12) {
                return fallback;
            }
        }
        return fallback != null ? fallback : first.offset(APART * slots.size(), 0, 0);
    }

    private static boolean openAbove(ServerLevel sky, BlockPos at) {
        if (!(sky.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return true;
        }
        RandomState random = sky.getChunkSource().randomState();
        for (int dx = -REACH; dx <= REACH; dx += 16) {
            for (int dz = -REACH; dz <= REACH; dz += 16) {
                if (!generator.columns(at.getX() + dx, at.getZ() + dz, random).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether there is no island where the storm comes up through the fog, nor where its end is watched from. */
    private static boolean stormClear(ServerLevel sky, Slot slot) {
        return stormClear(sky, slot, StormShape.at(HuntPlace.FIRST));
    }

    private static boolean stormClear(ServerLevel sky, Slot slot, StormShape storm) {
        return slot.open.computeIfAbsent(BlockPos.asLong(storm.x, 0, storm.z), key -> {
            if (sky.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator) {
                RandomState random = sky.getChunkSource().randomState();
                int x = slot.middle.getX(), z = slot.middle.getZ(), out = 32, view = StormShape.VIEW_HALF + 3;
                for (int dx = -out; dx <= out; dx += 4) {
                    for (int dz = -out; dz <= out; dz += 4) {
                        if (!generator.columns(x + storm.x + dx, z + storm.z + dz, random).isEmpty()) {
                            return false;
                        }
                    }
                }
                for (int dx = -view; dx <= view; dx += 2) {
                    for (int dz = -view; dz <= view; dz += 2) {
                        if (!generator.columns(x + (int) storm.view.x + dx, z + (int) storm.view.z + dz, random).isEmpty()) {
                            return false;
                        }
                    }
                }
            }
            return true;
        });
    }

    private static AABB area(BlockPos middle) {
        return new AABB(middle.getX() - REACH, -128, middle.getZ() - REACH_BACK,
                middle.getX() + REACH, DEPTHS_TOP, middle.getZ() + REACH);
    }

    private static List<ChunkPos> chunks(AABB area) {
        return ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(area.minX, 0, area.minZ)),
                new ChunkPos(BlockPos.containing(area.maxX, 0, area.maxZ))).toList();
    }

    private void hold(ServerLevel sky, Session session, boolean hold) {
        for (ChunkPos pos : chunks(area(slots.get(session.slot).middle))) {
            if (hold) {
                sky.getChunkSource().addRegionTicket(HOLD, pos, 1, pos);
            } else {
                sky.getChunkSource().removeRegionTicket(HOLD, pos, 1, pos);
            }
        }
    }

    /** True once an arena is built and all of it is loaded, with whatever was left in it. */
    private boolean isReady(ServerLevel sky, int slot) {
        return slots.get(slot).built && !slotJobs.containsKey(slot) && chunks(area(slots.get(slot).middle)).stream().allMatch(pos ->
                sky.getChunkSource().getChunkNow(pos.x, pos.z) != null && sky.areEntitiesLoaded(pos.toLong()));
    }

    /** Starts building an arena if it is not built nor being built. */
    private void ready(ServerLevel sky, int slot) {
        if (slots.get(slot).built || slotJobs.containsKey(slot)) {
            return;
        }
        if (arenaBlocks == null) {
            arenaBlocks = CompletableFuture.supplyAsync(() -> new DepthsBlocks(DepthsShape::arena, 0), net.minecraft.Util.backgroundExecutor());
        }
        BlockPos middle = slots.get(slot).middle;
        queue(slot, new Job(arenaBlocks, middle, area(middle), false, PLACED_PER_TICK, 0, () -> slots.get(slot).built = true));
    }

    private void queue(int slot, Job job) {
        slotJobs.computeIfAbsent(slot, key -> new java.util.ArrayDeque<>()).add(job);
    }

    /** How long the storm takes to tear the city away, and until it begins (ticks). */
    private static final int TEARS = 110, TEARS_FROM = StormShape.RISES + 20;

    /** Tears the city away where the storm rises (DepthsShape#torn); slowly, as it is seen to, or at once. */
    private void tear(int number, StormShape storm, boolean slowly) {
        Slot slot = slots.get(number);
        if (slot.torn != null && !slot.torn.isAt(storm.x, storm.z)) {
            mend(number);
        }
        slot.torn = storm;
        setDirty();
        queue(number, new Job(CompletableFuture.supplyAsync(() -> new DepthsBlocks(sink -> DepthsShape.torn(sink, storm::tears, storm.x, storm.z), 0),
                net.minecraft.Util.backgroundExecutor()), slot.middle, around(slot.middle, storm), false, slowly ? 0 : PLACED_PER_TICK, slowly ? TEARS_FROM : 0, () -> { }));
    }

    /** Puts back what a storm has torn away in an arena, if one has. */
    private void mend(int number) {
        Slot slot = slots.get(number);
        StormShape storm = slot.torn;
        if (storm != null) {
            queue(number, new Job(CompletableFuture.supplyAsync(() -> new DepthsBlocks(sink -> DepthsShape.mended(sink, storm::tears), 0),
                    net.minecraft.Util.backgroundExecutor()), slot.middle, around(slot.middle, storm), false, PLACED_PER_TICK, 0, () -> {
                // While that storm's end is still being watched, what carries the player is yet to be taken away.
                if (slot.torn == storm && sessions.values().stream().noneMatch(session -> session.slot == number && session.fight != null && session.fight.storming())) {
                    slot.torn = null;
                }
            }));
        }
    }

    /** All that a storm there tears away. */
    private static AABB around(BlockPos middle, StormShape storm) {
        int second = DepthsShape.SECOND_Z, out = StormShape.TORN + 1;
        return new AABB(middle.offset(Math.min(0, storm.x) - out, 0, Math.min(second, storm.z) - out)).minmax(
                new AABB(middle.offset(Math.max(0, storm.x) + out, 0, Math.max(second, storm.z) + out)));
    }

    /** Places a shape's blocks a few at a time, once every chunk under it is there. */
    private static final class Job {
        private final CompletableFuture<DepthsBlocks> blocks;
        private final BlockPos middle;
        private final List<ChunkPos> chunks;
        private final boolean clouds;
        /** How many blocks a tick (0: all of them within {@link #TEARS}); how long it waits; and what comes once it is done. */
        private final int fast;
        private int waits;
        final Runnable then;
        private boolean ticketed;
        private int next;

        /** @param clearClouds whether to blow the clouds away from around it */
        Job(CompletableFuture<DepthsBlocks> blocks, BlockPos middle, AABB area, boolean clearClouds, int fast, int waits, Runnable then) {
            this.fast = fast;
            this.waits = waits;
            this.then = then;
            this.blocks = blocks;
            this.middle = middle;
            this.clouds = clearClouds;
            this.chunks = Descent.chunks(area);
        }

        /** @return true once it is done */
        boolean tick(ServerLevel sky) {
            if (!ticketed) {
                ticketed = true;
                chunks.forEach(pos -> sky.getChunkSource().addRegionTicket(TICKET, pos, 1, pos));
            }
            if (--waits >= 0 || !blocks.isDone() || next == 0
                    && chunks.stream().anyMatch(pos -> sky.getChunkSource().getChunkNow(pos.x, pos.z) == null)) {
                return false;
            }
            if (next == 0 && clouds) {
                clearClouds(sky);
            }
            DepthsBlocks all = blocks.join();
            int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
            for (int end = Math.min(all.size(), next + (fast > 0 ? fast : all.size() / TEARS + 1)); next < end; next++) {
                sky.setBlock(all.place(next, middle), all.state(next), flags);
            }
            if (next < all.size()) {
                return false;
            }
            // Walls join up with what is beside them.
            for (int i = 0; i < all.size(); i++) {
                if (all.state(i).getBlock() instanceof net.minecraft.world.level.block.WallBlock) {
                    BlockPos pos = all.place(i, middle);
                    sky.setBlock(pos, Block.updateFromNeighbourShapes(all.state(i), sky, pos), flags);
                }
            }
            chunks.forEach(pos -> sky.getChunkSource().removeRegionTicket(TICKET, pos, 1, pos));
            return true;
        }

        private void clearClouds(ServerLevel sky) {
            int reach = DepthsShape.BRIDGE_END + 10;
            for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-reach, -14, -reach), middle.offset(reach, 14, reach))) {
                if (sky.getBlockState(pos).is(com.example.shatteredislands.ModBlocks.CLOUD.get())) {
                    sky.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    // ---- A descent ----

    /** From the client, see {@link Tell}. Nothing it says is taken on trust. */
    public static void told(ServerPlayer player, Tell tell) {
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        if (sky == null || !player.isAlive()) {
            return;
        }
        Descent descent = get(sky);
        Session session = descent.sessions.get(player.getUUID());
        switch (tell.what()) {
            case Tell.JUMP -> {
                if (session == null && descent.islandBuilt && player.level() == sky && !player.isSpectator()
                        && player.position().distanceTo(descent.bridgeEnd()) < ASK_AGAIN) {
                    descent.jump(sky, player);
                }
            }
            case Tell.LEAVE -> {
                if (session != null && session.stage == Stage.INSIDE && session.survived
                        && player.position().distanceTo(Vec3.atBottomCenterOf(descent.slots.get(session.slot).middle)) < LEAVE_AGAIN) {
                    descent.leave(sky, player);
                }
            }
            case Tell.DARK -> {
                if (session != null) {
                    session.dark = true;
                }
            }
            case Tell.DONE -> {
                if (session != null && session.stage == Stage.LANDING) {
                    descent.landed(sky, session);
                } else if (session != null && session.stage == Stage.RISEN) {
                    descent.perish(sky, player, session);
                }
            }
            case Tell.GONE -> {
                if (session != null && session.stage == Stage.DYING) {
                    descent.rise(sky, player, session);
                }
            }
            case Tell.HOLD, Tell.RELEASE -> {
                if (session != null && session.stage == Stage.INSIDE && session.fight != null) {
                    session.fight.grip(player, tell.what() == Tell.HOLD);
                }
            }
            default -> { }
        }
    }

    private void jump(ServerLevel sky, ServerPlayer player) {
        int slot = freeSlot(sky);
        Session session = new Session(slot);
        sessions.put(player.getUUID(), session);
        hold(sky, session, true);
        setDirty();
        ready(sky, slot);
        Wreck wreck = beaten.get(player.getUUID());
        if (wreck == null) {
            mend(slot);
        } else {
            // Nobody to fight any more: the arena as they left it.
            StormShape remains = wreck.at;
            session.survived = true;
            if (slots.get(slot).torn == null || !slots.get(slot).torn.isAt(remains.x, remains.z)) {
                flatten(slot);
                tear(slot, remains, false);
            }
        }
        asked.remove(player.getUUID());
        player.stopRiding();
        if (player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Jump(BlockPos.containing(bridgeEnd()), bridgeYaw()));
    }

    private void tickSession(ServerLevel sky, ServerPlayer player, Session session) {
        if (!player.isAlive()) {
            return;  // onDeath has ended it, or is about to
        }
        if (player.level() != sky) {
            end(sky, player, session);
            return;
        }
        session.ticks++;
        BlockPos middle = slots.get(session.slot).middle;
        if (session.stage != Stage.INSIDE || session.fight != null && (session.fight.rising() || session.fight.grabbing())
                || grounds(player)) {
            // No flying while a cutscene has them, creative's or the wings'; nor, but for creative's, in all of the fight.
            if (player.getAbilities().flying) {
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
        }
        if (session.stage != Stage.INSIDE) {
            // The cutscene moves them: neither the fall nor hanging in the air counts.
            player.resetFallDistance();
            ((ServerGamePacketListenerAccessor) player.connection).shatteredislands$setAboveGroundTickCount(0);
        }
        switch (session.stage) {
            case FALLING -> {
                if (session.dark && isReady(sky, session.slot)) {
                    clear(sky, slots.get(session.slot));
                    player.teleportTo(sky, middle.getX() + 0.5, middle.getY() + DROP, middle.getZ() + 0.5, 180, 0);
                    player.setDeltaMovement(Vec3.ZERO);
                    if (session.survived) {
                        ColossusStorm.lay(sky, middle, slots.get(session.slot).torn);
                    } else {
                        spawnColossus(sky, middle);
                    }
                    session.stage = Stage.LANDING;
                    session.ticks = 0;
                    PacketDistributor.sendToPlayer(player, arena(Optional.of(middle), true));
                    tellRemains(player, session);
                } else if (session.ticks > FALL_TIMEOUT) {
                    leave(sky, player);
                }
            }
            case LANDING -> {
                if (session.ticks > LANDING_TIMEOUT) {
                    Vec3 at = Vec3.atBottomCenterOf(middle);
                    player.teleportTo(sky, at.x, at.y, at.z, 180, 0);
                    landed(sky, session);
                }
            }
            case INSIDE -> {
                if (!session.survived) {
                    // The plaza; in the second phase, the flattened ruins round where the colossus landed.
                    boolean outside = session.fight != null && session.fight.outside();
                    Vec3 arena = ColossusStrike.arenaMiddle(outside);
                    if (session.fight == null || !session.fight.storming()) {  // that holds them itself (ColossusStorm)
                        contain(sky, player, middle, Math.hypot(player.getX() - middle.getX() - 0.5 - arena.x, player.getZ() - middle.getZ() - 0.5 - arena.z),
                                ColossusStrike.arenaBound(outside), arena);
                    }
                    fight(sky, player, session, middle);
                    return;
                }
                tickWreck(sky, player, session, middle);
                double x = player.getX() - middle.getX() - 0.5, z = player.getZ() - middle.getZ() - 0.5;
                StormShape torn = slots.get(session.slot).torn;
                contain(sky, player, middle, DepthsShape.BOUND + Math.min(DepthsShape.beyond(x, z, torn != null), torn == null ? 1000 : torn.past(x, z)),
                        DepthsShape.BOUND, Vec3.ZERO);
                double from = player.position().distanceTo(Vec3.atBottomCenterOf(middle));
                if (from > LEAVE_AGAIN) {
                    session.away = true;
                } else if (session.away && from < LEAVE_WITHIN) {
                    session.away = false;
                    PacketDistributor.sendToPlayer(player, new DescentPayloads.Ask(true));
                }
            }
            case DYING -> {
                if (session.ticks > DYING_TIMEOUT) {
                    rise(sky, player, session);
                }
            }
            case RISEN -> {
                if (session.ticks > RISEN_TIMEOUT) {
                    perish(sky, player, session);
                }
            }
        }
    }

    /** For {@link Session#skipTo}: on to the second phase, the colossus coming out of its cave. */
    private static final int RISE_NOW = -2;
    /** And on to the third, the player picking up the manipulator. */
    private static final int GRAB_NOW = -3;
    /** And on to the storm; {@code STORM_NOW - n}: with n ticks of it left. */
    private static final int STORM_NOW = -10;

    private void fight(ServerLevel sky, ServerPlayer player, Session session, BlockPos middle) {
        RelicColossus colossus = null;
        for (RelicColossus each : colossi(sky, middle)) {
            colossus = each;
            each.setInvulnerable(true);
        }
        if (session.fight == null) {
            int slot = session.slot;
            if (colossus == null) {
                // Beaten before, and fought over again (the command): it is back, and the city stands.
                clear(sky, slots.get(slot));
                mend(slot);
                spawnColossus(sky, middle);
                colossi(sky, middle).forEach(each -> each.setHidden(false));
            }
            session.fight = new ColossusFight(sky, middle, player, sunhearts.contains(player.getUUID()), new ColossusFight.Ground() {
                @Override
                public void flatten() {
                    Descent.this.flatten(slot);
                }

                @Override
                public void tear(StormShape storm) {
                    Descent.this.tear(slot, storm, true);
                }

                @Override
                public void mend() {
                    Descent.this.mend(slot);
                }

                @Override
                public boolean open(StormShape storm) {
                    return stormClear(sky, slots.get(slot), storm);
                }
            });
            flattened();
            // Every fight begins with it in its cave, even if it had come out before it was broken off.
            Vec3 lair = Vec3.atBottomCenterOf(middle).add(0, 0, DepthsShape.LAIR_Z);
            colossi(sky, middle).forEach(each -> place(each, lair));
        }
        if (session.skipTo == RISE_NOW) {
            session.fight.rise(player);
            session.skipTo = -1;
        } else if (session.skipTo == GRAB_NOW) {
            session.fight.grabNow(player);
            session.skipTo = -1;
        } else if (session.skipTo <= STORM_NOW) {
            session.fight.stormNow(player, session.skipTo == STORM_NOW ? -1 : STORM_NOW - session.skipTo);
            session.skipTo = -1;
        } else if (session.skipTo >= 0) {
            session.fight.skipTo(player, session.skipTo);
            session.skipTo = -1;
        }
        if (session.fight.tick(player, colossus)) {
            // They are down there with what is left of it; the way up is where they once landed.
            var owed = session.fight.owed();
            boolean burnt = sunhearts.contains(player.getUUID());
            won(player, session);
            endFight(session);
            session.away = true;
            tellRemains(player, session);
            colossi(sky, middle).forEach(net.minecraft.world.entity.Entity::discard);
            if (!owed.isEmpty()) {
                player.drop(owed, false);
            }
            player.displayClientMessage(Component.translatable("shatteredislands.colossus.thrown" + (burnt ? ".sunheart" : "")), false);
        }
    }

    /** They have beaten it, whatever comes now. */
    private void won(ServerPlayer player, Session session) {
        session.survived = true;
        beaten.put(player.getUUID(), new Wreck(session.fight.shape(), -1));
        sunhearts.remove(player.getUUID());
        setDirty();
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Beaten(true));
    }

    /** Where in their arena what is left of the colossus lies, if it does. */
    private void tellRemains(ServerPlayer player, Session session) {
        StormShape torn = slots.get(session.slot).torn;
        if (session.survived && torn != null) {
            Wreck wreck = beaten.get(player.getUUID());
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Remains(torn.x, torn.z, wreck != null && wreck.rebuilds >= 0, wreck == null ? 0 : wreck.built()));
        }
    }

    /** Puts the colossus there, looking out of the cave. */
    private static void place(RelicColossus colossus, Vec3 at) {
        place(colossus, at, 0);
    }

    private static void place(RelicColossus colossus, Vec3 at, float yaw) {
        colossus.moveTo(at.x, at.y, at.z, yaw, 0);
        colossus.setYBodyRot(yaw);
        colossus.setYHeadRot(yaw);
    }

    /** The colossus has landed in the ruins of this arena: they are flattened round it, for good. */
    private void flatten(int slot) {
        BlockPos middle = slots.get(slot).middle;
        queue(slot, new Job(flattened(), middle, area(middle), false, PLACED_PER_TICK, 0, () -> { }));
    }

    /** The blocks of that, worked out once, off the main thread. */
    private static CompletableFuture<DepthsBlocks> flattened() {
        if (flatBlocks == null) {
            flatBlocks = CompletableFuture.supplyAsync(() -> new DepthsBlocks(DepthsShape::flattened, 0), net.minecraft.Util.backgroundExecutor());
        }
        return flatBlocks;
    }

    /** A player strikes at the box round a colossus' cooling module (ColossusFight#moduleBox): that is a hit on it. */
    private static void onAttack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        var tags = event.getTarget().getTags();
        if (!tags.contains(ColossusFight.MODULE_TAG) && !tags.contains(ColossusStorm.NODE_TAG) && !tags.contains(ColossusStorm.CORE_TAG) || !(event.getTarget().level() instanceof ServerLevel sky)) {
            return;
        }
        event.setCanceled(true);
        for (Session session : get(sky).sessions.values()) {
            if (session.fight != null && (session.fight.moduleStruck(event.getTarget())
                    || event.getEntity() instanceof ServerPlayer player && session.fight.stormTouched(player, event.getTarget(), true))) {
                return;
            }
        }
    }

    /**
     * Something has hit a colossus from {@code from} (RelicColossus#hurt): whether it was the cooling module of one
     * that is being fought (see ColossusFight#moduleHit).
     */
    public static boolean colossusHit(RelicColossus colossus, Vec3 from) {
        if (!(colossus.level() instanceof ServerLevel sky) || !sky.dimension().equals(ShatteredIslands.DIMENSION)) {
            return false;
        }
        for (Session session : get(sky).sessions.values()) {
            if (session.fight != null && session.fight.moduleHit(colossus, from)) {
                return true;
            }
        }
        return false;
    }

    /** The cutscene is over: the player is free, and the colossus out of hiding. */
    private void landed(ServerLevel sky, Session session) {
        session.stage = Stage.INSIDE;
        session.ticks = 0;
        session.away = false;
        setDirty();
        colossi(sky, slots.get(session.slot).middle).forEach(colossus -> colossus.setHidden(false));
        hold(sky, session, false);
    }

    /**
     * Whoever gets out of the arena, by whatever means, is put back inside its bounds (the client holds them too: DepthsView).
     *
     * @param out   how far out they are
     * @param bound how far out they may be
     */
    private static void contain(ServerLevel sky, ServerPlayer player, BlockPos middle, double out, double bound, Vec3 centre) {
        // From the middle of what they are held in (from the arena's).
        double dx = player.getX() - middle.getX() - 0.5 - centre.x, dz = player.getZ() - middle.getZ() - 0.5 - centre.z;
        boolean low = player.getY() < FLOOR - 6;
        if (out <= bound + 4 && player.getY() <= CEILING + 4 && !low) {
            return;
        }
        double shrink = Math.min(1, (bound - 4) / Math.max(1, Math.hypot(dx, dz)));
        boolean far = out > bound + 4 || low;
        double x = middle.getX() + 0.5 + centre.x + (low ? 0 : far ? dx * shrink : dx), z = middle.getZ() + 0.5 + centre.z + (low ? 0 : far ? dz * shrink : dz);
        player.stopRiding();
        player.teleportTo(sky, x, low ? FLOOR : Math.min(CEILING, Math.max(player.getY(), FLOOR + 2)), z, player.getYRot(), player.getXRot());
        player.resetFallDistance();
    }

    private static List<? extends RelicColossus> colossi(ServerLevel sky, BlockPos middle) {
        return sky.getEntities(ModEntities.RELIC_COLOSSUS.get(), area(middle), colossus -> true);
    }

    /** Takes away whatever was left in an arena, but players. */
    private static void clear(ServerLevel sky, Slot slot) {
        sky.getEntities((Entity) null, area(slot.middle), entity -> !(entity instanceof Player)).forEach(Entity::discard);
        if (slot.torn != null) {
            ColossusStorm.sweep(sky, slot.middle, slot.torn);
        }
    }

    private static void spawnColossus(ServerLevel sky, BlockPos middle) {
        RelicColossus colossus = ModEntities.RELIC_COLOSSUS.get().create(sky);
        if (colossus != null) {
            colossus.moveTo(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5 + DepthsShape.LAIR_Z, 0, 0);
            colossus.setYBodyRot(0);
            colossus.setYHeadRot(0);
            colossus.setHidden(true);
            sky.addFreshEntity(colossus);
        }
    }

    // ---- Dying down there ----

    /** The player goes down where they are, instead of dying. */
    private void collapse(ServerPlayer player, Session session, DamageSource killer) {
        endFight(session);
        session.stage = Stage.DYING;
        session.ticks = 0;
        session.killer = killer;
        session.onBack = player.getRandom().nextBoolean();
        setDirty();
        player.setHealth(1);
        player.clearFire();
        player.closeContainer();
        player.stopRiding();
        player.stopFallFlying();
        if (player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Dying(DescentPayloads.Dying.DOWN, session.onBack));
    }

    /** Through the rift, up to the island. */
    private void rise(ServerLevel sky, ServerPlayer player, Session session) {
        session.stage = Stage.RISEN;
        session.ticks = 0;
        clear(sky, slots.get(session.slot));
        toIsland(sky, player);
        sky.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 2.5, player.getZ(), 40, 0.5, 0.2, 0.5, 0.05);
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Dying(DescentPayloads.Dying.UP, session.onBack));
        PacketDistributor.sendToPlayer(player, arena(Optional.empty(), false));
    }

    /** And there they die, of what had killed them down there. */
    private void perish(ServerLevel sky, ServerPlayer player, Session session) {
        sessions.remove(player.getUUID());
        setDirty();
        DamageSource killer = session.killer != null ? session.killer : ColossusFight.damage(sky, null);
        // The game has forgotten the blow by now, and what it would say of it.
        player.getCombatTracker().recordDamage(killer, player.getHealth());
        player.setHealth(0);
        player.die(killer);
        if (player.isAlive()) {
            // Another mod has saved them.
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Dying(DescentPayloads.Dying.OVER, false));
        }
    }

    /** Before any other mod hears of a death: it is put off until they are up on the island. */
    private static void onDeadlyBlow(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        Session session = sky == null || player.level() != sky ? null : get(sky).sessions.get(player.getUUID());
        if (session == null) {
            return;
        }
        if (session.stage == Stage.INSIDE) {
            event.setCanceled(true);
            get(sky).collapse(player, session, event.getSource());
        } else {
            // Killed outright (/kill) in the middle of a cutscene: at once, but up there as well.
            get(sky).leave(sky, player);
        }
    }

    /** Ends a descent and brings the player back up to the island. */
    private void leave(ServerLevel sky, ServerPlayer player) {
        Session session = sessions.get(player.getUUID());
        if (session != null) {
            end(sky, player, session);
        }
        toIsland(sky, player);
    }

    /** Ends a descent, wherever the player is, and frees their arena. */
    private void end(ServerLevel sky, ServerPlayer player, Session session) {
        sessions.remove(player.getUUID());
        setDirty();
        endFight(session);
        if (session.stage != Stage.FALLING) {
            clear(sky, slots.get(session.slot));
        }
        if (session.stage.arriving()) {
            hold(sky, session, false);
        }
        if (session.stage.dying()) {
            PacketDistributor.sendToPlayer(player, new DescentPayloads.Dying(DescentPayloads.Dying.OVER, false));
        }
        PacketDistributor.sendToPlayer(player, arena(Optional.empty(), false));
    }

    private static void endFight(Session session) {
        if (session.fight != null) {
            session.fight.stop();
            session.fight = null;
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        Session session = sky == null ? null : get(sky).sessions.get(player.getUUID());
        if (session != null) {
            get(sky).end(sky, player, session);
        }
    }

    /** What someone who dies down there leaves behind turns up on the island, as nobody can go back for it. */
    private static void onDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && inDepths(player.level(), player.getY())) {
            BlockPos island = get(player.serverLevel()).island;
            if (island != null) {
                event.getDrops().forEach(item -> {
                    item.setPos(island.getX() + 0.5, island.getY() + 0.5, island.getZ() + 0.5);
                    item.setDeltaMovement(Vec3.ZERO);
                    item.setUnlimitedLifetime();
                });
            }
        }
    }

    /** Nothing hurts a player while a cutscene has them. */
    private static void onDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
            Session session = sky == null ? null : get(sky).sessions.get(player.getUUID());
            if (session != null && (session.stage != Stage.INSIDE || session.fight != null && session.fight.untouchable())) {
                event.setCanceled(true);
            }
        }
    }

    /** What falls through the opening from above is lost, as in the void: it does not rain on the arena under it. */
    private static void onEntityTick(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (entity.getY() < LOST_FROM && entity.getY() > LOST_TO && !(entity instanceof Player)
                && entity.level() instanceof ServerLevel level && level.dimension().equals(ShatteredIslands.DIMENSION)
                && entity.getDeltaMovement().y < -0.5 && !entity.hasControllingPassenger()) {
            entity.discard();
        }
    }

    private static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        Session session = sky == null ? null : get(sky).sessions.get(player.getUUID());
        if (session != null && session.stage.dying()) {
            // They left the game while dying: straight up to the island, to die there.
            session.stage = Stage.DYING;
            session.ticks = DYING_TIMEOUT;
        } else if (session != null && session.stage == Stage.INSIDE && !session.survived) {
            // Left in the middle of the fight without being let out (the game stopped short): up on the island.
            get(sky).sessions.remove(player.getUUID());
            get(sky).setDirty();
            clear(sky, get(sky).slots.get(session.slot));
            get(sky).toIsland(sky, player);
            session = null;
        }
        PacketDistributor.sendToPlayer(player, session == null || session.stage.dying() ? new DescentPayloads.Arena(Optional.empty(), false, 0, 0)
                : get(sky).arena(Optional.of(get(sky).slots.get(session.slot).middle), false));
        if (session != null && !session.stage.dying()) {
            get(sky).tellRemains(player, session);
        }
        PacketDistributor.sendToPlayer(player, new DescentPayloads.Beaten(sky != null && get(sky).beaten.containsKey(player.getUUID())));
    }

    /** Leaving the game in the middle of the cutscene or of the fight: back on the island, as if never jumped. */
    private static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel sky = player.server.getLevel(ShatteredIslands.DIMENSION);
        if (sky == null) {
            return;
        }
        Descent descent = get(sky);
        descent.asked.remove(player.getUUID());
        Session session = descent.sessions.get(player.getUUID());
        boolean fighting = session != null && session.stage == Stage.INSIDE && !session.survived;
        var owed = net.minecraft.world.item.ItemStack.EMPTY;
        if (session != null && session.fight != null) {
            if (session.fight.taken()) {
                // On their way down with it: that counts.
                owed = session.fight.owed();
                descent.won(player, session);
            }
            endFight(session);  // it starts over when they are back
        }
        if (session != null && (session.stage.arriving() || fighting)) {
            // In the fall, or in the fight: it is given up, and they are back up on the island.
            descent.sessions.remove(player.getUUID());
            descent.setDirty();
            clear(sky, descent.slots.get(session.slot));
            if (session.stage.arriving()) {
                descent.hold(sky, session, false);
            }
            // Saved after this event.
            Vec3 at = Vec3.atBottomCenterOf(descent.island);
            player.setPos(at.x, at.y, at.z);
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            if (!owed.isEmpty()) {
                player.drop(owed, false);
            }
        }
    }

    // ---- Commands ----

    /**
     * {@code /shatteredislands descent visit}: to the island, once there is one; {@code ... leave}: out of the Depths;
     * {@code ... fight}: the fight over again; {@code ... fight phase <n> [seconds left]}: from that phase on;
     * {@code ... fight end}: to its end, survived.
     */
    private static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ShatteredIslands.MOD_ID)
                .then(Commands.literal("descent")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("visit").executes(context -> visit(context.getSource())))
                        .then(Commands.literal("fight").executes(context -> fightCommand(context.getSource(), 1, -1, false))
                                .then(Commands.literal("phase")
                                        .then(Commands.argument("phase", IntegerArgumentType.integer(1, ColossusFight.PHASES))
                                                .executes(context -> fightCommand(context.getSource(), IntegerArgumentType.getInteger(context, "phase"), -1, true))
                                                .then(Commands.argument("seconds_left", IntegerArgumentType.integer(1, ColossusFight.LENGTH / 20))
                                                        .executes(context -> fightCommand(context.getSource(), IntegerArgumentType.getInteger(context, "phase"),
                                                                IntegerArgumentType.getInteger(context, "seconds_left") * 20, true)))))
                                .then(Commands.literal("end").executes(context -> endCommand(context.getSource()))))
                        .then(Commands.literal("leave").executes(context -> leaveCommand(context.getSource())))));
    }

    private static int visit(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel sky = source.getServer().getLevel(ShatteredIslands.DIMENSION);
        BlockPos spot = sky == null ? null : StaticSpot.placedAt(sky);
        if (spot == null) {
            source.sendFailure(Component.translatable("shatteredislands.descent.no_spot"));
            return 0;
        }
        Descent descent = get(sky);
        if (descent.sessions.containsKey(player.getUUID())) {
            source.sendFailure(Component.translatable("shatteredislands.descent.already"));
            return 0;
        }
        descent.visitors.add(player.getUUID());
        // Generates the place if nobody has been there: the spot appears, and the island is built.
        ChunkPos chunk = new ChunkPos(spot);
        sky.getChunkSource().addRegionTicket(TicketType.PORTAL, chunk, 3, spot);
        source.sendSuccess(() -> Component.translatable("shatteredislands.descent.visiting"), false);
        return 1;
    }

    /** The fight from the beginning of a phase, or from where only {@code left} ticks of it are left if that is not below 0. */
    private static int fightCommand(CommandSourceStack source, int phase, int left, boolean skipping) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel sky = source.getServer().getLevel(ShatteredIslands.DIMENSION);
        Session session = sky == null ? null : get(sky).sessions.get(player.getUUID());
        if (session == null || session.stage != Stage.INSIDE) {
            source.sendFailure(Component.translatable("shatteredislands.descent.not_in"));
            return 0;
        }
        endFight(session);
        session.survived = false;
        get(sky).setDirty();
        if (phase >= 2) {
            // Always from their beginning; but the last can be entered near its end.
            session.skipTo = phase == 2 ? RISE_NOW : phase == 3 ? GRAB_NOW : STORM_NOW - Math.max(0, left);
            Slot slot = get(sky).slots.get(session.slot);
            if (slot.torn != null) {
                ColossusStorm.sweep(sky, slot.middle, slot.torn);
                get(sky).mend(session.slot);
            }
            source.sendSuccess(() -> Component.translatable("shatteredislands.descent.fight." + (phase == 2 ? "rise" : phase == 3 ? "grab" : "storm")), false);
            return 1;
        }
        session.skipTo = left;
        int seconds = (left < 0 ? ColossusFight.LENGTH : left) / 20;
        source.sendSuccess(() -> skipping ? Component.translatable("shatteredislands.descent.fight.phase", phase,
                String.format("%d:%02d", seconds / 60, seconds % 60)) : Component.translatable("shatteredislands.descent.fight"), false);
        return 1;
    }

    private static int endCommand(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel sky = source.getServer().getLevel(ShatteredIslands.DIMENSION);
        Session session = sky == null ? null : get(sky).sessions.get(player.getUUID());
        if (session == null || session.stage != Stage.INSIDE) {
            source.sendFailure(Component.translatable("shatteredislands.descent.not_in"));
            return 0;
        }
        if (session.survived) {
            source.sendFailure(Component.translatable("shatteredislands.descent.fight.over"));
            return 0;
        }
        session.skipTo = 0;
        source.sendSuccess(() -> Component.translatable("shatteredislands.descent.fight.end"), false);
        return 1;
    }

    private static int leaveCommand(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel sky = source.getServer().getLevel(ShatteredIslands.DIMENSION);
        if (sky == null || !get(sky).sessions.containsKey(player.getUUID())) {
            source.sendFailure(Component.translatable("shatteredislands.descent.not_in"));
            return 0;
        }
        get(sky).leave(sky, player);
        return 1;
    }
}
