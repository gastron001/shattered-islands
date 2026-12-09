package com.example.shatteredislands.mixin.sable;

import com.example.shatteredislands.compat.SableRiftShips;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.BitSet;

/**
 * A new ship in the overworld or the Shattered Islands never takes a storage slot (plot) that a ship
 * holds in the other of the two. Sable counts slots per dimension, and a ship keeps its slot when it
 * goes through a rift, so it could not go through to where its slot is taken (see SableRiftShips).
 */
@Mixin(SubLevelContainer.class)
public abstract class SubLevelContainerMixin {
    @WrapOperation(method = "getFirstEmptyPlot", at = @At(value = "INVOKE", target = "Ljava/util/BitSet;get(I)Z"))
    private boolean shatteredislands$takenAcrossRift(BitSet occupancy, int index, Operation<Boolean> original) {
        return original.call(occupancy, index)
                || SableRiftShips.slotTakenAcrossRift((SubLevelContainer) (Object) this, index);
    }
}
