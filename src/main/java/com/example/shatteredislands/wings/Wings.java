package com.example.shatteredislands.wings;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Solarium Wings: great wings of solarium blades, worn in the chest slot — or, when Curios or
 * Accessories is installed, in its back / cape slot (see {@link #worn}). While they hold charge the
 * wearer can fly as in creative mode; flying drains the charge, standing on the ground refills it,
 * once {@link #RECHARGE_DELAY} ticks have passed since they last flew.
 * The Soaring enchantment raises how much they hold; it comes from no enchanting table, only from
 * the rite the mage's notes describe (see SoaringRite), and goes no higher than III. Shown on the wearer's back and as a bar beside
 * the hotbar (client/WingsHud).
 *
 * <p>Making them takes two parts that stay a mystery until made, or until the player has had a woken Solarium
 * Ingot: the Solarium Strut and the Sunheart; and two phantom membranes, blacked out in the book until had. The wings' own recipe is learned from a page of the Research Log, the first book (see
 * Discovery); until then it cannot be crafted.
 */
public final class Wings {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    public static final DeferredItem<SolariumWingsItem> SOLARIUM_WINGS = ITEMS.register("solarium_wings",
            () -> new SolariumWingsItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    /** Mystery part: a bar of solarium braced with sunstone. */
    public static final DeferredItem<Item> SOLARIUM_STRUT = ITEMS.registerSimpleItem("solarium_strut",
            new Item.Properties().rarity(Rarity.UNCOMMON));
    /** Mystery part: a block of solarium ringed by sunstone foci. */
    public static final DeferredItem<Item> SUNHEART = ITEMS.registerSimpleItem("sunheart",
            new Item.Properties().stacksTo(16).rarity(Rarity.RARE));

    public static final ResourceKey<Enchantment> SOARING = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "soaring"));
    public static final ResourceLocation RECIPE = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "solarium_wings");

    /**
     * Charge in ticks of flight: with no Soaring, and added per level of Soaring. Flight time:
     * 30 s, then 50, 70 and 90 s at Soaring I-III.
     */
    public static final int BASE_CHARGE = 600, CHARGE_PER_LEVEL = 400;
    /**
     * Refilled standing on the ground: a tick of charge every {@link #RECHARGE_EVERY} ticks, slower
     * than flight spends it (a tick each tick), so an empty pair takes twice as long to fill as it flies.
     */
    private static final int RECHARGE_EVERY = 2;
    /** Ticks after the last flight before the charge starts coming back (7 s). */
    public static final int RECHARGE_DELAY = 140;

    private static final String CHARGE_TAG = "shatteredislands_wing_charge";
    private static final String FLIGHT_TAG = "shatteredislands_wing_flight";
    /** Game time of the last tick spent flying. */
    private static final String FLEW_TAG = "shatteredislands_wing_flew";

    private Wings() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(Wings::onPlayerTick);
        StandWings.register();
    }

    public static boolean isSecret(Item item) {
        return item == SOLARIUM_WINGS.get() || item == SOLARIUM_STRUT.get() || item == SUNHEART.get();
    }

    private static final boolean CURIOS = ModList.get().isLoaded("curios");
    private static final boolean ACCESSORIES = ModList.get().isLoaded("accessories");

    /**
     * The Solarium Wings the entity has on: in the chest slot, else in a Curios or Accessories
     * slot; empty if none. {@code shown}: only wings that should be drawn (a Curios slot can have
     * its rendering switched off).
     */
    public static ItemStack worn(LivingEntity entity, boolean shown) {
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.is(SOLARIUM_WINGS.get())) {
            return chest;
        }
        if (CURIOS) {
            ItemStack found = com.example.shatteredislands.compat.CuriosWings.find(entity, SOLARIUM_WINGS.get(), shown);
            if (!found.isEmpty()) {
                return found;
            }
        }
        if (ACCESSORIES) {
            return com.example.shatteredislands.compat.AccessoriesWings.find(entity, SOLARIUM_WINGS.get());
        }
        return ItemStack.EMPTY;
    }

    /** Client setup: with Accessories installed, keep it from drawing the item over our own wing model. */
    public static void clientSetup() {
        if (ACCESSORIES) {
            com.example.shatteredislands.compat.AccessoriesWings.noDefaultRenderer(SOLARIUM_WINGS.get());
        }
    }

    /** How many ticks of flight these wings hold. */
    public static int maxCharge(ItemStack wings, Player player) {
        Holder<Enchantment> soaring = SoaringRite.soaring(player.level());
        // No more than the rite can make, however it got there (Apotheosis, Enchantment Industry).
        int level = soaring == null ? 0 : Math.min(SoaringRite.MAX_LEVEL, EnchantmentHelper.getItemEnchantmentLevel(soaring, wings));
        return BASE_CHARGE + CHARGE_PER_LEVEL * level;
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        ItemStack worn = worn(player, false);
        boolean wearing = !worn.isEmpty() && !player.isCreative() && !player.isSpectator();
        if (!wearing) {
            if (data.getBoolean(FLIGHT_TAG)) {
                endFlight(player);
                PacketDistributor.sendToPlayer(player, new WingChargePayload(0, 0));
            }
            return;
        }
        capSoaring(worn, player);
        int max = maxCharge(worn, player);
        int charge = data.contains(CHARGE_TAG) ? Math.min(data.getInt(CHARGE_TAG), max) : max;
        int before = charge;
        long now = player.level().getGameTime();
        if (player.getAbilities().flying) {
            charge = Math.max(0, charge - 1);
            data.putLong(FLEW_TAG, now);
        } else if (player.onGround() && now - data.getLong(FLEW_TAG) >= RECHARGE_DELAY && now % RECHARGE_EVERY == 0) {
            charge = Math.min(max, charge + 1);
        }
        data.putInt(CHARGE_TAG, charge);
        // Flight is granted while there is charge, and taken back (only what the wings gave) when it runs out.
        boolean granted = data.getBoolean(FLIGHT_TAG);
        // None in the fight with the colossus (see Descent#grounds): given again after it.
        boolean grounded = com.example.shatteredislands.world.depths.Descent.grounds(player);
        if (charge > 0 && !granted && !grounded) {
            player.getAbilities().mayfly = true;
            data.putBoolean(FLIGHT_TAG, true);
            player.onUpdateAbilities();
        } else if ((charge == 0 || grounded) && granted) {
            endFlight(player);
        }
        if (charge != before || player.tickCount % 20 == 0) {
            PacketDistributor.sendToPlayer(player, new WingChargePayload(charge, max));
        }
    }

    /** Wings over-enchanted past what the rite can make are set back to its highest level. */
    private static void capSoaring(ItemStack wings, Player player) {
        Holder<Enchantment> soaring = SoaringRite.soaring(player.level());
        if (soaring != null && EnchantmentHelper.getItemEnchantmentLevel(soaring, wings) > SoaringRite.MAX_LEVEL) {
            EnchantmentHelper.updateEnchantments(wings, enchantments -> enchantments.set(soaring, SoaringRite.MAX_LEVEL));
        }
    }

    /**
     * Takes back the flight the wings gave, and only that: a creative or spectator player keeps
     * flying as their game mode lets them (the abilities are set back to what the mode gives).
     */
    private static void endFlight(ServerPlayer player) {
        player.getPersistentData().remove(FLIGHT_TAG);
        net.minecraft.world.level.GameType mode = player.gameMode.getGameModeForPlayer();
        boolean wasFlying = player.getAbilities().flying;
        mode.updatePlayerAbilities(player.getAbilities());
        player.getAbilities().flying = player.getAbilities().mayfly && (wasFlying || mode == net.minecraft.world.level.GameType.SPECTATOR);
        player.onUpdateAbilities();
    }
}
