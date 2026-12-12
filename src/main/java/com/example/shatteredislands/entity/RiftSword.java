package com.example.shatteredislands.entity;

import com.example.shatteredislands.ModEntities;
import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.Sunstone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

/**
 * The giant sword that falls out of a rift when it opens: a Solarium Sword, blown up (see
 * client/RiftSwordRenderer). It is {@link #HEIGHT} blocks tall; its position is its tip. It
 * falls straight down, smashing leaves, plants and trees on its way, until its tip meets anything
 * else solid. There it blasts a crater about {@link #CRATER_RADIUS} blocks across and shatters into
 * ore and rock: a heap of solarium ore and sunstone in the middle, and more of both lining the crater. Nothing
 * can hurt or move it while it falls. Players are never struck: those where it comes down are thrown
 * clear, unhurt, as it lands.
 */
public class RiftSword extends Entity {
    public static final float HEIGHT = 10, WIDTH = 4;
    /** Fall speed: gained per tick, and the most, in blocks per tick. */
    private static final double GRAVITY = 0.05, MAX_SPEED = 2.5;
    /** Smashing: around the blade (blocks from its axis), and around the crossguard, this far above the tip. */
    private static final int BLADE_REACH = 1, GUARD_REACH = 2, GUARD_HEIGHT = 7;
    /** Crater radius and depth at the centre, blocks. */
    private static final int CRATER_RADIUS = 7, CRATER_DEPTH = 4;
    /** How far the blast reaches; players within it are thrown clear to SPARE_DISTANCE before it. */
    private static final int BLAST_RADIUS = CRATER_RADIUS + 3, SPARE_DISTANCE = CRATER_RADIUS + 7;
    /** Chance for a crater floor block to become ore: at the centre, and at the rim. */
    private static final float ORE_CENTRE = 0.6f, ORE_RIM = 0.1f;
    /** Of the ore lining the crater, this share is solarium, the rest sunstone. */
    private static final float SOLARIUM_SHARE = 0.35f;
    /** The heap the sword shatters into: radius and height (blocks), and its share of solarium. */
    private static final double HEAP_RADIUS = 2.2;
    private static final int HEAP_HEIGHT = 3;
    private static final float HEAP_SOLARIUM_SHARE = 0.45f;
    private static ItemStack look() {
        return new ItemStack(Solarium.SOLARIUM_SWORD.get());
    }
    /** Keeps the chunks it falls through loaded (and its own ticking) while it falls. */
    private static final TicketType<ChunkPos> FALLING =
            TicketType.create("shatteredislands_rift_sword", Comparator.comparingLong(ChunkPos::toLong), 100);

    private double speed;

    public RiftSword(EntityType<? extends RiftSword> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /**
     * A sword falling out of the rift at x, y, z: its tip at the rift's centre, the whole blade still
     * behind the rift's face, so it pierces out through it as it falls. Null if it could not be made.
     */
    public static RiftSword spawn(ServerLevel level, int x, int y, int z) {
        RiftSword sword = ModEntities.RIFT_SWORD.get().create(level);
        if (sword == null) {
            return null;
        }
        sword.moveTo(x + 0.5, y + 0.5, z + 0.5, level.getRandom().nextFloat() * 360, 0);
        keepLoaded(level, sword.blockPosition());
        level.addFreshEntity(sword);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, x + 0.5, y, z + 0.5, 300, 3, 3, 3, 0.6);
        return sword;
    }

