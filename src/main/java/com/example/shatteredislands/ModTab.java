package com.example.shatteredislands;

import com.example.shatteredislands.landmarks.LandmarkBlocks;
import com.example.shatteredislands.lore.Discovery;
import com.example.shatteredislands.lore.Lore;
import com.example.shatteredislands.rift.SwordRifts;
import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.LiquidSunstone;
import com.example.shatteredislands.sunstone.Sunstone;
import com.example.shatteredislands.wings.Wings;
import com.example.shatteredislands.world.CloudCharm;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The mod's own creative tab, with every item of the mod but the books (which have a tab of their own, see
 * {@link #BOOKS_TAB}), in sections, each starting on a new row
 * under a banner (drawn by client/TabSections). It stays hidden, and so do the mod's items in the
 * search tab, JEI and EMI, until the player has been to the Shattered Islands (see Discovery).
 */
public final class ModTab {
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ShatteredIslands.MOD_ID);

    /** A run of items under one banner (texture gui/tab_banner/{id}, title shatteredislands.tab.{id}). */
    public record Section(String id, List<ItemLike> items) {
        public Component title() {
            return Component.translatable("shatteredislands.tab." + id);
        }
    }

    /** The section that has a tab of its own, {@link #BOOKS_TAB}, rather than a place in {@link #TAB}. */
    public static final String LORE = "lore";

    public static final List<Section> SECTIONS;

    static {
        List<ItemLike> islands = new ArrayList<>(ModBlocks.ALL);
        islands.add(LandmarkBlocks.BIG_CHAIN);
        islands.add(LandmarkBlocks.BROKEN_BIG_CHAIN);
        islands.add(LandmarkBlocks.CORPSE);
        islands.add(LandmarkBlocks.TELESCOPE);
        islands.add(SwordRifts.RIFT_ESSENCE);
        islands.add(CloudCharm.CLOUDSTEP_CHARM);
        // The pedestal always (the Soaring rite needs it); powder and liquid only with Create (see Refining).
        List<ItemLike> sunstone = new ArrayList<>(Sunstone.ALL);
        sunstone.add(Refining.SUNSTONE_PEDESTAL);
        if (Refining.CREATE) {
            sunstone.add(LiquidSunstone.SUNSTONE_POWDER);
            sunstone.add(LiquidSunstone.BUCKET);
        }
        SECTIONS = List.of(
                new Section("islands", islands),
                new Section("solarium", List.of(Solarium.SOLARIUM_ORE, Solarium.RAW_SOLARIUM,
                        Solarium.DULL_SOLARIUM_INGOT, Solarium.SOLARIUM_INGOT, Solarium.SOLARIUM_NUGGET, Solarium.SOLARIUM_BLOCK, Solarium.SOLARIUM_SWORD,
                        Solarium.SOLARIUM_PICKAXE_HEAD, Solarium.SOLARIUM_AXE_HEAD, Solarium.SOLARIUM_SHOVEL_HEAD,
                        Solarium.SOLARIUM_MULTITOOL, SwordRifts.PEDESTALS.get(0), SwordRifts.PEDESTALS.get(1),
                        SwordRifts.PEDESTALS.get(2), SwordRifts.PEDESTALS.get(3), SwordRifts.PEDESTALS.get(4),
                        Wings.SOLARIUM_STRUT, Wings.SUNHEART, Wings.SOLARIUM_WINGS)),
                new Section("sunstone", sunstone),
                new Section(LORE, lore()),
                new Section("creatures", List.of(ModEntities.SHATTERED_PIG_SPAWN_EGG, ModEntities.SHATTERED_COW_SPAWN_EGG,
                        ModEntities.SHATTERED_SHEEP_SPAWN_EGG)));
    }

    private static List<ItemLike> lore() {
        List<ItemLike> lore = new ArrayList<>(Lore.BOOKS);
        lore.add(0, Lore.NOTE);
        return lore;
    }

    /** Whether this client's player has been to the Shattered Islands; set by client/TabSections. */
    private static volatile boolean shown;

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("shattered_islands",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.shatteredislands"))
                    .icon(() -> new ItemStack(ModBlocks.SHATTERED_WARPED_GRASS.get()))
                    .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
                    .displayItems((parameters, output) -> {
                        // An empty tab is not shown at all.
                        if (shown) {
                            for (Section section : SECTIONS) {
                                if (section.id().equals(LORE)) {
                                    continue;  // in the books tab
                                }
                                for (ItemLike item : section.items()) {
                                    if (!secretHidden(item.asItem())) {
                                        output.accept(item);
                                    }
                                }
                            }
                        }
                    })
                    .build());

    /** The books and the Torn Note, in a tab of their own next to the mod's tab, shown with it. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> BOOKS_TAB = TABS.register("shattered_islands_books",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.shatteredislands.books"))
                    .icon(() -> new ItemStack(Lore.BOOKS.get(0).get()))
                    .withTabsBefore(TAB.getKey())
                    .displayItems((parameters, output) -> {
                        if (shown) {
                            for (Section section : SECTIONS) {
                                if (section.id().equals(LORE)) {
                                    section.items().forEach(output::accept);
                                }
                            }
                        }
                    })
                    .build());

    private static Map<Item, Integer> sectionOf;

    private ModTab() {}

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }

    /** What this client's player has discovered (Discovery's flags); set by client/TabSections. */
    private static volatile int discovered;

    public static int discovered() {
        return discovered;
    }

    public static void setDiscovered(int flags) {
        discovered = flags;
        shown = (flags & Discovery.VISITED) != 0;
    }

    /** Whether this client's player has made a Solarium Sword (see Discovery#SWORD). */
    public static boolean swordKnown() {
        return (discovered & Discovery.SWORD) != 0;
    }

    /** Whether the sword's recipe shows: book 4's page on it is read, or the player has made one. */
    public static boolean swordLearned() {
        return knows(Discovery.SWORD_READ) || swordKnown();
    }

    /** Whether the player knows the metal (the woken ingot no longer looks unknown); until then the
     * sword is a "Rift Sword" and the wings are "Metal Wings". */
    public static boolean metalKnown() {
        return knows(Discovery.INGOT_MADE);
    }

    public static boolean solariumKnown() {
        return (discovered & Discovery.SOLARIUM) != 0;
    }

    /**
     * Kept out of the creative tab until discovered: the wings and their two mystery parts, and the
     * solarium nugget and block until the player has had woken solarium (see {@link #wokenHidden}).
     */
    public static boolean secretHidden(Item item) {
        return item == Wings.SOLARIUM_WINGS.get() && (discovered & Discovery.WINGS) == 0
                || item == Wings.SOLARIUM_STRUT.get() && (discovered & Discovery.STRUT) == 0
                || item == Wings.SUNHEART.get() && (discovered & Discovery.HEART) == 0
                || wokenHidden(item);
    }

    /** The solarium nugget and block: hidden everywhere until the player has had woken solarium (Discovery#WOKEN_FOUND). */
    public static boolean wokenHidden(Item item) {
        return (item == Solarium.SOLARIUM_NUGGET.get() || item == Solarium.SOLARIUM_BLOCK.get().asItem())
                && !knows(Discovery.WOKEN_FOUND) && !knows(Discovery.INGOT_MADE);
    }

    public static boolean knows(int flag) {
        return (discovered & flag) != 0;
    }

    /**
     * True for items JEI and EMI should not list now. The wings' two parts are listed, but look
     * unknown until made (see {@link #unknown}), so the wings' recipe can show once learned. The
     * multitool and its heads show once book 3's page on them is read, the sword once book 4's is,
     * solarium found or not.
     */
    public static boolean hiddenInViewers(Item item) {
        // Taught by a book: listed once its page is read, and not before, whatever else has been found.
        if (Solarium.isMultitoolPart(item)) {
            return !knows(Discovery.TOOL_READ);
        }
        if (item == Solarium.SOLARIUM_SWORD.get()) {
            return !swordLearned();
        }
        return !shown && isModItem(item) || !solariumKnown() && Solarium.isSolarium(item)
                || wokenHidden(item)
                || item == Wings.SOLARIUM_WINGS.get() && !knows(Discovery.WINGS);
    }

    /**
     * Whether this stack shows as something not yet discovered (an unknown ingot or gem), wherever
     * it is drawn (client/UnknownItems): the dull ingot until the player has had one or found
     * solarium (its ore or raw solarium, Discovery#SOLARIUM), the woken
     * ingot until they have made one, the wings' parts until made.
     */
    public static boolean unknown(ItemStack stack) {
        Item item = stack.getItem();
        if (item == Solarium.DULL_SOLARIUM_INGOT.get()) {
            return !knows(Discovery.DULL_FOUND) && !solariumKnown();
        }
        if (item == Solarium.SOLARIUM_INGOT.get()) {
            return !knows(Discovery.INGOT_MADE);
        }
        if (item == Wings.SOLARIUM_STRUT.get()) {
            return !knows(Discovery.STRUT);
        }
        if (item == Wings.SUNHEART.get()) {
            return !knows(Discovery.HEART);
        }
        return false;
    }

    /** A book of Soaring: kept out of JEI and EMI until the player has had one or read the rite (book 2). */
    public static boolean soaringBook(ItemStack stack) {
        if (!stack.is(net.minecraft.world.item.Items.ENCHANTED_BOOK)) {
            return false;
        }
        var stored = stack.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
        return stored != null && stored.keySet().stream().anyMatch(holder -> holder.is(Wings.SOARING));
    }

    public static boolean soaringHidden(ItemStack stack) {
        return soaringBook(stack) && !soaringKnown();
    }

    /** Whether books of Soaring show in JEI and EMI: once had, or once the rite that makes them is read. */
    public static boolean soaringKnown() {
        return knows(Discovery.SOARING_MADE) || knows(Discovery.RITE_READ);
    }

    /**
     * Whether JEI and EMI should leave a recipe out now. A recipe a book teaches (the wings, waking
     * solarium, which is anything that makes the woken ingot, the multitool and its heads, the sword) shows
     * once its page is read, and nothing else counts: its ingredients show even if not yet found
     * (looking unknown, see {@link #unknown}). Any other recipe is left out if it makes or uses an
     * item not listed, or makes one of the wings' parts still unknown. Anything with a book of
     * Soaring in it stays out until the player has had one or read the rite.
     */
    public static boolean recipeHidden(ItemStack result, Iterable<ItemStack> inputs) {
        if (result != null && soaringHidden(result)) {
            return true;
        }
        for (ItemStack input : inputs) {
            if (soaringHidden(input)) {
                return true;
            }
        }
        Item made = result == null || result.isEmpty() ? null : result.getItem();
        if (made == Wings.SOLARIUM_WINGS.get()) {
            return !knows(Discovery.WINGS);
        }
        if (made == Solarium.SOLARIUM_INGOT.get()) {
            return !knows(Discovery.INGOT_READ);
        }
        if (made != null && Solarium.isMultitoolPart(made)) {
            return !knows(Discovery.TOOL_READ);
        }
        if (made == Solarium.SOLARIUM_SWORD.get()) {
            return !swordLearned();
        }
        if (made != null && (hiddenInViewers(made)
                || made == Wings.SOLARIUM_STRUT.get() && !knows(Discovery.STRUT)
                || made == Wings.SUNHEART.get() && !knows(Discovery.HEART))) {
            return true;
        }
        for (ItemStack input : inputs) {
            if (!input.isEmpty() && hiddenInViewers(input.getItem())) {
                return true;
            }
        }
        return false;
    }

    public static boolean shown() {
        return shown;
    }

    public static void setShown(boolean value) {
        shown = value;
    }

    /** Which section (index in SECTIONS) an item belongs to, or -1. */
    public static int sectionOf(Item item) {
        if (sectionOf == null) {
            Map<Item, Integer> map = new HashMap<>();
            for (int i = 0; i < SECTIONS.size(); i++) {
                for (ItemLike like : SECTIONS.get(i).items()) {
                    map.put(like.asItem(), i);
                }
            }
            sectionOf = map;
        }
        return sectionOf.getOrDefault(item, -1);
    }

    /** True for the mod's items. */
    public static boolean isModItem(Item item) {
        return sectionOf(item) >= 0;
    }

    /** One stack of every item in the tab. */
    public static List<ItemStack> allStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        for (Section section : SECTIONS) {
            for (ItemLike item : section.items()) {
                stacks.add(new ItemStack(item));
            }
        }
        return stacks;
    }
}
