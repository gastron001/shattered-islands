package com.example.shatteredislands.mixin;

import com.example.shatteredislands.world.PortalLinks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Takes over the destination of Shattered Islands portals and their Nether counterparts. */
@Mixin(NetherPortalBlock.class)
public abstract class NetherPortalBlockMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void shatteredislands$linkedDestination(ServerLevel level, Entity entity, BlockPos pos,
                                              CallbackInfoReturnable<DimensionTransition> cir) {
        if (PortalLinks.handles(level, pos)) {
            cir.setReturnValue(PortalLinks.destination(level, entity, pos));
        }
    }
}
