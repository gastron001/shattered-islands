package com.example.shatteredislands.entity;

import com.example.shatteredislands.rift.SwordRifts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A small rift cut through space by the Solarium Sword (see SwordRifts): a thin slash, not a hole,
 * at the slant it was cut at. It is traced from top to bottom, opens a little wider, and stays
 * while the sword keeps it ({@link SwordRifts#isOpen}, by the id both ends share); then it closes.
 * Players stepping into it come out at {@link #arrive}; nothing else passes. Both ends open
 * together (SwordRifts opens the far one as soon as its ground is loaded), the far one the mirror
 * image of the near one.
 */
public class RiftCut extends Entity {
    public static final float WIDTH = 0.8f, HEIGHT = 2.6f;
    /** Ticks to trace the cut from top to bottom, to widen it after, and to close it. */
    public static final int DRAW = 10, WIDEN = 8, CLOSING = 14;
    /** Ticks before a player who came through may go through again. */
    private static final int COOLDOWN = 40;
    private static final String COOLDOWN_TAG = "shatteredislands_rift_cut_until";

    private static final EntityDataAccessor<Integer> AGE_START = SynchedEntityData.defineId(RiftCut.class, EntityDataSerializers.INT);
    /** The age at which it began to close, or -1 while open. */
    private static final EntityDataAccessor<Integer> CLOSED_AT = SynchedEntityData.defineId(RiftCut.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> TILT = SynchedEntityData.defineId(RiftCut.class, EntityDataSerializers.FLOAT);

    /** Shared by both ends: the rift as SwordRifts keeps it. */
    private UUID pair;
    private Vec3 arrive = Vec3.ZERO;
    private float arriveYaw;

    public RiftCut(EntityType<? extends RiftCut> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** One end of a rift: at {@code at}, facing {@code yaw}, leaning {@code tilt}; it takes players to {@code arrive}. */
    public static RiftCut end(ServerLevel level, UUID pair, Vec3 at, float yaw, float tilt, Vec3 arrive, float arriveYaw) {
        RiftCut cut = new RiftCut(SwordRifts.RIFT_CUT.get(), level);
        cut.moveTo(at.x, at.y, at.z, yaw, 0);
        cut.entityData.set(TILT, tilt);
        cut.pair = pair;
        cut.arrive = arrive;
        cut.arriveYaw = arriveYaw;
        return cut;
    }

    /** As old as the other end already is, when it opens a little after it. */
    public void setAge(int age) {
        entityData.set(AGE_START, age);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(AGE_START, 0);
        builder.define(CLOSED_AT, -1);
        builder.define(TILT, 0f);
    }

    /** Ticks since it was cut (the far end starts as old as the near one). */
    public float age(float partialTick) {
        return entityData.get(AGE_START) + tickCount + partialTick;
    }


    /** How far it leans in its own plane, radians. */
    public float tilt() {
        return entityData.get(TILT);
    }

    /** How much of it has been traced, 0 to 1, from the top down. */
    public float drawn(float partialTick) {
        return Mth.clamp(age(partialTick) / DRAW, 0, 1);
    }

    /** How wide open it is, 0 to 1: widening once traced, narrowing shut as it closes. */
    public float width(float partialTick) {
        float age = age(partialTick);
        return Mth.clamp((age - DRAW * 0.6f) / WIDEN, 0, 1) * closing(partialTick);
    }

    /** 1 while open, down to 0 as it closes. */
    public float closing(float partialTick) {
        int closedAt = entityData.get(CLOSED_AT);
        return closedAt < 0 ? 1 : Mth.clamp(1 - (age(partialTick) - closedAt) / CLOSING, 0, 1);
    }

    @Override
    public void tick() {
        super.tick();
        int age = (int) age(0);
        if (level().isClientSide) {
            if (closing(0) > 0 && random.nextInt(3) == 0) {
                // motes drifting off the cut, all along what is traced of it
                float along = (0.5f - random.nextFloat() * drawn(0)) * HEIGHT * 0.85f;
                float tilt = tilt(), yaw = getYRot() * Mth.DEG_TO_RAD;
                double side = -Math.sin(tilt) * along;
                double x = getX() + Math.cos(yaw) * side, z = getZ() + Math.sin(yaw) * side;
                double y = getY() + HEIGHT / 2 + Math.cos(tilt) * along;
                level().addParticle(random.nextInt(5) == 0 ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL,
                        x, y, z, (random.nextDouble() - 0.5) * 0.03, 0.01, (random.nextDouble() - 0.5) * 0.03);
            }
            return;
        }
        int closedAt = entityData.get(CLOSED_AT);
        if (closedAt < 0 && !SwordRifts.isOpen(pair)) {
            entityData.set(CLOSED_AT, age);
            level().playSound(null, getX(), getY() + 1, getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, 0.6f);
            return;
        }
        if (closedAt >= 0) {
            if (age >= closedAt + CLOSING) {
                discard();
            }
            return;
        }
        if (age < DRAW) {
            return;
        }
        AABB box = getBoundingBox();
        for (Player player : level().getEntitiesOfClass(Player.class, box)) {
            if (player instanceof ServerPlayer server && !server.isSpectator() && !server.isPassenger() && server.isAlive()) {
                pass(server);
            }
        }
    }

    private void pass(ServerPlayer player) {
        long now = player.server.overworld().getGameTime();
        if (player.getPersistentData().getLong(COOLDOWN_TAG) > now) {
            return;
        }
        ServerLevel there = (ServerLevel) level();
        player.getPersistentData().putLong(COOLDOWN_TAG, now + COOLDOWN);
        level().playSound(null, getX(), getY() + 1, getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.3f);
        player.teleportTo(there, arrive.x, arrive.y, arrive.z, arriveYaw, player.getXRot());
        player.resetFallDistance();
        there.playSound(null, arrive.x, arrive.y + 1, arrive.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    /**
     * Somewhere a player can stand near {@code preferred}: free for a player's height, with
     * ground under it and no lava. Failing that, on top of the pedestal.
     */
    public static Vec3 standable(ServerLevel level, Vec3 preferred, BlockPos pedestal) {
        BlockPos start = BlockPos.containing(preferred);
        for (int r = 0; r <= 3; r++) {
            for (int dy : new int[]{0, 1, -1, 2}) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                            continue;
                        }
                        BlockPos at = start.offset(dx, dy, dz);
                        Vec3 feet = r == 0 && dy == 0 ? preferred : Vec3.atBottomCenterOf(at);
                        if (canStand(level, at, feet)) {
                            return feet;
                        }
                    }
                }
            }
        }
        return Vec3.atBottomCenterOf(pedestal.above());
    }

    private static boolean canStand(ServerLevel level, BlockPos at, Vec3 feet) {
        AABB body = EntityType.PLAYER.getDimensions().makeBoundingBox(feet);
        return level.noCollision(body) && !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
                && !level.getFluidState(at).is(FluidTags.LAVA) && !level.getFluidState(at.above()).is(FluidTags.LAVA);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(AGE_START, tag.getInt("age"));
        entityData.set(CLOSED_AT, tag.contains("closed_at") ? tag.getInt("closed_at") : -1);
        entityData.set(TILT, tag.getFloat("tilt"));
        pair = tag.hasUUID("pair") ? tag.getUUID("pair") : null;
        arrive = vec(tag, "arrive");
        arriveYaw = tag.getFloat("arrive_yaw");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("age", (int) age(0));
        tag.putInt("closed_at", entityData.get(CLOSED_AT));
        tag.putFloat("tilt", tilt());
        if (pair != null) {
            tag.putUUID("pair", pair);
        }
        putVec(tag, "arrive", arrive);
        tag.putFloat("arrive_yaw", arriveYaw);
    }

    private static Vec3 vec(CompoundTag tag, String key) {
        CompoundTag v = tag.getCompound(key);
        return new Vec3(v.getDouble("x"), v.getDouble("y"), v.getDouble("z"));
    }

    private static void putVec(CompoundTag tag, String key, Vec3 vec) {
        CompoundTag v = new CompoundTag();
        v.putDouble("x", vec.x);
        v.putDouble("y", vec.y);
        v.putDouble("z", vec.z);
        tag.put(key, v);
    }
}
