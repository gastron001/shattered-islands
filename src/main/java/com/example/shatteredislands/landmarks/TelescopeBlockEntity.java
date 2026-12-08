package com.example.shatteredislands.landmarks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where a telescope points: yaw and pitch in degrees, as an entity's (yaw 0 south, pitch up
 * negative). Saved as "yaw" and "pitch". The client turns its drawn tube smoothly after it.
 */
public class TelescopeBlockEntity extends BlockEntity {
    private static final float LOWEST = 15, HIGHEST = -75;

    private float yaw, pitch = -25;
    /** Client only: where the tube is drawn now, catching up with yaw and pitch. */
    public float shownYaw = Float.NaN, shownPitch;

    public TelescopeBlockEntity(BlockPos pos, BlockState state) {
        super(LandmarkBlocks.TELESCOPE_ENTITY.get(), pos, state);
        yaw = state.getValue(TelescopeBlock.FACING).toYRot();
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    /** Turns towards (yaw, pitch) by at most step degrees each way. */
    void aim(float targetYaw, float targetPitch, float step) {
        float dy = Mth.clamp(Mth.wrapDegrees(targetYaw - yaw), -step, step);
        float dp = Mth.clamp(Mth.clamp(targetPitch, HIGHEST, LOWEST) - pitch, -step, step);
        if (Math.abs(dy) < 0.05f && Math.abs(dp) < 0.05f) {
            return;
        }
        yaw = Mth.wrapDegrees(yaw + dy);
        pitch += dp;
        setChanged();
        if (level != null) {
            if (level.getGameTime() % 8 == 0) {
                level.playSound(null, worldPosition, SoundEvents.SPYGLASS_USE, SoundSource.BLOCKS, 0.25f, 0.6f);
            }
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("yaw")) {
            yaw = tag.getFloat("yaw");
            pitch = tag.getFloat("pitch");
        }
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
