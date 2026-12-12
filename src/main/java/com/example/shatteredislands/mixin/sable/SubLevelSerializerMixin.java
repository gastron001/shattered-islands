package com.example.shatteredislands.mixin.sable;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.compat.SableSavedShips;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ships saved in the Shattered Islands before they reached down to y -128 keep their blocks' height (see SableSavedShips). */
@Mixin(SubLevelSerializer.class)
abstract class SubLevelSerializerMixin {
    @Inject(method = "fullyLoad", at = @At("HEAD"))
    private static void shatteredislands$oldHeight(ServerLevel level, SubLevelData ship, CallbackInfoReturnable<ServerSubLevel> info) {
        if (level.dimension().equals(ShatteredIslands.DIMENSION) && ship.fullTag().contains("plot")) {
            SableSavedShips.raise(ship.fullTag().getCompound("plot"), ship.uuid().toString(), level.getMinSection(), level.getHeight());
        }
    }
}
