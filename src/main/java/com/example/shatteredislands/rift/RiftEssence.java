package com.example.shatteredislands.rift;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Essence of magic (SwordRifts#RIFT_ESSENCE): a glass bottle used on the air in the Rift
 * Barrens fills with the magic hanging there. Water in reach still fills it with water, as usual.
 */
final class RiftEssence {
    static final ResourceKey<Biome> RIFT_BARRENS = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "shattered_rift_barrens"));

    private RiftEssence() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(RiftEssence::onUse);
    }

    private static void onUse(PlayerInteractEvent.RightClickItem event) {
        ItemStack bottle = event.getItemStack();
        Player player = event.getEntity();
        Level level = event.getLevel();
        if (!bottle.is(Items.GLASS_BOTTLE) || !level.getBiome(player.blockPosition()).is(RIFT_BARRENS) || waterInReach(level, player)) {
            return;
        }
        if (!level.isClientSide) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_FILL_DRAGONBREATH,
                    SoundSource.NEUTRAL, 1, 1.2f);
            player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(bottle, player, new ItemStack(SwordRifts.RIFT_ESSENCE.get())));
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        event.setCanceled(true);
    }

    private static boolean waterInReach(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(player.blockInteractionRange()));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
        return hit.getType() == HitResult.Type.BLOCK && level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER);
    }
}
