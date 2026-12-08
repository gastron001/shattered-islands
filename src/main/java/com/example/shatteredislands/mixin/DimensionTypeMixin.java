package com.example.shatteredislands.mixin;

import com.example.shatteredislands.world.ShatteredTime;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Long days and short nights in the Shattered Islands, see {@link ShatteredTime}. */
@Mixin(DimensionType.class)
public abstract class DimensionTypeMixin {
    @ModifyVariable(method = "timeOfDay", at = @At("HEAD"), argsOnly = true)
    private long shatteredislands$timeOfDay(long dayTime) {
        return shatteredislands$isShattered() ? ShatteredTime.toVanilla(dayTime) : dayTime;
    }

    @ModifyVariable(method = "moonPhase", at = @At("HEAD"), argsOnly = true)
    private long shatteredislands$moonPhase(long dayTime) {
        return shatteredislands$isShattered() ? ShatteredTime.toVanilla(dayTime) : dayTime;
    }

    private boolean shatteredislands$isShattered() {
        return ShatteredTime.EFFECTS.equals(((DimensionType) (Object) this).effectsLocation());
    }
}
