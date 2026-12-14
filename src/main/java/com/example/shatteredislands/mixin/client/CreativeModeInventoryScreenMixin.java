package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.client.TabSections;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lays the mod tab's items out in sections (see client/TabSections). */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeModeInventoryScreenMixin {
    @Shadow
    private static CreativeModeTab selectedTab;

    @Inject(method = "selectTab", at = @At("TAIL"))
    private void shatteredislands$sections(CreativeModeTab tab, CallbackInfo ci) {
        TabSections.tabSelected((CreativeModeInventoryScreen) (Object) this, tab);
    }

    /** The tabs were built again while the screen is open (something newly discovered): the sections too. */
    @Inject(method = "refreshCurrentTabContents", at = @At("TAIL"))
    private void shatteredislands$refreshed(java.util.Collection<net.minecraft.world.item.ItemStack> items, CallbackInfo ci) {
        TabSections.tabSelected((CreativeModeInventoryScreen) (Object) this, selectedTab);
    }
}
