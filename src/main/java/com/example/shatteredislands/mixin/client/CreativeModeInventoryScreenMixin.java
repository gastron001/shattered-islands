package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.client.TabSections;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lays the mod tab's items out in sections (see client/TabSections). */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeModeInventoryScreenMixin {
    @Inject(method = "selectTab", at = @At("TAIL"))
    private void shatteredislands$sections(CreativeModeTab tab, CallbackInfo ci) {
        TabSections.tabSelected((CreativeModeInventoryScreen) (Object) this, tab);
    }
}
