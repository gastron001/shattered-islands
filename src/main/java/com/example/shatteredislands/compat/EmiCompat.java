package com.example.shatteredislands.compat;

import com.example.shatteredislands.ModTab;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiReloadManager;

/**
 * Keeps EMI's lists in line with what the player has found (see ModTab): the mod's items stay out
 * of its item list until they have been to the Shattered Islands, solarium items until they have
 * mined solarium ore, and the wings and their parts until discovered (see Discovery); every recipe
 * that makes or uses a hidden item is hidden too, and those the books teach until read (ModTab#recipeHidden). Also shows how solarium is woken (EmiRefining).
 * Only loaded by EMI.
 */
@EmiEntrypoint
public class EmiCompat implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        EmiRefining.register(registry);
        EmiRite.register(registry);
        registry.removeEmiStacks(stack -> !stack.getItemStack().isEmpty() && (ModTab.hiddenInViewers(stack.getItemStack().getItem())
                || ModTab.soaringHidden(stack.getItemStack())));
        registry.removeRecipes(EmiCompat::usesHidden);
    }

    private static boolean usesHidden(EmiRecipe recipe) {
        java.util.List<net.minecraft.world.item.ItemStack> inputs = new java.util.ArrayList<>();
        for (EmiIngredient ingredient : recipe.getInputs()) {
            for (EmiStack stack : ingredient.getEmiStacks()) {
                inputs.add(stack.getItemStack());
            }
        }
        for (EmiIngredient catalyst : recipe.getCatalysts()) {
            for (EmiStack stack : catalyst.getEmiStacks()) {
                if (ModTab.soaringHidden(stack.getItemStack())) {
                    return true;
                }
            }
        }
        if (recipe.getOutputs().isEmpty()) {
            return ModTab.recipeHidden(null, inputs);
        }
        for (EmiStack stack : recipe.getOutputs()) {
            if (ModTab.recipeHidden(stack.getItemStack(), inputs)) {
                return true;
            }
        }
        return false;
    }


    /**
     * Called when what the player has found changes: EMI reloads and asks {@link #register} again.
     * Also while EMI is still loading (as it is just after joining, when the discoveries arrive):
     * reload() then restarts that load, which would otherwise finish with the old, all-hidden lists.
     * Before EMI has started at all there is nothing to do: its first load reads the new state.
     */
    public static void update() {
        if (EmiReloadManager.getStatus() > 0) {
            EmiReloadManager.reload();
        }
    }
}
