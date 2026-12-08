package com.example.shatteredislands.sunstone;

import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.wings.SoaringRite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

/**
 * What a sunstone pedestal holds, and how far a Dull Solarium Ingot on it has charged. It charges
 * only by day under open sky, a tick at a time, and is kept between days; after {@link #CHARGE_TICKS}
 * it becomes a Solarium Ingot. Never charges when Create is installed (see Refining).
 */
public class SunstonePedestalBlockEntity extends BlockEntity {
    /** Ticks of daylight a dull ingot needs: two and a half minutes. */
    public static final int CHARGE_TICKS = 3000;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.32f), 0.8f);

    private ItemStack held = ItemStack.EMPTY;
    private int charge;

    public SunstonePedestalBlockEntity(BlockPos pos, BlockState state) {
        super(Refining.SUNSTONE_PEDESTAL_ENTITY.get(), pos, state);
    }

    public ItemStack held() {
        return held;
    }

    /** How far the held item has charged, 0 to 1. */
    public float charge() {
        return (float) charge / CHARGE_TICKS;
    }

    public void setHeld(ItemStack stack) {
        held = stack;
        charge = 0;
        changed();
    }

    /** Whether the sun is on the pedestal's top now. */
    private boolean sunlit() {
        return level != null && level.isDay() && level.canSeeSky(worldPosition.above());
    }

    private boolean charging() {
        return !Refining.CREATE && held.is(Solarium.DULL_SOLARIUM_INGOT.get()) && sunlit();
    }

    void serverTick() {
        // Every half second: a table this pedestal stands north of glows if its rite could begin.
        if (level instanceof net.minecraft.server.level.ServerLevel server && server.getGameTime() % 10 == Math.floorMod(worldPosition.asLong(), 10)) {
            SoaringRite.showIfReady(server, worldPosition);
        }
        if (!charging()) {
            return;
        }
        charge++;
        if (charge >= CHARGE_TICKS) {
            held = new ItemStack(Solarium.SOLARIUM_INGOT.get());
            charge = 0;
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1, 1.4f);
            changed();
        } else if (charge % 100 == 0) {
            setChanged();   // keep the progress saved, without a block update every tick
        }
    }

    /** Motes of light gathering on the ingot while it charges. */
    void clientTick() {
        if (!charging() || level.random.nextInt(4) != 0) {
            return;
        }
        RandomSource random = level.random;
        double x = worldPosition.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.8;
        double z = worldPosition.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.8;
        double y = worldPosition.getY() + 1.6 + random.nextDouble() * 0.4;
        level.addParticle(random.nextInt(4) == 0 ? ParticleTypes.END_ROD : GOLD, x, y, z,
                (worldPosition.getX() + 0.5 - x) * 0.05, -0.03, (worldPosition.getZ() + 0.5 - z) * 0.05);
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
        if (!held.isEmpty()) {
            tag.put("held", held.save(registries));
        }
        tag.putInt("charge", charge);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        held = tag.contains("held") ? ItemStack.parseOptional(registries, tag.getCompound("held")) : ItemStack.EMPTY;
        charge = tag.getInt("charge");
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
