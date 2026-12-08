package com.example.shatteredislands.sunstone;

import com.example.shatteredislands.world.MagicStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Held by a sunstone focus or a magic anchor. The end of a magic link that draws it: where the other end is (relative to this block) and a
 * seed that shapes its curve. A focus with no other end draws nothing.
 */
public class SunstoneFocusBlockEntity extends BlockEntity {
    public static final String TARGET = "target", SEED = "seed";
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.32f), 1.1f);

    private BlockPos target = BlockPos.ZERO;
    private long seed;

    public SunstoneFocusBlockEntity(BlockPos pos, BlockState state) {
        super(Sunstone.SUNSTONE_FOCUS_ENTITY.get(), pos, state);
    }

    /** The other end, relative to this block; zero if there is none. */
    public BlockPos target() {
        return target;
    }

    public long seed() {
        return seed;
    }

    public boolean linked() {
        return !target.equals(BlockPos.ZERO);
    }

    /** Sparks drifting along the stream (only near the viewer: particles are not drawn far away). */
    void clientTick() {
        if (!linked() || level == null) {
            return;
        }
        RandomSource random = level.random;
        float time = level.getGameTime();
        for (int i = 0; i < 2; i++) {
            double t = random.nextDouble();
            Vec3 p = MagicStream.point(this, t, time);
            Vec3 ahead = MagicStream.point(this, Math.min(1, t + 0.02), time).subtract(p).normalize().scale(0.08);
            level.addParticle(random.nextInt(3) == 0 ? ParticleTypes.END_ROD : GOLD,
                    p.x, p.y, p.z, ahead.x, ahead.y, ahead.z);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int[] t = tag.getIntArray(TARGET);
        target = t.length == 3 ? new BlockPos(t[0], t[1], t[2]) : BlockPos.ZERO;
        seed = tag.getLong(SEED);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putIntArray(TARGET, new int[]{target.getX(), target.getY(), target.getZ()});
        tag.putLong(SEED, seed);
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
