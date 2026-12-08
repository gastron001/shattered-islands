package com.example.shatteredislands.client.lore;

import com.example.shatteredislands.ModTab;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.wings.Wings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Items not yet discovered (see ModTab#unknown) look unknown wherever they are drawn: in
 * inventories, the books, JEI and EMI alike (the dull and the woken ingot, the wings' parts). Their
 * models switch to a dark silhouette with a "?"
 * (the "shatteredislands:unknown" property, see the item models), and their tooltip says only
 * what kind of thing it is, and that it is not yet discovered.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class UnknownItems {
    private static final ResourceLocation UNKNOWN = ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "unknown");

    private UnknownItems() {}

    /** Called from client setup, on the main thread. */
    public static void registerProperties() {
        for (Item item : new Item[]{Solarium.DULL_SOLARIUM_INGOT.get(), Solarium.SOLARIUM_INGOT.get(), Wings.SOLARIUM_STRUT.get(),
                Wings.SUNHEART.get()}) {
            ItemProperties.register(item, UNKNOWN, (stack, level, entity, seed) -> ModTab.unknown(stack) ? 1 : 0);
        }
    }

    /** Something the books' recipes may need was found (see Discovery#NoticePayload): a toast with it. */
    public static void notice(ItemStack stack) {
        net.minecraft.client.Minecraft.getInstance().getToasts().addToast(new UsageToast(stack));
    }

    /** "Might be of use": the item, its name, and that the player has read of something like it. */
    private record UsageToast(ItemStack stack) implements net.minecraft.client.gui.components.toasts.Toast {
        private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("toast/advancement");

        @Override
        public Visibility render(net.minecraft.client.gui.GuiGraphics graphics,
                                 net.minecraft.client.gui.components.toasts.ToastComponent toasts, long time) {
            var font = toasts.getMinecraft().font;
            graphics.blitSprite(BACKGROUND, 0, 0, width(), height());
            graphics.renderFakeItem(stack, 8, 8);
            graphics.drawString(font, Component.translatable("shatteredislands.notice.title"), 30, 7, 0xFFC844, false);
            graphics.drawString(font, ModTab.unknown(stack) ? Component.translatable("shatteredislands.notice.text")
                    : stack.getHoverName(), 30, 18, 0xFFFFFF, false);
            return time >= 6000 * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
        }
    }

    @SubscribeEvent
    static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!ModTab.unknown(stack)) {
            return;
        }
        String kind = stack.is(Wings.SUNHEART.get()) ? "shatteredislands.wings.unknown_gem" : "shatteredislands.wings.unknown_ingot";
        event.getToolTip().clear();
        event.getToolTip().add(Component.translatable(kind).withStyle(ChatFormatting.LIGHT_PURPLE));
        event.getToolTip().add(Component.translatable("shatteredislands.unknown.hint").withStyle(ChatFormatting.DARK_GRAY,
                ChatFormatting.ITALIC));
    }
}
