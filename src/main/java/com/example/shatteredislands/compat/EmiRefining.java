package com.example.shatteredislands.compat;

import com.example.shatteredislands.sunstone.LiquidSunstone;
import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.Sunstone;
import com.example.shatteredislands.sunstone.SunstonePedestalBlockEntity;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows in EMI how solarium is woken (see Refining). Waking is not a recipe EMI can read:
 * without Create, a dull ingot charging on a Sunstone Pedestal by day, drawn like JEI's page for it
 * (JeiPedestalCategory, after Farmer's Delight's decomposition page). With Create the waking is
 * a real Create recipe (sequenced assembly, like the sturdy sheet), but Create only speaks to JEI:
 * with JEI installed too, EMI shows Create's recipes, ours among them, in Create's own categories,
 * so nothing is added here; without JEI, a short summary of the Create steps stands in for them.
 */
final class EmiRefining {
    static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
            ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "solarium_refining"),
            EmiStack.of(Solarium.SOLARIUM_INGOT.get()));
    private static final int TEXT = 0xFF404040;

    private EmiRefining() {}

    static void register(EmiRegistry registry) {
        if (!Refining.CREATE) {
            // Always our own page: EMI does not take JEI pages from a mod that has an EMI plugin,
            // and JEI hides ours until the pedestal is in its item list anyway.
            registry.addCategory(CATEGORY);
            registry.addWorkstation(CATEGORY, EmiStack.of(Refining.SUNSTONE_PEDESTAL.get()));
            registry.addRecipe(new Pedestal());
            return;
        }
        if (net.neoforged.fml.ModList.get().isLoaded("jei")) {
            return;   // with JEI, EMI shows Create's own pages, the sequenced assembly among them
        }
        registry.addCategory(CATEGORY);
        EmiStack spout = create("spout"), press = create("mechanical_press"), mixer = create("mechanical_mixer"),
                millstone = create("millstone");
        for (EmiStack station : new EmiStack[]{spout, press, mixer, millstone}) {
            if (!station.isEmpty()) {
                registry.addWorkstation(CATEGORY, station);
            }
        }
        registry.addRecipe(new Step("spout", List.of(EmiStack.of(Solarium.DULL_SOLARIUM_INGOT.get()),
                EmiStack.of(LiquidSunstone.SOURCE.get(), 250)), spout, EmiStack.of(Solarium.SOLARIUM_INGOT.get()),
                Component.translatable("emi.shatteredislands.refining.spout"), 0));
        registry.addRecipe(new Step("mixing", List.of(EmiStack.of(LiquidSunstone.SUNSTONE_POWDER.get()),
                EmiStack.of(Fluids.WATER, 1000)), mixer, EmiStack.of(LiquidSunstone.SOURCE.get(), 1000),
                Component.translatable("emi.shatteredislands.refining.mixing"), 0));
        registry.addRecipe(new Step("milling", List.of(EmiStack.of(Sunstone.SUNSTONE.get())), millstone,
                EmiStack.of(LiquidSunstone.SUNSTONE_POWDER.get()),
                Component.translatable("emi.shatteredislands.refining.milling"), 0));
    }

    private static EmiStack create(String name) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", name));
        return item == Items.AIR ? EmiStack.EMPTY : EmiStack.of(item);
    }

    /**
     * The pedestal page, laid out like JeiPedestalCategory: the dull ingot on the left, the woken
     * one on the right, and between them the pedestal drawn large under the sun with the ingot
     * floating over it, turning from dull to woken; an info mark with the conditions.
     */
    private static final class Pedestal extends BasicEmiRecipe {
        private static final ResourceLocation ICONS =
                ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "textures/gui/jei_waking.png");
        private static final int SLOT_Y = 26, INFO_X = 140;

        Pedestal() {
            super(CATEGORY, ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "/refining/pedestal"), 150, 64);
            this.inputs = List.of(EmiStack.of(Solarium.DULL_SOLARIUM_INGOT.get()));
            this.catalysts = List.of(EmiStack.of(Refining.SUNSTONE_PEDESTAL.get()));
            this.outputs = List.of(EmiStack.of(Solarium.SOLARIUM_INGOT.get()));
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            widgets.addSlot(inputs.get(0), 3, SLOT_Y);
            widgets.addSlot(outputs.get(0), 127, SLOT_Y).recipeContext(this);
            int ticks = SunstonePedestalBlockEntity.CHARGE_TICKS;
            widgets.addFillingArrow(26, SLOT_Y + 1, ticks * 50);
            widgets.addTexture(EmiTexture.EMPTY_ARROW, 100, SLOT_Y + 1);
            List<Component> time = List.of(Component.translatable("emi.shatteredislands.refining.time", ticks / 20));
            widgets.addTooltipText(time, 26, SLOT_Y + 1, 24, 17);
            widgets.addTooltipText(time, 100, SLOT_Y + 1, 24, 17);
            widgets.addTexture(ICONS, 88, 0, 20, 20, 0, 0, 20, 20, 64, 32);
            widgets.addTooltipText(List.of(Component.translatable("emi.shatteredislands.refining.pedestal")), 88, 0, 20, 20);
            widgets.addTexture(ICONS, INFO_X, 0, 10, 10, 20, 0, 10, 10, 64, 32);
            widgets.addTooltipText(List.of(
                    Component.translatable("jei.shatteredislands.waking.title").withStyle(net.minecraft.ChatFormatting.GOLD),
                    Component.translatable("jei.shatteredislands.waking.info_1").withStyle(net.minecraft.ChatFormatting.GRAY),
                    Component.translatable("jei.shatteredislands.waking.info_2").withStyle(net.minecraft.ChatFormatting.GRAY),
                    Component.translatable("jei.shatteredislands.waking.info_3").withStyle(net.minecraft.ChatFormatting.GRAY)),
                    INFO_X, 0, 10, 10);
            ItemStack pedestal = new ItemStack(Refining.SUNSTONE_PEDESTAL.get());
            ItemStack dull = new ItemStack(Solarium.DULL_SOLARIUM_INGOT.get()), woken = new ItemStack(Solarium.SOLARIUM_INGOT.get());
            widgets.addDrawable(58, 10, 34, 54, (graphics, mouseX, mouseY, delta) -> {
                // The pedestal, large, and the ingot bobbing over it, dull a while and then woken.
                graphics.pose().pushPose();
                graphics.pose().translate(1, 20, 0);
                graphics.pose().scale(2, 2, 1);
                graphics.renderItem(pedestal, 0, 0);
                graphics.pose().popPose();
                long now = net.minecraft.Util.getMillis();
                graphics.pose().pushPose();
                graphics.pose().translate(9, net.minecraft.util.Mth.sin(now / 400f) * 1.5f, 100);
                graphics.renderItem(now % 4000 >= 2600 ? woken : dull, 0, 0);
                graphics.pose().popPose();
            });
            widgets.addTooltipText(List.of(Refining.SUNSTONE_PEDESTAL.get().getName()), 59, 30, 32, 32);
        }
    }

    /** One step: inputs, where it happens, what comes out, and a line on how. */
    private static final class Step extends BasicEmiRecipe {
        private final EmiStack station;
        private final Component note;
        private final int ticks;

        Step(String name, List<EmiIngredient> in, EmiStack station, EmiStack out, Component note, int ticks) {
            super(CATEGORY, ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "/refining/" + name), 134, 40);
            this.inputs = new ArrayList<>(in);
            this.station = station;
            if (!station.isEmpty()) {
                this.catalysts = List.of(station);
            }
            this.outputs = List.of(out);
            this.note = note;
            this.ticks = ticks;
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            int x = 0;
            for (EmiIngredient in : inputs) {
                widgets.addSlot(in, x, 0);
                x += 18;
            }
            if (!station.isEmpty()) {
                widgets.addSlot(station, x + 4, 0).catalyst(true);
                x += 22;
            }
            if (ticks > 0) {
                widgets.addFillingArrow(x + 4, 1, ticks * 50);
                widgets.addTooltipText(List.of(Component.translatable("emi.shatteredislands.refining.time", ticks / 20)),
                        x + 4, 1, 24, 17);
            } else {
                widgets.addTexture(EmiTexture.EMPTY_ARROW, x + 4, 1);
            }
            widgets.addSlot(outputs.get(0), x + 32, 0).recipeContext(this);
            widgets.addText(note, 0, 24, TEXT, false);
        }
    }
}
