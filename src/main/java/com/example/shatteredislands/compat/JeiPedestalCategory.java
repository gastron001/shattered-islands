package com.example.shatteredislands.compat;

import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.SunstonePedestalBlockEntity;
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
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * JEI's page for waking solarium without Create (see Refining), laid out like Farmer's Delight's
 * rich soil decomposition: what goes in on the left, what comes out on the right, and between them
 * a picture of how it happens: the Sunstone Pedestal itself, drawn large, under the sun, with the
 * ingot floating over it and turning from dull to woken. An info mark in the corner lists the
 * conditions; the arrows give the time it takes.
 */
final class JeiPedestalCategory extends AbstractRecipeCategory<JeiPedestalCategory.Charging> {
    /** One charging: a dull ingot in, a Solarium Ingot out, after this many ticks of daylight. */
    record Charging(ItemStack in, ItemStack out, int ticks) {
        static Charging pedestal() {
            return new Charging(new ItemStack(Solarium.DULL_SOLARIUM_INGOT.get()), new ItemStack(Solarium.SOLARIUM_INGOT.get()),
                    SunstonePedestalBlockEntity.CHARGE_TICKS);
        }
    }

    static final RecipeType<Charging> TYPE = RecipeType.create(ShatteredIslands.MOD_ID, "pedestal_charging", Charging.class);
    private static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/jei_waking.png");
    private static final int WIDTH = 150, HEIGHT = 64;
    private static final int IN_X = 4, OUT_X = 128, SLOT_Y = 27, INFO_X = 140, INFO_Y = 0;

    private final IDrawableStatic arrow, sun, info;

    JeiPedestalCategory(IGuiHelper gui) {
        super(TYPE, Component.translatable("emi.category.shatteredislands.solarium_refining"),
                gui.createDrawableItemLike(Refining.SUNSTONE_PEDESTAL.get()), WIDTH, HEIGHT);
        arrow = gui.getRecipeArrow();
        sun = gui.drawableBuilder(ICONS, 0, 0, 20, 20).setTextureSize(64, 32).build();
        info = gui.drawableBuilder(ICONS, 20, 0, 10, 10).setTextureSize(64, 32).build();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Charging recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, IN_X, SLOT_Y).addItemStack(recipe.in()).setStandardSlotBackground();
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X, SLOT_Y).addItemStack(recipe.out()).setStandardSlotBackground();
        // The pedestal is drawn large in draw(); JEI lists it as the catalyst beside the page.
        builder.addInvisibleIngredients(RecipeIngredientRole.CATALYST).addItemStack(new ItemStack(Refining.SUNSTONE_PEDESTAL.get()));
    }

    @Override
    public void draw(Charging recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 26, SLOT_Y + 1);
        arrow.draw(graphics, 100, SLOT_Y + 1);
        sun.draw(graphics, 88, 0);
        info.draw(graphics, INFO_X, INFO_Y);
        // The pedestal, large, standing where the scene's ground is.
        graphics.pose().pushPose();
        graphics.pose().translate(59, 30, 0);
        graphics.pose().scale(2, 2, 1);
        graphics.renderItem(new ItemStack(Refining.SUNSTONE_PEDESTAL.get()), 0, 0);
        graphics.pose().popPose();
        // The ingot over it, bobbing, dull for a while and then woken.
        long time = Util.getMillis();
        boolean woken = time % 4000 >= 2600;
        float bob = Mth.sin(time / 400f) * 1.5f;
        graphics.pose().pushPose();
        graphics.pose().translate(67, 10 + bob, 100);
        graphics.renderItem(woken ? recipe.out() : recipe.in(), 0, 0);
        graphics.pose().popPose();
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, Charging recipe, IRecipeSlotsView slots, double mouseX, double mouseY) {
        if (mouseX >= INFO_X && mouseX < INFO_X + 10 && mouseY >= INFO_Y && mouseY < INFO_Y + 10) {
            tooltip.add(Component.translatable("jei.shatteredislands.waking.title").withStyle(ChatFormatting.GOLD));
            for (int line = 1; line <= 3; line++) {
                tooltip.add(Component.translatable("jei.shatteredislands.waking.info_" + line).withStyle(ChatFormatting.GRAY));
            }
        } else if (mouseY >= SLOT_Y && mouseY < SLOT_Y + 18 && (mouseX >= 26 && mouseX < 50 || mouseX >= 100 && mouseX < 124)) {
            tooltip.add(Component.translatable("emi.shatteredislands.refining.time", recipe.ticks() / 20));
        } else if (mouseX >= 86 && mouseX < 110 && mouseY < 20) {
            tooltip.add(Component.translatable("emi.shatteredislands.refining.pedestal"));
        } else if (mouseX >= 59 && mouseX < 91 && mouseY >= 30 && mouseY < 62) {
            tooltip.add(Refining.SUNSTONE_PEDESTAL.get().getName());
        }
    }
}
