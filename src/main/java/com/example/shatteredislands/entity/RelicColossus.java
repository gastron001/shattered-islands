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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import com.example.shatteredislands.world.depths.Descent;
import org.joml.Vector3f;
import java.util.Optional;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * A boss: a ball of armour with one eye on long limbs of crushed stone and metal (see
 * client/boss/RelicColossusModel for its looks). By itself it only stands there; in the Depths
 * world/depths/ColossusFight does the fighting for it. No weapon hurts it ({@link #hurt}).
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

    /**
     * Nothing hurts it: whatever hits it, with whatever, rings off its armour in a spray of grey, and does it no harm.
     * But for its cooling module, when that is out in the fight (world/depths/ColossusFight#moduleHit), which is its
     * own sparks and sound; and for what nothing withstands (/kill, the void).
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (!(level() instanceof ServerLevel level)) {
            return false;
        }
        Entity by = source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
        if (by == null || by == this) {
            return false;  // fire, falling, and the like: it does not feel them
        }
        // A shot that hits its cooling module (a blow at it hits the box round it instead: Descent#onAttack).
        if (by != source.getEntity() && Descent.colossusHit(this, by.position())) {
            return false;
        }
        Vec3 at = struckAt(by);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()), at.x, at.y, at.z,
                14, 0.2, 0.2, 0.2, 0.15);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.52f, 0.52f, 0.55f), 1.3f), at.x, at.y, at.z, 10, 0.25, 0.25, 0.25, 0);
        level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.02);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 1.2f, 0.7f + random.nextFloat() * 0.2f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 0.35f, 1.5f + random.nextFloat() * 0.3f);
        return false;
    }

    /** Where on it a blow lands: where who struck looks at it, or what flew at it is. */
    private Vec3 struckAt(Entity by) {
        if (by instanceof LivingEntity living) {
            Vec3 eye = living.getEyePosition(), look = living.getLookAngle();
            Optional<Vec3> on = getBoundingBox().clip(eye, eye.add(look.scale(8)));
            if (on.isPresent()) {
                return on.get();
            }
            AABB box = getBoundingBox();
            return new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
        }
        return by.position();
    }
}
