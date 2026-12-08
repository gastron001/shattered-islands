package com.example.shatteredislands.rift;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Nameable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * A sword pedestal's id (its own, for the swords that remember it), the name engraved on it, and
 * the sword set in it, whose charge comes back while it rests here (see SwordRifts).
 */
public class SwordPedestalBlockEntity extends BlockEntity implements Nameable {
    private UUID id;
    private Component name = Component.empty();
    /** Whether the name was given at an anvil (kept when the pedestal is broken), not the biome's. */
    private boolean custom;
    private ItemStack sword = ItemStack.EMPTY;

    public SwordPedestalBlockEntity(BlockPos pos, BlockState state) {
        super(SwordRifts.PEDESTAL_ENTITY.get(), pos, state);
    }

    public UUID id() {
        return id;
    }

    @Override
    public Component getName() {
        return name;
    }

    public Component name() {
        return name;
    }

    @Override
    public Component getCustomName() {
        return custom ? name : null;
    }

    public ItemStack sword() {
        return sword;
    }

    /** Gives the pedestal a new id and its name, and enters it in the world's list. */
    void engrave(ServerLevel level, Component customName) {
        id = UUID.randomUUID();
        custom = customName != null;
        name = custom ? customName : level.getBiome(worldPosition).unwrapKey()
                .<Component>map(key -> Component.translatable(Util.makeDescriptionId("biome", key.location())))
                .orElse(Component.translatable("shatteredislands.sword_pedestal.unnamed"));
        enter(level);
        changed();
    }

    private void enter(ServerLevel level) {
        SwordRifts.Registry.get(level.getServer()).put(id, new SwordRifts.Pedestal(level.dimension(), worldPosition,
                getBlockState().getValue(SwordPedestalBlock.FACING), name));
    }

    void setSword(ItemStack stack) {
        sword = stack;
        changed();
    }

    void serverTick() {
        if (!sword.isEmpty() && level != null && sword.has(SwordRifts.CHARGE.get())) {
            SwordRifts.rest(sword, level);
            setChanged();
        }
    }

    /** A new name, from a name tag: the swords that remember this pedestal will show it. */
    void rename(ServerLevel level, Component newName) {
        name = newName;
        custom = true;
        if (id != null) {
            enter(level);
        }
        changed();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // Keep the world's list right if the block was turned (structure placement) since.
        if (level instanceof ServerLevel server && id != null) {
            SwordRifts.Pedestal known = SwordRifts.Registry.get(server.getServer()).find(id);
            if (known == null || !known.pos().equals(worldPosition) || known.facing() != getBlockState().getValue(SwordPedestalBlock.FACING)) {
                enter(server);
            }
        }
    }

    private void changed() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (id != null) {
            tag.putUUID("id", id);
        }
        tag.putString("name", Component.Serializer.toJson(name, registries));
        tag.putBoolean("custom", custom);
        if (!sword.isEmpty()) {
            tag.put("sword", sword.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        id = tag.hasUUID("id") ? tag.getUUID("id") : null;
        Component loaded = tag.contains("name") ? Component.Serializer.fromJson(tag.getString("name"), registries) : null;
        name = loaded == null ? Component.empty() : loaded;
        custom = tag.getBoolean("custom");
        sword = tag.contains("sword") ? ItemStack.parseOptional(registries, tag.getCompound("sword")) : ItemStack.EMPTY;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", Component.Serializer.toJson(name, registries));
        if (!sword.isEmpty()) {
            tag.put("sword", sword.save(registries));
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
