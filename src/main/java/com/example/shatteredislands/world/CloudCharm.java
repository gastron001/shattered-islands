package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The Cloudstep Charm: carried anywhere in the inventory, or worn in a Curios or Accessories charm
 * slot (tags curios:charm and accessories:charm), it lets its holder sneak in mid-air and
 * stay at that height, a little cloud puffing under their feet, until they stop sneaking. Moving
 * sideways still works, at sneaking pace. Nothing is placed: the cloud is only particles.
 *
 * <p>The player's own game moves the player, so the hold happens on both sides each tick: the
 * fall is stopped before the move, and the height put back after it. The server also keeps the
 * player from counting as floating, which a server without flight allowed kicks for.
 */
public final class CloudCharm {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ShatteredIslands.MOD_ID);

    public static final DeferredItem<Item> CLOUDSTEP_CHARM = ITEMS.register("cloudstep_charm",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("shatteredislands.cloudstep_charm.tooltip").withStyle(ChatFormatting.GRAY));
                }
            });

    /** The height being held, kept with the player on each side while they hover. */
    private static final String HOVER_TAG = "shatteredislands_hover_y";

    private CloudCharm() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(CloudCharm::beforeTick);
        NeoForge.EVENT_BUS.addListener(CloudCharm::afterTick);
    }

    private static boolean canHover(Player player) {
        return player.isShiftKeyDown() && !player.onGround() && !player.getAbilities().flying && !player.isFallFlying()
                && !player.isPassenger() && !player.isSpectator() && !player.isInWater() && !player.isInLava()
                && player.isAlive() && carried(player);
    }

    private static final boolean CURIOS = net.neoforged.fml.ModList.get().isLoaded("curios");
    private static final boolean ACCESSORIES = net.neoforged.fml.ModList.get().isLoaded("accessories");

    /** In the inventory, or in a Curios or Accessories charm slot. */
    private static boolean carried(Player player) {
        Item charm = CLOUDSTEP_CHARM.get();
        return player.getInventory().contains(new ItemStack(charm))
                || CURIOS && !com.example.shatteredislands.compat.CuriosWings.find(player, charm, false).isEmpty()
                || ACCESSORIES && !com.example.shatteredislands.compat.AccessoriesWings.find(player, charm).isEmpty();
    }

    private static void beforeTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        CompoundTag data = player.getPersistentData();
        if (!canHover(player)) {
            data.remove(HOVER_TAG);
            return;
        }
        if (!data.contains(HOVER_TAG)) {
            data.putDouble(HOVER_TAG, player.getY());
        }
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, 0, motion.z);
        player.resetFallDistance();
        if (player instanceof ServerPlayer server) {
            ((com.example.shatteredislands.mixin.ServerGamePacketListenerAccessor) server.connection)
                    .shatteredislands$setAboveGroundTickCount(0);
            if (server.tickCount % 2 == 0) {
                ((ServerLevel) server.level()).sendParticles(ParticleTypes.CLOUD, server.getX(), server.getY() - 0.1, server.getZ(),
                        2, 0.25, 0.04, 0.25, 0.005);
            }
        }
    }

    private static void afterTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOVER_TAG) || !player.isLocalPlayer()) {
            return;
        }
        // Gravity pulled the player down a little during the move: back to the held height.
        double held = data.getDouble(HOVER_TAG);
        if (player.getY() < held && player.level().noCollision(player, player.getBoundingBox().move(0, held - player.getY(), 0))) {
            player.setPos(player.getX(), held, player.getZ());
        }
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, 0, motion.z);
    }
}
