package com.example.shatteredislands.lore;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * One of the four books of the Shattered Islands (see Lore). Using it opens it for reading; its
 * pages are laid out in assets/shatteredislands/lore/volume_N.json (see client/LoreBookScreen).
 */
public class LoreBookItem extends Item {
    private final int volume;

    public LoreBookItem(int volume, Properties properties) {
        super(properties);
        this.volume = volume;
    }

    public int volume() {
        return volume;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            ClientOnly.open(volume, player.getItemInHand(hand));
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    /**
     * Who wrote it; and once it has been read to its end (Discovery#bookDone), after a blank line, what the reader
     * makes of it.
     */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = "shatteredislands.lore.volume_" + volume;
        tooltip.add(Component.translatable(key + ".subtitle")
                .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC));
        if (volume <= Lore.BOOKS.size() && volume != Lore.NOTE_VOLUME && com.example.shatteredislands.ModTab.knows(Discovery.bookDone(volume))) {
            tooltip.add(Component.empty());
            tooltip.add(Component.translatable(key + ".comment")
                    .withStyle(net.minecraft.ChatFormatting.DARK_AQUA, net.minecraft.ChatFormatting.ITALIC));
        }
    }

    /** Kept apart so the client's screen classes are only touched on the client. */
    private static final class ClientOnly {
        static void open(int volume, ItemStack stack) {
            com.example.shatteredislands.client.lore.LoreBookScreen.open(volume, stack);
        }
    }
}
