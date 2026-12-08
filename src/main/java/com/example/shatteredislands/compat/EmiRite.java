package com.example.shatteredislands.compat;

import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.ShatteredIslands;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** The Soaring rite in EMI (see SoaringRite, RiteRecipes): the table and book in a circle of runes, the offerings on it. */
final class EmiRite {
    static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "soaring_rite"), EmiStack.of(Items.ENCHANTING_TABLE));
    private static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/jei_waking.png");

    private EmiRite() {}

    static void register(EmiRegistry registry) {
        registry.addCategory(CATEGORY);
        registry.addWorkstation(CATEGORY, EmiStack.of(Items.ENCHANTING_TABLE));
        registry.addWorkstation(CATEGORY, EmiStack.of(Refining.SUNSTONE_PEDESTAL.get()));
        // Taught by book 2: no pages until its rite has been read. EMI reloads when that changes.
        if (!com.example.shatteredislands.ModTab.knows(com.example.shatteredislands.lore.Discovery.RITE_READ)) {
            return;
        }
        for (RiteRecipes.Rite rite : RiteRecipes.all(RiteRecipes.known())) {
            registry.addRecipe(new Page(rite));
        }
    }

    private static final class Page extends BasicEmiRecipe {
        private final List<ItemStack> offerings = RiteRecipes.offerings();
        private final List<ItemStack> usedOn;

        Page(RiteRecipes.Rite rite) {
            super(CATEGORY, ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "/soaring_rite/" + rite.level()),
                    RiteRecipes.WIDTH, RiteRecipes.HEIGHT);
            List<EmiIngredient> in = new ArrayList<>();
            in.add(EmiStack.of(rite.in()));
            for (ItemStack offering : offerings) {
                in.add(EmiStack.of(offering));
            }
            this.inputs = in;
            // What the book is for, as catalysts: the rite shows among the wings' and the sword's uses.
            List<EmiIngredient> catalysts = new ArrayList<>(List.of(EmiStack.of(Items.ENCHANTING_TABLE), EmiStack.of(Refining.SUNSTONE_PEDESTAL.get())));
            for (ItemStack target : rite.usedOn()) {
                catalysts.add(EmiStack.of(target));
            }
            this.catalysts = catalysts;
            this.usedOn = rite.usedOn();
            this.outputs = List.of(EmiStack.of(rite.out()));
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            // Like an altar in a circle: the table large in the middle, the book over it, the
            // offerings on the ring of runes around it.
            widgets.addTexture(RiteRecipes.CIRCLE, 0, 0, 100, 100, 0, 0, 100, 100, 128, 128);
            widgets.addDrawable(0, 0, 100, 100, (graphics, mouseX, mouseY, delta) -> RiteRecipes.drawTable(graphics));
            widgets.addTooltipText(List.of(Items.ENCHANTING_TABLE.getDescription()),
                    RiteRecipes.TABLE_X, RiteRecipes.TABLE_Y + 4, 32, 28);
            widgets.addSlot(inputs.get(0), RiteRecipes.BOOK_X, RiteRecipes.BOOK_Y);
            for (int i = 0; i < 4; i++) {
                int[] at = RiteRecipes.OFFERING_SLOTS[i];
                widgets.addSlot(inputs.get(1 + i), at[0], at[1]);
            }
            widgets.addTexture(EmiTexture.EMPTY_ARROW, RiteRecipes.ARROW_X, RiteRecipes.ARROW_Y);
            widgets.addDrawable(RiteRecipes.DISTANCE_X, 0, RiteRecipes.DISTANCE_W, RiteRecipes.HEIGHT,
                    (graphics, mouseX, mouseY, delta) -> {
                        graphics.pose().pushPose();
                        graphics.pose().translate(-RiteRecipes.DISTANCE_X, 0, 0);
                        RiteRecipes.drawDistance(graphics);
                        graphics.pose().popPose();
                    });
            widgets.addTooltipText(List.of(Component.translatable("shatteredislands.rite.info_2")),
                    RiteRecipes.DISTANCE_X, RiteRecipes.DISTANCE_Y - 3, RiteRecipes.DISTANCE_W, 28);
            widgets.addSlot(outputs.get(0), RiteRecipes.OUT_X - 4, RiteRecipes.OUT_Y - 4).large(true).recipeContext(this);
            if (!usedOn.isEmpty()) {
                widgets.addText(RiteRecipes.usedOnLabel(), 0, RiteRecipes.USED_Y + 5, 0xFF404040, false);
                for (int i = 0; i < usedOn.size(); i++) {
                    widgets.addSlot(EmiStack.of(usedOn.get(i)), RiteRecipes.usedOnX(i), RiteRecipes.USED_Y);
                }
            }
            widgets.addTexture(ICONS, RiteRecipes.SUN_X, 0, 20, 20, 0, 0, 20, 20, 64, 32);
            widgets.addTooltipText(List.of(Component.translatable("shatteredislands.rite.where")), RiteRecipes.SUN_X, 0, 20, 20);
            widgets.addTexture(ICONS, RiteRecipes.INFO_X, 0, 10, 10, 20, 0, 10, 10, 64, 32);
            widgets.addTooltipText(List.of(
                    Component.translatable("emi.category.shatteredislands.soaring_rite").withStyle(ChatFormatting.GOLD),
                    Component.translatable("shatteredislands.rite.where").withStyle(ChatFormatting.GRAY),
                    Component.translatable("shatteredislands.rite.info_1").withStyle(ChatFormatting.GRAY),
                    Component.translatable("shatteredislands.rite.info_2").withStyle(ChatFormatting.GRAY),
                    Component.translatable("shatteredislands.rite.info_3").withStyle(ChatFormatting.GRAY),
                    Component.translatable("shatteredislands.rite.info_4").withStyle(ChatFormatting.GRAY)), RiteRecipes.INFO_X, 0, 10, 10);
        }
    }
}
