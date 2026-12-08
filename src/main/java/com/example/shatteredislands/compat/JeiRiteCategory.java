package com.example.shatteredislands.compat;

import com.example.shatteredislands.ShatteredIslands;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** The Soaring rite in JEI (see SoaringRite, RiteRecipes): the table and book in a circle of runes, the offerings on it. */
final class JeiRiteCategory extends AbstractRecipeCategory<RiteRecipes.Rite> {
    static final RecipeType<RiteRecipes.Rite> TYPE = RecipeType.create(ShatteredIslands.MOD_ID, "soaring_rite", RiteRecipes.Rite.class);
    private static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/jei_waking.png");
    private final IDrawableStatic arrow, sun, info, circle;

    JeiRiteCategory(IGuiHelper gui) {
        super(TYPE, Component.translatable("emi.category.shatteredislands.soaring_rite"),
                gui.createDrawableItemLike(Items.ENCHANTING_TABLE), RiteRecipes.WIDTH, RiteRecipes.HEIGHT);
        circle = gui.drawableBuilder(RiteRecipes.CIRCLE, 0, 0, 100, 100).setTextureSize(128, 128).build();
        arrow = gui.getRecipeArrow();
        sun = gui.drawableBuilder(ICONS, 0, 0, 20, 20).setTextureSize(64, 32).build();
        info = gui.drawableBuilder(ICONS, 20, 0, 10, 10).setTextureSize(64, 32).build();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RiteRecipes.Rite rite, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, RiteRecipes.BOOK_X + 1, RiteRecipes.BOOK_Y + 1).addItemStack(rite.in())
                .setStandardSlotBackground();
        List<ItemStack> offerings = RiteRecipes.offerings();
        for (int i = 0; i < 4; i++) {
            int[] at = RiteRecipes.OFFERING_SLOTS[i];
            builder.addSlot(RecipeIngredientRole.INPUT, at[0] + 1, at[1] + 1).addItemStack(offerings.get(i)).setStandardSlotBackground();
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, RiteRecipes.OUT_X + 1, RiteRecipes.OUT_Y + 1).addItemStack(rite.out())
                .setOutputSlotBackground();
        // What the book is for: an input to JEI, so the rite shows among the wings' and the sword's uses.
        for (int i = 0; i < rite.usedOn().size(); i++) {
            builder.addSlot(RecipeIngredientRole.INPUT, RiteRecipes.usedOnX(i) + 1, RiteRecipes.USED_Y + 1)
                    .addItemStack(rite.usedOn().get(i)).setStandardSlotBackground();
        }
    }

    @Override
    public void draw(RiteRecipes.Rite rite, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        circle.draw(graphics, 0, 0);
        RiteRecipes.drawTable(graphics);
        arrow.draw(graphics, RiteRecipes.ARROW_X, RiteRecipes.ARROW_Y);
        sun.draw(graphics, RiteRecipes.SUN_X, 0);
        info.draw(graphics, RiteRecipes.INFO_X, 0);
        RiteRecipes.drawDistance(graphics);
        RiteRecipes.drawUsedOn(graphics, rite);
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, RiteRecipes.Rite rite, IRecipeSlotsView slots, double mouseX, double mouseY) {
        if (mouseX >= RiteRecipes.INFO_X && mouseY < 10) {
            tooltip.add(Component.translatable("emi.category.shatteredislands.soaring_rite").withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("shatteredislands.rite.where").withStyle(ChatFormatting.GRAY));
            for (int line = 1; line <= 4; line++) {
                tooltip.add(Component.translatable("shatteredislands.rite.info_" + line).withStyle(ChatFormatting.GRAY));
            }
        } else if (RiteRecipes.overDistance(mouseX, mouseY)) {
            tooltip.add(Component.translatable("shatteredislands.rite.info_2"));
        } else if (mouseX >= RiteRecipes.SUN_X && mouseX < RiteRecipes.SUN_X + 20 && mouseY < 20) {
            tooltip.add(Component.translatable("shatteredislands.rite.where"));
        } else if (mouseX >= RiteRecipes.TABLE_X && mouseX < RiteRecipes.TABLE_X + 32 && mouseY >= RiteRecipes.TABLE_Y + 4
                && mouseY < RiteRecipes.TABLE_Y + 32) {
            tooltip.add(Items.ENCHANTING_TABLE.getDescription());
        }
    }
}
