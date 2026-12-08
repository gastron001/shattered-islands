package com.example.shatteredislands.mixin;

import com.example.shatteredislands.wings.RiteTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives every enchanting table a place for the book of the Soaring rite (see RiteTable,
 * SoaringRite): saved with the table, and sent to players (vanilla sends nothing for it).
 */
@Mixin(EnchantingTableBlockEntity.class)
public abstract class EnchantingTableBlockEntityMixin extends BlockEntity implements RiteTable {
    @Unique
    private static final String shatteredislands$TAG = "shatteredislands_rite_book";
    @Unique
    private ItemStack shatteredislands$book = ItemStack.EMPTY;
    @Unique
    private long shatteredislands$riteStart = -1;
    @Unique
    private int shatteredislands$riteDistance;

    private EnchantingTableBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public ItemStack shatteredislands$book() {
        return shatteredislands$book;
    }

    @Override
    public void shatteredislands$setBook(ItemStack book) {
        shatteredislands$book = book;
    }

    @Override
    public long shatteredislands$riteStart() {
        return shatteredislands$riteStart;
    }

    @Override
    public int shatteredislands$riteDistance() {
        return shatteredislands$riteDistance;
    }

    @Override
    public void shatteredislands$setRite(long start, int distance) {
        shatteredislands$riteStart = start;
        shatteredislands$riteDistance = distance;
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void shatteredislands$save(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo info) {
        if (!shatteredislands$book.isEmpty()) {
            tag.put(shatteredislands$TAG, shatteredislands$book.save(registries));
        }
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void shatteredislands$load(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo info) {
        shatteredislands$book = tag.contains(shatteredislands$TAG)
                ? ItemStack.parseOptional(registries, tag.getCompound(shatteredislands$TAG)) : ItemStack.EMPTY;
        // The rite's timing only comes in updates sent to players; a saved table has none.
        shatteredislands$riteStart = tag.contains("shatteredislands_rite_start") ? tag.getLong("shatteredislands_rite_start") : -1;
        shatteredislands$riteDistance = tag.getInt("shatteredislands_rite_distance");
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        // Never empty: the game drops an empty update, and "the book is gone" would never arrive.
        tag.putBoolean("shatteredislands_rite_sync", true);
        if (shatteredislands$riteStart >= 0) {
            tag.putLong("shatteredislands_rite_start", shatteredislands$riteStart);
            tag.putInt("shatteredislands_rite_distance", shatteredislands$riteDistance);
        }
        return tag;
    }
}
