package com.example.shatteredislands.mixin;

import com.example.shatteredislands.world.FogFloor;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.WaterFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The last few blocks of a stream that stops in mid-air (see FlowingFluidMixin) give off mist. */
@Mixin(WaterFluid.class)
public abstract class WaterFluidMixin {
    @Inject(method = "animateTick", at = @At("TAIL"))
    private void shatteredislands$mist(Level level, BlockPos pos, FluidState state, RandomSource random, CallbackInfo ci) {
        if (!level.dimension().equals(ShatteredIslands.DIMENSION) || state.isSource()) {
            return;
        }
        // How far above the open end of the stream this block is (0 = the last block).
        int above = -1;
        for (int down = 0; down <= FogFloor.MIST_BLOCKS; down++) {
            BlockPos below = pos.below(down + 1);
            if (level.getFluidState(below).isEmpty() && level.getBlockState(below).isAir()) {
                above = down;
                break;
            }
            if (level.getFluidState(below).isEmpty()) {
                return;  // lands on something: not a fading stream
            }
        }
        if (above < 0) {
            return;
        }
        int puffs = 3 + (FogFloor.MIST_BLOCKS - above) * 2;
        for (int i = 0; i < puffs; i++) {
            double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 1.6;
            double y = pos.getY() + random.nextDouble() - (above == 0 ? random.nextDouble() * 1.5 : 0);
            double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 1.6;
            level.addParticle(ParticleTypes.CLOUD, x, y, z, (random.nextDouble() - 0.5) * 0.05,
                    -0.02 - random.nextDouble() * 0.03, (random.nextDouble() - 0.5) * 0.05);
        }
    }
}