    private static void keepLoaded(ServerLevel level, BlockPos pos) {
        ChunkPos chunk = new ChunkPos(pos);
        level.getChunkSource().addRegionTicket(FALLING, chunk, 2, chunk);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return;
        }
        keepLoaded(level, blockPosition());
        if (!level.isLoaded(blockPosition().below(4))) {
            return;  // wait for the chunk below
        }
        speed = Math.min(MAX_SPEED, speed + GRAVITY);
        double newY = getY() - speed;
        int x = Mth.floor(getX()), z = Mth.floor(getZ());
        // Every block the tip enters this tick, top down.
        for (int y = Mth.floor(getY() - 1e-4); y >= Mth.floor(newY); y--) {
            if (y < level.getMinBuildHeight() || y < 0 && level.dimension().equals(com.example.shatteredislands.ShatteredIslands.DIMENSION)) {
                discard();  // fell out of the world, or through the fog under the islands
                return;
            }
            BlockPos tip = new BlockPos(x, y, z);
            if (isSolid(level, tip)) {
                land(level, tip);
                return;
            }
            smash(level, tip, BLADE_REACH);
            smash(level, tip.above(GUARD_HEIGHT), GUARD_REACH);
        }
        setPos(getX(), newY, getZ());
        crush(level);
        if (tickCount % 2 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + HEIGHT * 0.6, getZ(), 4, 0.4, HEIGHT * 0.4, 0.4, 0.02);
        }
    }

    /** Leaves, logs, plants and anything without collision give way; fluids are passed through. */
    private static boolean yields(BlockState state) {
        return state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(BlockTags.REPLACEABLE_BY_TREES)
                || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS) || state.canBeReplaced();
    }

    private static boolean isSolid(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || yields(state)) {  // water and lava are replaceable too: passed through
            return false;
        }
        return !state.getCollisionShape(level, pos).isEmpty() || state.getDestroySpeed(level, pos) < 0;
    }

    /** Breaks what gives way within {@code reach} blocks (sideways) of pos, without drops. */
    private static void smash(ServerLevel level, BlockPos centre, int reach) {
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (dx * dx + dz * dz > reach * reach + 1) {
                    continue;
                }
                BlockPos pos = centre.offset(dx, 0, dz);
                BlockState state = level.getBlockState(pos);
                if (!state.isAir() && state.getFluidState().isEmpty() && yields(state)) {
                    level.destroyBlock(pos, false, null);
                }
            }
        }
    }

    /** Whatever living thing is under the falling blade is struck; players are not (see {@link #spare}). */
    private void crush(ServerLevel level) {
        AABB box = new AABB(getX() - 1, getY() - speed, getZ() - 1, getX() + 1, getY() + HEIGHT, getZ() + 1);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box, living -> !(living instanceof Player))) {
            living.hurt(level.damageSources().fallingBlock(this), 30);
        }
    }

    /**
     * At the impact, every player where the sword comes down (within reach of its blast) is thrown
     * clear in a flash, unhurt: onto the ground {@link #SPARE_DISTANCE} blocks out from the middle,
     * the way they stood from it (any way, from right in the middle).
     */
    private void spare(ServerLevel level, Vec3 centre) {
        AABB around = new AABB(BlockPos.containing(centre)).inflate(BLAST_RADIUS, 16, BLAST_RADIUS);
        for (net.minecraft.server.level.ServerPlayer player : level.getEntitiesOfClass(
                net.minecraft.server.level.ServerPlayer.class, around, p -> !p.isSpectator())) {
            Vec3 away = player.position().subtract(centre).multiply(1, 0, 1);
            if (away.length() > BLAST_RADIUS) {
                continue;
            }
            if (away.lengthSqr() < 0.01) {
                double angle = random.nextDouble() * Math.PI * 2;
                away = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            }
            away = away.normalize();
            int x = Mth.floor(centre.x + away.x * SPARE_DISTANCE), z = Mth.floor(centre.z + away.z * SPARE_DISTANCE);
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.4, 0.8, 0.4, 0.1);
            player.teleportTo(level, x + 0.5, (double) y, z + 0.5, player.getYRot(), player.getXRot());
            player.resetFallDistance();
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, x + 0.5, y + 1, z + 0.5, 40, 0.4, 0.8, 0.4, 0.1);
            level.playSound(null, x + 0.5, y, z + 0.5, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1, 0.8f);
        }
    }

    private void land(ServerLevel level, BlockPos hit) {
        BlockPos centre = hit.above();
        spare(level, Vec3.atBottomCenterOf(centre));
        crater(level, centre, random);
        heap(level, centre.below(CRATER_DEPTH), random);
        note(level, centre.below(CRATER_DEPTH));
        shatter(level);
        discard();
        com.mojang.logging.LogUtils.getLogger().info("Shattered Islands: the rift sword landed at {}, {}, {}",
                hit.getX(), hit.getY(), hit.getZ());

        Vec3 c = Vec3.atBottomCenterOf(centre);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 3, 2, 1, 2, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 1, c.z, 120, CRATER_RADIUS * 0.5, 2, CRATER_RADIUS * 0.5, 0.05);
        level.sendParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 80, CRATER_RADIUS * 0.5, 0.5, CRATER_RADIUS * 0.5, 0.05);
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 3, c.z, 120, 2, 4, 2, 0.15);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 8f, 0.5f);
        level.playSound(null, c.x, c.y, c.z, ModSounds.RIFT_SHATTER.get(), SoundSource.AMBIENT, 6f, 0.6f);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 4f, 0.5f);

        // A blast around the impact: hurts and throws back whatever is near.
        AABB around = new AABB(centre).inflate(BLAST_RADIUS);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, around, living -> !(living instanceof Player))) {
            Vec3 away = living.position().subtract(c);
            double distance = Math.max(1, away.length());
            if (distance > BLAST_RADIUS) {
                continue;
            }
            float strength = (float) (1 - distance / BLAST_RADIUS);
            living.hurt(level.damageSources().explosion(this, null), 4 + 12 * strength);
            living.push(away.x / distance * 2 * strength, 0.6 * strength, away.z / distance * 2 * strength);
            living.hurtMarked = true;
        }
    }

    /**
     * A bowl around {@code centre} (the block above the one hit), with a ragged rim. Solid blocks
     * in it are removed (except unbreakable ones and those holding a block entity, such as
     * chests); its floor is partly turned into solarium ore, most of it near the middle.
     */
    private static void crater(ServerLevel level, BlockPos centre, RandomSource random) {
        double phase = random.nextDouble() * Math.PI * 2;
        int reach = CRATER_RADIUS + 2;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double angle = Math.atan2(dz, dx);
                double edge = CRATER_RADIUS * (0.9 + 0.12 * Math.sin(angle * 3 + phase) + 0.07 * Math.sin(angle * 7 - phase));
                double t = Math.sqrt(dx * dx + dz * dz) / edge;
                if (t > 1) {
                    continue;
                }
                int depth = (int) Math.round(CRATER_DEPTH * Math.sqrt(1 - t * t));
                for (int dy = -depth; dy <= 4; dy++) {
                    pos.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    clear(level, pos);
                }
                float chance = Mth.lerp((float) t, ORE_CENTRE, ORE_RIM);
                for (int below = 1; below <= (t < 0.4 ? 2 : 1); below++) {
                    pos.set(centre.getX() + dx, centre.getY() - depth - below, centre.getZ() + dz);
                    if (random.nextFloat() < chance && canReplace(level, pos)) {
                        place(level, pos.immutable(), random, SOLARIUM_SHARE);
                    }
                }
            }
        }
    }

    /**
     * Sunstone, or (by chance) solarium ore; solarium is only ever found in sunstone, so the ground
     * around a solarium block turns to sunstone too.
     */
    private static void place(ServerLevel level, BlockPos pos, RandomSource random, float solariumShare) {
        if (random.nextFloat() >= solariumShare) {
            if (!level.getBlockState(pos).is(Solarium.SOLARIUM_ORE.get())) {
                level.setBlock(pos, Sunstone.SUNSTONE.get().defaultBlockState(), 3);
            }
            return;
        }
        level.setBlock(pos, Solarium.SOLARIUM_ORE.get().defaultBlockState(), 3);
        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
            BlockPos next = pos.relative(direction);
            BlockState state = level.getBlockState(next);
            if (!state.is(Solarium.SOLARIUM_ORE.get()) && canReplace(level, next)) {
                level.setBlock(next, Sunstone.SUNSTONE.get().defaultBlockState(), 3);
            }
        }
    }

    /**
     * The Torn Note, come down with the sword: it hangs in the air over the middle of the crater,
     * 2.5 blocks above whatever is there, still, and stays until someone takes it.
     */
    private static void note(ServerLevel level, BlockPos floor) {
        BlockPos.MutableBlockPos pos = floor.mutable();
        for (int i = 0; i < 24 && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(); i++) {
            pos.move(0, 1, 0);
        }
        for (int i = 0; i < 24 && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty(); i++) {
            pos.move(0, -1, 0);
        }
        net.minecraft.world.entity.item.ItemEntity note = new net.minecraft.world.entity.item.ItemEntity(level,
                pos.getX() + 0.5, pos.getY() + 2.5, pos.getZ() + 0.5,
                com.example.shatteredislands.lore.Lore.NOTE.get().getDefaultInstance(), 0, 0, 0);
        note.setNoGravity(true);
        note.setUnlimitedLifetime();
        note.setInvulnerable(true);
        note.setDefaultPickUpDelay();
        level.addFreshEntity(note);
    }

    /** A rough mound of ore on the crater floor, where the sword broke apart. */
    private static void heap(ServerLevel level, BlockPos floor, RandomSource random) {
        int reach = (int) Math.ceil(HEAP_RADIUS);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double t = Math.sqrt(dx * dx + dz * dz) / HEAP_RADIUS;
                if (t > 1) {
                    continue;
                }
                int height = (int) Math.round(HEAP_HEIGHT * (1 - t * t) + random.nextFloat() * 0.8 - 0.4);
                for (int dy = 0; dy < height; dy++) {
                    pos.set(floor.getX() + dx, floor.getY() + dy, floor.getZ() + dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || state.canBeReplaced()) {
                        place(level, pos.immutable(), random, HEAP_SOLARIUM_SHARE);
                    }
                }
            }
        }
    }

    /** Shards of the sword fly off as it breaks. */
    private void shatter(ServerLevel level) {
        ItemParticleOption shard = new ItemParticleOption(ParticleTypes.ITEM, look());
        for (int i = 0; i < 10; i++) {
            level.sendParticles(shard, getX(), getY() + HEIGHT * i / 10.0, getZ(), 25, 0.6, 0.6, 0.6, 0.35);
        }
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 4f, 0.5f);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 4f, 0.6f);
    }

    private static void clear(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0 && !state.hasBlockEntity()) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static boolean canReplace(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.isAir() && state.getFluidState().isEmpty() && state.getDestroySpeed(level, pos) >= 0
                && !state.hasBlockEntity() && state.isCollisionShapeFullBlock(level, pos);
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
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 512 * 512;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        speed = tag.getDouble("speed");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putDouble("speed", speed);
    }
}
