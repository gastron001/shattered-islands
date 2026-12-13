package com.example.shatteredislands.entity;

import com.example.shatteredislands.ModEntities;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * A boss: a ball of armour with one eye on long limbs of crushed stone and metal (see
 * client/boss/RelicColossusModel for its looks). By itself it only stands there; in the Depths
 * world/depths/ColossusFight does the fighting for it.
 */
public class RelicColossus extends Mob {
    /** In blocks. The width is that of the ball; the limbs reach out past it. */
    public static final float WIDTH = 15, HEIGHT = 30, EYE_HEIGHT = 14;
    /** How far the limbs reach out past the sides of the box it collides with. */
    private static final double LIMB_REACH = 18;

    public RelicColossus(EntityType<? extends RelicColossus> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    /** Hidden in the dark of its cave: only its eye can be seen, once it opens (see client/depths/DepthsView). */
    private static final EntityDataAccessor<Boolean> HIDDEN = SynchedEntityData.defineId(RelicColossus.class, EntityDataSerializers.BOOLEAN);

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(HIDDEN, false);
    }

    public boolean isHidden() {
        return entityData.get(HIDDEN);
    }

    public void setHidden(boolean hidden) {
        entityData.set(HIDDEN, hidden);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 600).add(Attributes.ARMOR, 20)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    /** So it does not vanish from sight while a limb is still on the screen. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(LIMB_REACH, 0, LIMB_REACH);
    }

    // ---- Command ----

    /** How far in front of the player the command puts it, and how far up or down from them the ground may be. */
    private static final int SHOW_DISTANCE = 38, SHOW_DROP = 24;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RelicColossus::onRegisterCommands);
    }

    /** {@code /shatteredislands colossus}: puts one in front of the player to look at; {@code ... remove}: takes them away. */
    private static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ShatteredIslands.MOD_ID)
                .then(Commands.literal("colossus")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> show(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.literal("remove").executes(context -> removeAll(context.getSource())))));
    }

    private static int show(CommandSourceStack source, ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        RelicColossus colossus = ModEntities.RELIC_COLOSSUS.get().create(level);
        if (colossus == null) {
            return 0;
        }
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double x = player.getX() - Mth.sin(yaw) * SHOW_DISTANCE, z = player.getZ() + Mth.cos(yaw) * SHOW_DISTANCE;
        double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        if (Math.abs(y - player.getY()) > SHOW_DROP) {
            // No ground near the player's height there (the void, a cave's roof): it hangs level with them.
            y = player.getY();
            colossus.setNoGravity(true);
        }
        // Facing the player.
        float facing = Mth.wrapDegrees(player.getYRot() + 180);
        colossus.moveTo(x, y, z, facing, 0);
        colossus.setYBodyRot(facing);
        colossus.setYHeadRot(facing);
        level.addFreshEntity(colossus);
        source.sendSuccess(() -> Component.translatable("shatteredislands.colossus.summoned"), true);
        return 1;
    }

    private static int removeAll(CommandSourceStack source) {
        var all = source.getLevel().getEntities(ModEntities.RELIC_COLOSSUS.get(), colossus -> true);
        all.forEach(Entity::discard);
        source.sendSuccess(() -> Component.translatable("shatteredislands.colossus.removed", all.size()), true);
        return all.size();
    }

    // Too heavy to be shoved, and it does not shove those walking between its legs.
    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {
    }

    /** As wide as it is, it would choke beside any hillside. */
    @Override
    public boolean isInWall() {
        return false;
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }
}
