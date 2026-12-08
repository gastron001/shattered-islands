package com.example.shatteredislands.solarium;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The Solarium Multitool: pickaxe, axe, shovel and hoe in one, and like all woken solarium tools it
 * never breaks (see Solarium). It mines whatever any of the four mines (block tag
 * shatteredislands:mineable/multitool). Used on a block it strips, scrapes or unwaxes like an axe,
 * or else tills like a hoe; sneaking, it flattens a path like a shovel instead.
 *
 * <p>It works a square of blocks at once, 1x1 up to 9x9 ({@link #SIZES}; sneak and use it in the air to
 * change it, shown by the crosshair, client/MultitoolHud), across the face of the block it is used on: it
 * mines all of them, and strips, tills or flattens all of them. An even square reaches towards the quarter of the
 * face aimed at. On a wall, a square of 5 or more is raised so it goes only a block below the one aimed at, as a 3x3
 * does, and the one who mines it does not drop into their own pit. Who holds it in their main hand never grows
 * hungry (mixin/PlayerMixin).
 *
 * <p>With FTB Ultimine, whose selection is mined with its own shape: while it is in use (its key held, or found
 * mining more blocks within the first one's breaking), the multitool keeps to the one block and leaves the rest
 * to Ultimine's selection.
 */
public class SolariumMultitoolItem extends DiggerItem {
    /** The squares it can work, in turn. */
    public static final int[] SIZES = {1, 2, 3, 5, 7, 9};

    public SolariumMultitoolItem(Tier tier, TagKey<Block> mineable, Properties properties) {
        super(tier, mineable, properties);
    }

    public static int size(ItemStack stack) {
        return stack.getOrDefault(Solarium.DIG_AREA.get(), 1);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        return ItemAbilities.DEFAULT_PICKAXE_ACTIONS.contains(ability) || ItemAbilities.DEFAULT_AXE_ACTIONS.contains(ability)
                || ItemAbilities.DEFAULT_SHOVEL_ACTIONS.contains(ability) || ItemAbilities.DEFAULT_HOE_ACTIONS.contains(ability);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        // What it is, by what the player knows: its metal (ModTab#metalKnown), and what it does (book 3's page on it).
        boolean metal = com.example.shatteredislands.ModTab.metalKnown();
        boolean use = com.example.shatteredislands.ModTab.knows(com.example.shatteredislands.lore.Discovery.TOOL_READ);
        tooltip.add(Component.translatable("item.shatteredislands.solarium_multitool.tooltip"
                + (metal ? use ? ".known" : ".metal" : use ? "" : ".unknown")).withStyle(ChatFormatting.GRAY));
        if (use) {
            int size = size(stack);
            tooltip.add(Component.translatable("item.shatteredislands.solarium_multitool.tooltip_area", size, size).withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("item.shatteredislands.solarium_multitool.tooltip_hunger").withStyle(ChatFormatting.BLUE));
            tooltip.add(Component.translatable("item.shatteredislands.solarium_multitool.tooltip_sneak").withStyle(ChatFormatting.DARK_GRAY));
            tooltip.add(Component.translatable("item.shatteredislands.solarium_multitool.tooltip_size").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** Sneaking, used in the air (not at a block): the next size of square. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isSecondaryUseActive()
                || getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE).getType() != HitResult.Type.MISS) {
            return InteractionResultHolder.pass(stack);
        }
        if (!level.isClientSide) {
            int size = size(stack), next = SIZES[0];
            for (int i = 0; i < SIZES.length; i++) {
                if (SIZES[i] == size) {
                    next = SIZES[(i + 1) % SIZES.length];
                }
            }
            stack.set(Solarium.DIG_AREA.get(), next);
            level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f,
                    0.8f + next * 0.08f);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        boolean sneaking = player != null && player.isSecondaryUseActive();
        if (sneaking) {
            if (context.getClickedFace() != Direction.DOWN
                    && context.getLevel().getBlockState(context.getClickedPos().above()).isAir()
                    && modifyAll(context, ItemAbilities.SHOVEL_FLATTEN, SoundEvents.SHOVEL_FLATTEN, -1)) {
                return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
            }
            return InteractionResult.PASS;
        }
        if (modifyAll(context, ItemAbilities.AXE_STRIP, SoundEvents.AXE_STRIP, -1)
                || modifyAll(context, ItemAbilities.AXE_SCRAPE, SoundEvents.AXE_SCRAPE, 3005)
                || modifyAll(context, ItemAbilities.AXE_WAX_OFF, SoundEvents.AXE_WAX_OFF, 3004)
                || context.getClickedFace() != Direction.DOWN && modifyAll(context, ItemAbilities.HOE_TILL, SoundEvents.HOE_TILL, -1)) {
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        }
        return InteractionResult.PASS;
    }

    /**
     * Turns the clicked block as the tool ability says, if it applies; then, on the server, the rest of the square
     * the same way (each where it applies, and for a path only with air above), unless Ultimine is at work.
     */
    private static boolean modifyAll(UseOnContext context, ItemAbility ability, SoundEvent sound, int levelEvent) {
        if (!modify(context, context.getClickedPos(), ability, sound, levelEvent, true)) {
            return false;
        }
        Player player = context.getPlayer();
        int size = size(context.getItemInHand());
        if (size > 1 && !context.getLevel().isClientSide && player != null && !Ultimine.pressed(player)) {
            for (BlockPos pos : area(context.getClickedPos(), context.getClickedFace(), context.getClickLocation(), size)) {
                if (ability != ItemAbilities.SHOVEL_FLATTEN || context.getLevel().getBlockState(pos.above()).isAir()) {
                    BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), context.getClickedFace(), pos, false);
                    modify(new UseOnContext(context.getLevel(), player, context.getHand(), context.getItemInHand(), hit),
                            pos, ability, sound, levelEvent, false);
                }
            }
        }
        return true;
    }

    /** Turns one block as the tool ability says, if it applies; levelEvent -1 for none. */
    private static boolean modify(UseOnContext context, BlockPos pos, ItemAbility ability, SoundEvent sound, int levelEvent,
                                  boolean loud) {
        Level level = context.getLevel();
        BlockState before = level.getBlockState(pos);
        BlockState after = before.getToolModifiedState(context, ability, false);
        if (after == null || after == before) {
            return false;
        }
        Player player = context.getPlayer();
        if (loud) {
            level.playSound(player, pos, sound, SoundSource.BLOCKS, 1, 1);
            if (levelEvent >= 0) {
                level.levelEvent(player, levelEvent, pos, 0);
            }
        }
        if (!level.isClientSide) {
            level.setBlock(pos, after, Block.UPDATE_ALL_IMMEDIATE);
            level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, after));
        }
        return true;
    }

    /**
     * The rest of the square of {@code size} across {@code face} of {@code centre} (not the centre itself): centred on
     * it when odd; when even, reaching towards the quarter of the face {@code hit} is on. On a wall a square of 5 or
     * more goes only one block below the centre, the rest above.
     */
    public static List<BlockPos> area(BlockPos centre, Direction face, Vec3 hit, int size) {
        Direction.Axis[] across = switch (face.getAxis()) {
            case X -> new Direction.Axis[]{Direction.Axis.Z, Direction.Axis.Y};
            case Y -> new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z};
            case Z -> new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Y};
        };
        int[] from = new int[2], to = new int[2];
        for (int k = 0; k < 2; k++) {
            if (size % 2 == 1) {
                from[k] = -(size - 1) / 2;
                to[k] = (size - 1) / 2;
            } else {
                double within = hit.get(across[k]) - centre.get(across[k]);
                boolean up = within >= 0.5;
                from[k] = up ? -(size / 2 - 1) : -size / 2;
                to[k] = up ? size / 2 : size / 2 - 1;
            }
            if (across[k] == Direction.Axis.Y && face.getAxis() != Direction.Axis.Y && size >= 5) {
                int lift = (size - 1) / 2 - 1;
                from[k] += lift;
                to[k] += lift;
            }
        }
        List<BlockPos> out = new ArrayList<>();
        for (int a = from[0]; a <= to[0]; a++) {
            for (int b = from[1]; b <= to[1]; b++) {
                if (a == 0 && b == 0) {
                    continue;
                }
                BlockPos.MutableBlockPos pos = centre.mutable();
                pos.move(Direction.fromAxisAndDirection(across[0], Direction.AxisDirection.POSITIVE), a);
                pos.move(Direction.fromAxisAndDirection(across[1], Direction.AxisDirection.POSITIVE), b);
                out.add(pos.immutable());
            }
        }
        return out;
    }

    // ---- mining the square ----------------------------------------------------------------------

    /** Breaks being handled now, one inside another (Ultimine breaks its selection within the first one's). */
    private static int depth;
    /** Whether another break happened inside the one at depth 1: some other mod is mining more already. */
    private static boolean nested;
    /** Set while this tool mines its own square, so those breaks do not each mine a square. */
    private static boolean mining;

    public static void register() {
        // Should a break ever have thrown before it was through, start clean again.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> {
            depth = 0;
            nested = false;
            mining = false;
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, (BlockEvent.BreakEvent event) -> {
            if (++depth > 1) {
                nested = true;
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, (BlockEvent.BreakEvent event) -> {
            boolean outer = depth == 1;
            depth = Math.max(0, depth - 1);
            if (!outer) {
                return;
            }
            boolean others = nested;
            nested = false;
            if (!event.isCanceled() && !others && !mining && event.getPlayer() instanceof ServerPlayer player) {
                mineSquare(player, event.getPos(), event.getState());
            }
        });
    }

    private static void mineSquare(ServerPlayer player, BlockPos centre, BlockState centreState) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof SolariumMultitoolItem) || size(stack) <= 1 || Ultimine.pressed(player)) {
            return;
        }
        // Which face is being mined, and where on it: what the player is looking at, or else the way they look.
        Direction face = Direction.getNearest(player.getLookAngle()).getOpposite();
        Vec3 hit = Vec3.atCenterOf(centre);
        if (player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult result
                && result.getType() == HitResult.Type.BLOCK && result.getBlockPos().equals(centre)) {
            face = result.getDirection();
            hit = result.getLocation();
        }
        Level level = player.level();
        mining = true;
        try {
            for (BlockPos pos : area(centre, face, hit, size(stack))) {
                BlockState state = level.getBlockState(pos);
                // Only what the tool can mine (and gets the drops of); nothing that holds things or cannot be broken.
                if (state.isAir() || state.getDestroySpeed(level, pos) < 0 || level.getBlockEntity(pos) != null
                        || !stack.isCorrectToolForDrops(state) && state.requiresCorrectToolForDrops()
                        || stack.getDestroySpeed(state) <= 1 && !state.canBeReplaced()) {
                    continue;
                }
                player.gameMode.destroyBlock(pos);
            }
        } finally {
            mining = false;
        }
    }

    /** FTB Ultimine, if it is there: whether this player is using it now. Looked up by name, so not needed to build. */
    static final class Ultimine {
        private static boolean looked;
        private static Object instance;
        private static java.lang.reflect.Method data;

        static boolean pressed(Player player) {
            try {
                if (!looked) {
                    looked = true;
                    Class<?> main = Class.forName("dev.ftb.mods.ftbultimine.FTBUltimine");
                    instance = main.getField("instance").get(null);
                    for (String name : new String[]{"get", "getOrCreatePlayerData"}) {
                        try {
                            data = main.getMethod(name, Player.class);
                            break;
                        } catch (NoSuchMethodException ignored) {
                        }
                    }
                }
                if (instance == null || data == null) {
                    return false;
                }
                Object playerData = data.invoke(instance, player);
                return playerData != null && (boolean) playerData.getClass().getMethod("isPressed").invoke(playerData);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                instance = null;  // not there, or not as expected: rely on noticing its breaks instead
                return false;
            }
        }
    }
}
