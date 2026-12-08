package com.example.shatteredislands.mixin;

import com.example.shatteredislands.solarium.SolariumMultitoolItem;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Who holds the Solarium Multitool in their main hand never grows hungry: no exhaustion counts, from anything. */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "causeFoodExhaustion", at = @At("HEAD"), cancellable = true)
    private void shatteredislands$tireless(float exhaustion, CallbackInfo info) {
        if (((Player) (Object) this).getMainHandItem().getItem() instanceof SolariumMultitoolItem) {
            info.cancel();
        }
    }
}
