package com.example.shatteredislands.mixin;

import com.example.shatteredislands.AdvancementOrder;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The mod's advancements are earned in tree order: a criterion of one whose parent is not done yet
 * does not count now, but is kept and counts once the parent is earned (see AdvancementOrder).
 */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
    @Shadow
    private ServerPlayer player;

    @Inject(method = "award", at = @At("HEAD"), cancellable = true)
    private void shatteredislands$parentFirst(AdvancementHolder advancement, String criterion, CallbackInfoReturnable<Boolean> cir) {
        if (!AdvancementOrder.ready(player, advancement)) {
            AdvancementOrder.hold(player, advancement, criterion);
            cir.setReturnValue(false);
        }
    }
}
