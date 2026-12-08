package com.example.shatteredislands.compat;

import com.example.shatteredislands.ModTab;
import com.example.shatteredislands.ShatteredIslands;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps JEI's lists in line with what the player has found (see ModTab): the mod's items stay out
 * of its item list until they have been to the Shattered Islands, solarium items until they have
 * mined solarium ore, and the wings and their parts until discovered (see Discovery); every recipe
 * that makes or uses a hidden item is hidden too. Only loaded by JEI.
 */
@JeiPlugin
public class JeiCompat implements IModPlugin {
    private static IIngredientManager ingredients;
    private static IRecipeManager recipes;
    /** The mod's items JEI's list does not hold right now. */
    private static final Set<Item> hidden = new HashSet<>();
    /** The recipes JEI hides right now, by id. */
    private static final Set<ResourceLocation> hiddenRecipes = new HashSet<>();

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "jei");
    }

    /** Waking solarium on the Sunstone Pedestal, without Create (with it, Create's own categories show it). */
    @Override
    public void registerCategories(mezz.jei.api.registration.IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new JeiPedestalCategory(registration.getJeiHelpers().getGuiHelper()),
                new JeiRiteCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(mezz.jei.api.registration.IRecipeRegistration registration) {
        // A set of pages for each case of what the player knows Soaring is for; updateRecipes shows one.
        rites.clear();
        for (int known = 0; known < 4; known++) {
            List<RiteRecipes.Rite> set = RiteRecipes.all(known);
            rites.add(set);
            registration.addRecipes(JeiRiteCategory.TYPE, set);
        }
        if (!com.example.shatteredislands.solarium.Refining.CREATE) {
            registration.addRecipes(JeiPedestalCategory.TYPE, List.of(pedestal()));
        }
    }

    @Override
    public void registerRecipeCatalysts(mezz.jei.api.registration.IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalysts(JeiRiteCategory.TYPE, net.minecraft.world.item.Items.ENCHANTING_TABLE,
                com.example.shatteredislands.solarium.Refining.SUNSTONE_PEDESTAL.get());
        if (!com.example.shatteredislands.solarium.Refining.CREATE) {
            registration.addRecipeCatalysts(JeiPedestalCategory.TYPE, com.example.shatteredislands.solarium.Refining.SUNSTONE_PEDESTAL.get());
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        ingredients = runtime.getIngredientManager();
        recipes = runtime.getRecipeManager();
        // JEI fills its list from the creative tabs, so what it holds depends on when it did.
        hidden.clear();
        Set<Item> listed = new HashSet<>();
        for (ItemStack stack : ingredients.getAllItemStacks()) {
            listed.add(stack.getItem());
        }
        for (ItemStack stack : ModTab.allStacks()) {
            if (!listed.contains(stack.getItem())) {
                hidden.add(stack.getItem());
            }
        }
        hiddenRecipes.clear();
        // Books of Soaring: in the list (as JEI lists every enchanted book) and in its anvil pages.
        soaringStacks = new ArrayList<>();
        for (ItemStack stack : ingredients.getAllItemStacks()) {
            if (ModTab.soaringBook(stack)) {
                soaringStacks.add(stack);
            }
        }
        soaringAnvil = recipes.createRecipeLookup(RecipeTypes.ANVIL).includeHidden().get()
                .filter(recipe -> anyIs(recipe.getLeftInputs()) || anyIs(recipe.getRightInputs()) || anyIs(recipe.getOutputs()))
                .toList();
        soaringShown = true;
        update();
    }

    private static boolean anyIs(List<ItemStack> stacks) {
        return stacks.stream().anyMatch(ModTab::soaringBook);
    }

    /** Books of Soaring JEI knows of, its anvil pages with them, and whether they show now. */
    private static List<ItemStack> soaringStacks = List.of();
    private static List<mezz.jei.api.recipe.vanilla.IJeiAnvilRecipe> soaringAnvil = List.of();
    private static boolean soaringShown = true;

    /** Books of Soaring stay out of JEI, with every page they are in, until the player has had one or read the rite. */
    private static void updateSoaring() {
        boolean show = ModTab.soaringKnown();
        if (show == soaringShown) {
            return;
        }
        soaringShown = show;
        if (!soaringStacks.isEmpty()) {
            if (show) {
                ingredients.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, soaringStacks);
            } else {
                ingredients.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, soaringStacks);
            }
        }
        if (recipes != null && !soaringAnvil.isEmpty()) {
            if (show) {
                recipes.unhideRecipes(RecipeTypes.ANVIL, soaringAnvil);
            } else {
                recipes.hideRecipes(RecipeTypes.ANVIL, soaringAnvil);
            }
        }
    }

    @Override
    public void onRuntimeUnavailable() {
        ingredients = null;
        recipes = null;
    }

    /** Brings JEI in line with what the player has found. */
    public static void update() {
        if (ingredients == null) {
            return;
        }
        List<ItemStack> show = new ArrayList<>(), hide = new ArrayList<>();
        for (ItemStack stack : ModTab.allStacks()) {
            boolean wantHidden = ModTab.hiddenInViewers(stack.getItem());
            if (wantHidden && !hidden.contains(stack.getItem())) {
                hide.add(stack);
                hidden.add(stack.getItem());
            } else if (!wantHidden && hidden.remove(stack.getItem())) {
                show.add(stack);
            }
        }
        if (!hide.isEmpty()) {
            ingredients.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, hide);
        }
        if (!show.isEmpty()) {
            ingredients.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, show);
        }
        updateSoaring();
        if (recipes != null) {
            updateRecipes();
        }
    }

    /** Hides every recipe that makes or uses an item the player has not found, and shows the rest again. */
    private static void updateRecipes() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        var registries = minecraft.level.registryAccess();
        List<RecipeHolder<?>> hideNow = new ArrayList<>(), showNow = new ArrayList<>();
        for (RecipeHolder<?> holder : minecraft.level.getRecipeManager().getRecipes()) {
            boolean want = usesHidden(holder.value(), registries);
            if (want && hiddenRecipes.add(holder.id())) {
                hideNow.add(holder);
            } else if (!want && hiddenRecipes.remove(holder.id())) {
                showNow.add(holder);
            }
        }
        apply(true, hideNow);
        apply(false, showNow);

        // The rite, taught by book 2, shows once read: the one set of pages that fits what the
        // player knows it is for. Also refreshes JEI's view of the page.
        int known = RiteRecipes.known();
        boolean riteShown = ModTab.knows(com.example.shatteredislands.lore.Discovery.RITE_READ);
        for (int set = 0; set < rites.size(); set++) {
            if (rites.get(set).isEmpty()) {
                continue;
            }
            if (!riteShown || set != known) {
                recipes.hideRecipes(JeiRiteCategory.TYPE, rites.get(set));
            } else {
                recipes.unhideRecipes(JeiRiteCategory.TYPE, rites.get(set));
            }
        }
        if (!com.example.shatteredislands.solarium.Refining.CREATE) {
            boolean hide = !ModTab.knows(com.example.shatteredislands.lore.Discovery.INGOT_READ);  // taught by book 1, that alone
            // Also when nothing changed here: JEI hides a page whose catalyst (the pedestal) is not
            // in its item list, and caches that; hiding or showing a recipe makes it look again,
            // now that update() may have put the pedestal back in the list.
            if (hide) {
                recipes.hideRecipes(JeiPedestalCategory.TYPE, List.of(pedestal()));
            } else {
                recipes.unhideRecipes(JeiPedestalCategory.TYPE, List.of(pedestal()));
            }
        }
    }

    /**
     * The one pedestal page, kept so JEI can hide and show the same object again. Made on first
     * use: JEI creates this plugin while mods are still loading, before any item exists.
     */
    private static JeiPedestalCategory.Charging pedestal;
    /** The rite's pages, as given to JEI, one set per case of {@link RiteRecipes#known}, so the same objects can be hidden and shown. */
    private static final List<List<RiteRecipes.Rite>> rites = new ArrayList<>();

    private static JeiPedestalCategory.Charging pedestal() {
        if (pedestal == null) {
            pedestal = JeiPedestalCategory.Charging.pedestal();
        }
        return pedestal;
    }

    private static void apply(boolean hide, List<RecipeHolder<?>> holders) {
        List<RecipeHolder<?>> crafting = new ArrayList<>(), smelting = new ArrayList<>(), blasting = new ArrayList<>(),
                stonecutting = new ArrayList<>();
        java.util.Map<ResourceLocation, List<RecipeHolder<?>>> others = new java.util.HashMap<>();
        for (RecipeHolder<?> holder : holders) {
            RecipeType<?> type = holder.value().getType();
            if (type == RecipeType.CRAFTING) {
                crafting.add(holder);
            } else if (type == RecipeType.SMELTING) {
                smelting.add(holder);
            } else if (type == RecipeType.BLASTING) {
                blasting.add(holder);
            } else if (type == RecipeType.STONECUTTING) {
                stonecutting.add(holder);
            } else {
                ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.RECIPE_TYPE.getKey(type);
                if (key != null) {
                    others.computeIfAbsent(key, k -> new ArrayList<>()).add(holder);
                }
            }
        }
        apply(hide, RecipeTypes.CRAFTING, crafting);
        apply(hide, RecipeTypes.SMELTING, smelting);
        apply(hide, RecipeTypes.BLASTING, blasting);
        apply(hide, RecipeTypes.STONECUTTING, stonecutting);
        // Other mods' recipes (Create's sequenced assembly of the woken ingot) in their own pages,
        // where JEI has a page by the recipe type's name taking the recipe as it is.
        others.forEach((key, list) -> recipes.getRecipeType(key).ifPresent(type -> {
            try {
                apply(hide, type, list);
            } catch (RuntimeException e) {
                // that page takes its recipes in another form: left as it is
            }
        }));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void apply(boolean hide, mezz.jei.api.recipe.RecipeType type, List list) {
        if (list.isEmpty()) {
            return;
        }
        if (hide) {
            recipes.hideRecipes(type, list);
        } else {
            recipes.unhideRecipes(type, list);
        }
    }

    private static boolean usesHidden(Recipe<?> recipe, net.minecraft.core.HolderLookup.Provider registries) {
        List<ItemStack> inputs = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            inputs.addAll(List.of(ingredient.getItems()));
        }
        return ModTab.recipeHidden(recipe.getResultItem(registries), inputs);
    }
}
