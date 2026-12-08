package com.example.shatteredislands.wings;

import com.example.shatteredislands.ModBlocks;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.lore.Discovery;
import com.example.shatteredislands.rift.SwordRifts;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.SunstonePedestalBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The magic of the Shattered Islands is not the magic enchanting tables were made for. There, a
 * table does not enchant (using it only says so), and the enchanting machines of Create:
 * Enchantment Industry do not work at all. But a table has another use there, the rite the mage's
 * notes describe, the only way to make Soaring:
 * <ul>
 *   <li>a book on the table (use one on it; sneak with an empty hand to take it back), with a
 *       Sunstone Pedestal on each of its four sides, all at the same distance, with one to three
 *       blocks of open space (air, or anything not a full block) between each and the table;</li>
 *   <li>on the pedestals, in any order: two solarium nuggets, a feather and a phantom membrane;</li>
 *   <li>by day, with open sky over the table. Use the table with an empty hand to begin. The book
 *       rises {@link #LIFT} blocks, a magic circle as wide as the pedestals' ring draws itself on the
 *       ground, a string of light reaches from each pedestal to the book, and the book takes the
 *       offerings one by one, at random, until after {@link #DURATION} ticks it is Soaring I. A
 *       Soaring I or II book on the table becomes the next level. (Drawn by client/RiteTableRenderer
 *       from the timeline below; the offerings themselves are taken here.)</li>
 * </ul>
 * Soaring goes no higher than {@link #MAX_LEVEL}, however it was made: the anvil will not merge two
 * Soaring books into a higher one, and wings that carry more (from Apotheosis or Enchantment
 * Industry's over-enchanting) only count, and are set back to, {@link #MAX_LEVEL} (see Wings).
 */
public final class SoaringRite {
    public static final int MAX_LEVEL = 3;
    /**
     * The rite's timeline, in ticks from its start: the book rises; the circle draws in; after a
     * pause the strings of light reach out one by one (each {@link #STRING_STEP} after the last,
     * growing for {@link #STRING_GROW}); after another pause the offerings are taken one by one, in
     * a random order, about {@link #TAKE_STEP} apart; at {@link #DURATION} the book is enchanted, and
     * over {@link #DESCENT} more it slowly comes back down onto the table as the circle fades.
     */
    public static final int RISE = 30, CIRCLE_FROM = 20, CIRCLE_TO = 50, STRINGS_FROM = 70, STRING_STEP = 14, STRING_GROW = 16,
            TAKE_FROM = 150, TAKE_STEP = 40, DURATION = 310, DESCENT = 50;
    /** How high the book rises over the table, in blocks. */
    public static final double LIFT = 1.5;
    /**
     * How far from the table the pedestals stand, in blocks: with one to three blocks of open space
     * (air, or anything that is not a full block) between each and the table, so 2 to 4.
     */
    public static final int MIN_DISTANCE = 2, REACH = 4;
    /** Mods whose blocks and items do nothing in the Shattered Islands: their magic is the table's. */
    private static final List<String> FOREIGN_MAGIC = List.of("create_enchantment_industry");
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.32f), 1.0f);

    /** Rites under way: table position, ticks so far, and who began it. */
    private static final Map<Level, Map<BlockPos, Running>> RUNNING = new HashMap<>();

    /**
     * A rite under way: when it began, who began it, and its pedestals (north, east, south, west),
     * what each must still hold, when it is taken and whether it has been.
     */
    private static final class Running {
        final long start;
        final UUID player;
        final List<BlockPos> pedestals;
        final Item[] offerings = new Item[4];
        final int[] takeAt = new int[4];
        final boolean[] taken = new boolean[4];
        /** Enchanted, and only coming back down now. */
        boolean done;

        Running(long start, UUID player, List<SunstonePedestalBlockEntity> found, net.minecraft.util.RandomSource random) {
            this.start = start;
            this.player = player;
            this.pedestals = new ArrayList<>();
            int[] order = {0, 1, 2, 3};
            for (int i = 3; i > 0; i--) {
                int j = random.nextInt(i + 1);
                int swap = order[i];
                order[i] = order[j];
                order[j] = swap;
            }
            for (int i = 0; i < 4; i++) {
                pedestals.add(found.get(i).getBlockPos().immutable());
                offerings[i] = found.get(i).held().getItem();
            }
            for (int k = 0; k < 4; k++) {
                // One after another in a random order, a little unevenly.
                takeAt[order[k]] = TAKE_FROM + k * TAKE_STEP + random.nextInt(9);
            }
        }
    }

    private SoaringRite() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SoaringRite::onUseBlock);
        NeoForge.EVENT_BUS.addListener(SoaringRite::onUseItem);
        NeoForge.EVENT_BUS.addListener(SoaringRite::onPlace);
        NeoForge.EVENT_BUS.addListener(SoaringRite::onBreak);
        NeoForge.EVENT_BUS.addListener(SoaringRite::onAnvil);
        NeoForge.EVENT_BUS.addListener(SoaringRite::onLevelTick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> RUNNING.remove(event.getLevel()));
    }

    private static boolean inIslands(Level level) {
        return level.dimension().equals(ShatteredIslands.DIMENSION);
    }

    private static boolean foreign(Block block) {
        return FOREIGN_MAGIC.contains(BuiltInRegistries.BLOCK.getKey(block).getNamespace());
    }

    private static boolean foreign(Item item) {
        return FOREIGN_MAGIC.contains(BuiltInRegistries.ITEM.getKey(item).getNamespace());
    }

    private static void tell(Player player, String key, ChatFormatting colour) {
        player.displayClientMessage(Component.translatable(key).withStyle(colour), true);
    }

    // ---- using things

    private static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (!inIslands(level)) {
            return;
        }
        Block block = level.getBlockState(event.getPos()).getBlock();
        if (foreign(block)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!level.isClientSide) {
                tell(event.getEntity(), "shatteredislands.magic.foreign", ChatFormatting.LIGHT_PURPLE);
            }
            return;
        }
        if (block != Blocks.ENCHANTING_TABLE || !(level.getBlockEntity(event.getPos()) instanceof RiteTable table)) {
            return;
        }
        // Never the table's own screen here: the rite, or a word on why not.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (level.isClientSide || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) {
            return;
        }
        Player player = event.getEntity();
        ItemStack held = player.getMainHandItem();
        ItemStack book = table.shatteredislands$book();
        if (book.isEmpty()) {
            if (held.is(Items.BOOK) || held.is(Items.ENCHANTED_BOOK)) {
                String problem = bookProblem(level, held);
                if (problem != null) {
                    tell(player, problem, ChatFormatting.GRAY);
                    return;
                }
                table.shatteredislands$setBook(held.copyWithCount(1));
                held.consume(1, player);
                changed(level, event.getPos());
                level.playSound(null, event.getPos(), SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1, 1);
            } else {
                tell(player, "shatteredislands.magic.table", ChatFormatting.LIGHT_PURPLE);
            }
            return;
        }
        if (player.isSecondaryUseActive() && held.isEmpty()) {
            stop(level, event.getPos());
            table.shatteredislands$setBook(ItemStack.EMPTY);
            if (!player.getInventory().add(book)) {
                player.drop(book, false);
            }
            changed(level, event.getPos());
            return;
        }
        if (!held.isEmpty()) {
            tell(player, "shatteredislands.rite.hint", ChatFormatting.GRAY);
            return;
        }
        if (RUNNING.getOrDefault(level, Map.of()).containsKey(event.getPos())) {
            return;
        }
        String problem = problem((ServerLevel) level, event.getPos(), table);
        if (problem != null) {
            tell(player, problem, ChatFormatting.GRAY);
            return;
        }
        List<SunstonePedestalBlockEntity> found = pedestals(level, event.getPos());
        long now = level.getGameTime();
        RUNNING.computeIfAbsent(level, l -> new HashMap<>()).put(event.getPos().immutable(),
                new Running(now, player.getUUID(), found, level.random));
        table.shatteredislands$setRite(now, distance(event.getPos(), found));
        changed(level, event.getPos());
        level.playSound(null, event.getPos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1, 1.3f);
    }

    private static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (inIslands(event.getLevel()) && foreign(event.getItemStack().getItem())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!event.getLevel().isClientSide) {
                tell(event.getEntity(), "shatteredislands.magic.foreign", ChatFormatting.LIGHT_PURPLE);
            }
        }
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level && inIslands(level) && foreign(event.getPlacedBlock().getBlock())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof Player player && !level.isClientSide) {
                tell(player, "shatteredislands.magic.foreign", ChatFormatting.LIGHT_PURPLE);
            }
        }
    }

    /** A table broken with a book on it drops the book. */
    private static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide
                && level.getBlockEntity(event.getPos()) instanceof RiteTable table && !table.shatteredislands$book().isEmpty()) {
            stop(level, event.getPos());
            Block.popResource(level, event.getPos(), table.shatteredislands$book());
            table.shatteredislands$setBook(ItemStack.EMPTY);
        }
    }

    /** Soaring is raised only by the rite: the anvil will not merge two books of the same level into the next. */
    private static void onAnvil(AnvilUpdateEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        Holder<Enchantment> soaring = soaring(player.level());
        if (soaring == null) {
            return;
        }
        int left = level(event.getLeft(), soaring), right = level(event.getRight(), soaring);
        if (left > 0 && left == right) {
            event.setCanceled(true);
        }
    }

    // ---- the rite

    /** Why this book cannot go on the table, or null if it can. */
    private static String bookProblem(Level level, ItemStack book) {
        if (book.is(Items.BOOK)) {
            return null;
        }
        Holder<Enchantment> soaring = soaring(level);
        int current = soaring == null ? 0 : level(book, soaring);
        if (current <= 0) {
            return "shatteredislands.rite.only_soaring";
        }
        return current >= MAX_LEVEL ? "shatteredislands.rite.max" : null;
    }

    /**
     * Called now and then by the pedestal standing north of a table (so each table is looked at by
     * one pedestal only): if a rite could begin at that table right now, it glows to say so.
     */
    public static void showIfReady(ServerLevel level, BlockPos pedestal) {
        if (!inIslands(level)) {
            return;
        }
        for (int distance = 1; distance <= REACH; distance++) {
            BlockPos pos = pedestal.relative(Direction.SOUTH, distance);
            if (level.getBlockEntity(pos) instanceof RiteTable table) {
                if (!table.shatteredislands$book().isEmpty() && !RUNNING.getOrDefault(level, Map.of()).containsKey(pos)
                        && problem(level, pos, table) == null) {
                    Vec3 book = Vec3.atBottomCenterOf(pos).add(0, 1.2, 0);
                    level.sendParticles(ParticleTypes.ENCHANT, book.x, book.y + 0.6, book.z, 10, 0.35, 0.3, 0.35, 0.8);
                    level.sendParticles(ParticleTypes.END_ROD, book.x, book.y, book.z, 2, 0.4, 0.25, 0.4, 0.01);
                    level.sendParticles(GOLD, book.x, book.y - 0.4, book.z, 4, 0.5, 0.1, 0.5, 0);
                }
                return;   // the nearest table only
            }
        }
    }

    /** What keeps the rite at this table from working now, or null if nothing. */
    private static String problem(ServerLevel level, BlockPos pos, RiteTable table) {
        if (!level.isDay() || !level.canSeeSky(pos.above())) {
            return "shatteredislands.rite.sky";
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int found = side(level, pos, side);
            if (found == NONE) {
                return "shatteredislands.rite.pedestals";
            }
            if (found == BLOCKED) {
                return "shatteredislands.rite.gap";
            }
        }
        List<SunstonePedestalBlockEntity> pedestals = pedestals(level, pos);
        int first = distance(pos, pedestals);
        for (SunstonePedestalBlockEntity pedestal : pedestals) {
            if (pos.distManhattan(pedestal.getBlockPos()) != first) {
                return "shatteredislands.rite.uneven";
            }
        }
        if (!offerings(pedestals)) {
            return "shatteredislands.rite.offerings";
        }
        return bookProblem(level, table.shatteredislands$book());
    }

    private static final int NONE = -1, BLOCKED = -2;

    /**
     * How far the nearest pedestal on this side of the table stands, if it is a fit place for the
     * rite: {@link #NONE} if there is none within {@link #REACH}, {@link #BLOCKED} if it stands right
     * against the table or a full block stands between them.
     */
    private static int side(Level level, BlockPos pos, Direction side) {
        for (int distance = 1; distance <= REACH; distance++) {
            BlockPos at = pos.relative(side, distance);
            if (level.getBlockEntity(at) instanceof SunstonePedestalBlockEntity) {
                return distance < MIN_DISTANCE ? BLOCKED : distance;
            }
            if (level.getBlockState(at).isCollisionShapeFullBlock(level, at)) {
                return BLOCKED;
            }
        }
        return NONE;
    }

    /** The pedestal on each side of the table (north, east, south, west); null unless every side has a fit one. */
    private static List<SunstonePedestalBlockEntity> pedestals(Level level, BlockPos pos) {
        List<SunstonePedestalBlockEntity> found = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int distance = side(level, pos, side);
            if (distance < 0 || !(level.getBlockEntity(pos.relative(side, distance)) instanceof SunstonePedestalBlockEntity pedestal)) {
                return null;
            }
            found.add(pedestal);
        }
        return found;
    }

    /** How far the (first) pedestal stands from the table, in blocks. */
    private static int distance(BlockPos pos, List<SunstonePedestalBlockEntity> pedestals) {
        return pos.distManhattan(pedestals.get(0).getBlockPos());
    }

    /** Two solarium nuggets, a cloud and an essence of magic, one on each pedestal, in any order. */
    private static boolean offerings(List<SunstonePedestalBlockEntity> pedestals) {
        int nuggets = 0, clouds = 0, essences = 0;
        for (SunstonePedestalBlockEntity pedestal : pedestals) {
            ItemStack held = pedestal.held();
            if (held.is(Solarium.SOLARIUM_NUGGET.get())) {
                nuggets++;
            } else if (held.is(ModBlocks.CLOUD.get().asItem())) {
                clouds++;
            } else if (held.is(SwordRifts.RIFT_ESSENCE.get())) {
                essences++;
            }
        }
        return nuggets == 2 && clouds == 1 && essences == 1;
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Map<BlockPos, Running> here = RUNNING.get(level);
        if (here == null || here.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<BlockPos, Running>> it = here.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Running> entry = it.next();
            BlockPos pos = entry.getKey();
            Running running = entry.getValue();
            if (!(level.getBlockEntity(pos) instanceof RiteTable table)) {
                it.remove();
                continue;
            }
            int ticks = (int) (level.getGameTime() - running.start);
            if (running.done) {
                // Coming back down: nothing can go wrong now.
                if (ticks >= DURATION + DESCENT) {
                    it.remove();
                    table.shatteredislands$setRite(-1, 0);
                    changed(level, pos);
                }
                continue;
            }
            String problem = stillGoing(level, pos, table, running);
            if (problem != null) {
                it.remove();
                table.shatteredislands$setRite(-1, 0);
                changed(level, pos);
                if (level.getPlayerByUUID(running.player) instanceof ServerPlayer player) {
                    tell(player, problem, ChatFormatting.GRAY);
                }
                level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1, 1.2f);
                continue;
            }
            Vec3 book = Vec3.atBottomCenterOf(pos).add(0, 1.1 + LIFT, 0);
            for (int i = 0; i < 4; i++) {
                if (!running.taken[i] && ticks >= running.takeAt[i]) {
                    take(level, running, i, book);
                }
            }
            if (ticks % 6 == 0 && ticks > RISE) {
                level.sendParticles(ParticleTypes.ENCHANT, book.x, book.y + 0.3, book.z, 6, 0.3, 0.3, 0.3, 0.5);
            }
            if (ticks >= DURATION) {
                running.done = true;
                complete(level, pos, table);
                if (level.getPlayerByUUID(running.player) instanceof net.minecraft.world.entity.player.Player performer) {
                    Discovery.made(performer, Discovery.SOARING_MADE);
                }
            }
        }
    }

    /** What has gone wrong with a rite under way, or null: the sun, the book, a pedestal or an offering not yet taken. */
    private static String stillGoing(ServerLevel level, BlockPos pos, RiteTable table, Running running) {
        if (!level.isDay() || !level.canSeeSky(pos.above())) {
            return "shatteredislands.rite.sky";
        }
        if (bookProblem(level, table.shatteredislands$book()) != null || table.shatteredislands$book().isEmpty()) {
            return "shatteredislands.rite.only_soaring";
        }
        for (int i = 0; i < 4; i++) {
            if (!(level.getBlockEntity(running.pedestals.get(i)) instanceof SunstonePedestalBlockEntity pedestal)) {
                return "shatteredislands.rite.pedestals";
            }
            if (!running.taken[i] && !pedestal.held().is(running.offerings[i])) {
                return "shatteredislands.rite.offerings";
            }
        }
        return null;
    }

    /** The book takes one offering: it is gone from its pedestal, and its string of light goes out. */
    private static void take(ServerLevel level, Running running, int i, Vec3 book) {
        running.taken[i] = true;
        if (!(level.getBlockEntity(running.pedestals.get(i)) instanceof SunstonePedestalBlockEntity pedestal)) {
            return;
        }
        ItemStack offering = pedestal.held();
        pedestal.setHeld(ItemStack.EMPTY);
        // A burst where it was, a sparkle where it went: the string itself is drawn by the players' games.
        Vec3 from = Vec3.atBottomCenterOf(pedestal.getBlockPos()).add(0, 1.2, 0);
        level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, offering),
                from.x, from.y, from.z, 10, 0.12, 0.12, 0.12, 0.05);
        level.sendParticles(ParticleTypes.END_ROD, book.x, book.y, book.z, 6, 0.15, 0.15, 0.15, 0.03);
        level.playSound(null, pedestal.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, 1.5f);
    }

    /** The book is enchanted, up where it rose to; the rite stays on the table while it comes back down. */
    private static void complete(ServerLevel level, BlockPos pos, RiteTable table) {
        Holder<Enchantment> soaring = soaring(level);
        if (soaring != null) {
            int next = Math.min(MAX_LEVEL, level(table.shatteredislands$book(), soaring) + 1);
            table.shatteredislands$setBook(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(soaring, next)));
        }
        changed(level, pos);
        Vec3 book = Vec3.atBottomCenterOf(pos).add(0, 1.1 + LIFT, 0);
        level.sendParticles(ParticleTypes.FLASH, book.x, book.y, book.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, book.x, book.y, book.z, 30, 0.2, 0.2, 0.2, 0.15);
        level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1, 1);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1, 1.4f);
    }

    private static void stop(Level level, BlockPos pos) {
        Map<BlockPos, Running> here = RUNNING.get(level);
        if (here != null && here.remove(pos) != null && level.getBlockEntity(pos) instanceof RiteTable table) {
            table.shatteredislands$setRite(-1, 0);
        }
    }

    private static void changed(Level level, BlockPos pos) {
        BlockEntity table = level.getBlockEntity(pos);
        if (table != null) {
            table.setChanged();
            level.sendBlockUpdated(pos, table.getBlockState(), table.getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---- Soaring

    public static Holder<Enchantment> soaring(Level level) {
        return level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(Wings.SOARING)
                .map(h -> (Holder<Enchantment>) h).orElse(null);
    }

    /** The Soaring level on an item or in a book (stored), 0 if none. */
    public static int level(ItemStack stack, Holder<Enchantment> soaring) {
        return EnchantmentHelper.getEnchantmentsForCrafting(stack).getLevel(soaring);
    }
}
