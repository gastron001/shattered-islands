package com.example.shatteredislands.mixin;

import com.example.shatteredislands.world.FogFloor;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In the Shattered Islands a stream of water (or lava) pouring off an island stops after falling
 * {@link FogFloor#MAX_FALL} blocks, and always above the fog ({@link FogFloor#VANISH_Y}): it spreads
 * no further, so it never floods the bottom of the world. Where it ends it fades into mist
 * (see WaterFluidMixin).
 */
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {
    @Inject(method = "spread", at = @At("HEAD"), cancellable = true)
    private void shatteredislands$fadeOut(Level level, BlockPos pos, FluidState state, CallbackInfo ci) {
        if (level.dimension().equals(ShatteredIslands.DIMENSION) && FogFloor.streamEnds(level, pos, state)) {
            ci.cancel();
        }
    }
}
