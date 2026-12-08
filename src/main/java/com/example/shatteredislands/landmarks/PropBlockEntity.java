package com.example.shatteredislands.landmarks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The item a PropBlock is: saved as "item" ({id, count}), as the landmarks write it. */
public class PropBlockEntity extends BlockEntity {
    private ItemStack item = ItemStack.EMPTY;

    public PropBlockEntity(BlockPos pos, BlockState state) {
        super(LandmarkBlocks.PROP_ENTITY.get(), pos, state);
    }

    public ItemStack item() {
        return item;
    }

    /** On the client, at once when it is taken, without waiting for the server's word. */
    void clearShown() {
        item = ItemStack.EMPTY;
    }

    void setItem(ItemStack stack) {
        item = stack;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!item.isEmpty()) {
            tag.put("item", item.save(registries));
        }
        // Always something in the tag: an empty update is ignored on the client, which would go on
        // drawing an item already taken.
        tag.putBoolean("taken", item.isEmpty());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        item = tag.contains("item") ? ItemStack.parseOptional(registries, tag.getCompound("item")) : ItemStack.EMPTY;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
