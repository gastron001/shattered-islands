package com.example.shatteredislands.rift;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.entity.RiftSword;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * What a rift event does to the people under it (see RiftEvents):
 * <ul>
 *   <li>From the start of the event, the HUD of every player within {@link #WATCH_RADIUS} blocks
 *       of it (measured flat) fades away, back once the sword has shattered.</li>
 *   <li>Once the cracks spread across the sky, every player within {@link #WATCH_RADIUS} blocks of
 *       the rift (measured flat, any height), on the ground or close above it, under open sky, has
 *       their eyes drawn slowly up to the rift and cannot move. When it breaks, their eyes follow
 *       the falling sword down, until it shatters; then they are free. Those within
 *       {@link #BLAST_RADIUS} of its fall may still move, and are not held under it.</li>
 *   <li>From the start of the event until the sword shatters, no hostile mob can be within
 *       {@link #SAFE_RADIUS} blocks of the rift (measured flat): those there vanish in a puff of
 *       smoke, and none spawn or arrive.</li>
 * </ul>
 * The camera itself is turned by the player's game (client/RiftCamera), told what to look at by
 * {@link CameraPayload}.
 */
public final class RiftSpectacle {
    public static final int WATCH_RADIUS = 100, SAFE_RADIUS = 150;
    /** Players this close to the rift (flat) may still move: the sword lands here and blasts a crater. */
    public static final int BLAST_RADIUS = 16;
    /** How far above the ground a player may be and still be caught. */
    private static final int NEAR_GROUND = 3;

    /**
     * Server to client: 0 let go; 1 look at x, y, z; 2 follow the entity with this id (x, y, z
     * until it is seen); 3 only hide the HUD. free: may still move.
     */
    public record CameraPayload(int mode, int x, int y, int z, int entity, boolean free) implements CustomPacketPayload {
        public static final Type<CameraPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "rift_camera"));
        public static final StreamCodec<io.netty.buffer.ByteBuf, CameraPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CameraPayload::mode,
                ByteBufCodecs.VAR_INT, CameraPayload::x,
                ByteBufCodecs.VAR_INT, CameraPayload::y,
                ByteBufCodecs.VAR_INT, CameraPayload::z,
                ByteBufCodecs.VAR_INT, CameraPayload::entity,
                ByteBufCodecs.BOOL, CameraPayload::free,
                CameraPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The one event under way, or null. */
    private static Spectacle current;

    private static final class Spectacle {
        final int x, y, z;
        /** 0: only keeping mobs away; 1: drawing eyes to the rift; 2: following the sword. */
        int phase;
        RiftSword sword;
        final Set<UUID> caught = new HashSet<>();
        /** Players whose HUD is hidden (the caught ones too). */
        final Set<UUID> hidden = new HashSet<>();

        Spectacle(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        double flatDistanceSq(double px, double pz) {
            double dx = px - (x + 0.5), dz = pz - (z + 0.5);
            return dx * dx + dz * dz;
        }
    }

    private RiftSpectacle() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RiftSpectacle::onServerTick);
        NeoForge.EVENT_BUS.addListener(RiftSpectacle::onJoin);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (current != null) {
                current.caught.remove(event.getEntity().getUUID());
                current.hidden.remove(event.getEntity().getUUID());
            }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent event) -> current = null);
    }

    /** The event began: keep the hostile mobs away from now on. */
    static void begin(int x, int y, int z) {
        current = new Spectacle(x, y, z);
    }

    /** The cracks spread: eyes are drawn up to the rift. */
    static void watch() {
        if (current != null) {
            current.phase = 1;
        }
    }

    /** It broke, and the sword falls: eyes follow it. */
    static void follow(ServerLevel level, RiftSword sword) {
        if (current == null) {
            return;
        }
        if (sword == null) {
            end(level);
            return;
        }
        current.phase = 2;
        current.sword = sword;
        for (UUID id : current.caught) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                send(player, current);
            }
        }
    }

    /** The rift was removed, or the sword is gone: everyone is let go. */
    static void end(ServerLevel level) {
        if (current == null) {
            return;
        }
        for (UUID id : current.hidden) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                PacketDistributor.sendToPlayer(player, new CameraPayload(0, 0, 0, 0, 0, true));
            }
        }
        current = null;
    }

    private static void send(ServerPlayer player, Spectacle spectacle) {
        boolean free = spectacle.flatDistanceSq(player.getX(), player.getZ()) <= (double) BLAST_RADIUS * BLAST_RADIUS;
        int entity = spectacle.phase == 2 && spectacle.sword != null ? spectacle.sword.getId() : -1;
        PacketDistributor.sendToPlayer(player, new CameraPayload(spectacle.phase == 2 ? 2 : 1,
                spectacle.x, spectacle.y, spectacle.z, entity, free));
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        Spectacle spectacle = current;
        if (spectacle == null) {
            return;
        }
        ServerLevel level = event.getServer().overworld();
        if (spectacle.phase == 2 && (spectacle.sword == null || spectacle.sword.isRemoved())) {
            end(level);
            return;
        }
        for (ServerPlayer player : level.players()) {
            UUID id = player.getUUID();
            if (spectacle.phase >= 1 && !spectacle.caught.contains(id) && catchable(level, player, spectacle)) {
                spectacle.caught.add(id);
                spectacle.hidden.add(id);
                send(player, spectacle);
            } else if (!spectacle.hidden.contains(id) && !player.isSpectator()
                    && spectacle.flatDistanceSq(player.getX(), player.getZ()) <= (double) WATCH_RADIUS * WATCH_RADIUS) {
                spectacle.hidden.add(id);
                PacketDistributor.sendToPlayer(player, new CameraPayload(3, spectacle.x, spectacle.y, spectacle.z, -1, true));
            }
        }
        if (level.getGameTime() % 10 == 0) {
            sweep(level, spectacle);
        }
    }

    /** Close enough (flat), on or near the ground, under open sky. */
    private static boolean catchable(ServerLevel level, ServerPlayer player, Spectacle spectacle) {
        if (player.isSpectator() || spectacle.flatDistanceSq(player.getX(), player.getZ()) > (double) WATCH_RADIUS * WATCH_RADIUS
                || !level.canSeeSky(BlockPos.containing(player.getEyePosition()))) {
            return false;
        }
        if (player.onGround()) {
            return true;
        }
        BlockPos feet = player.blockPosition();
        for (int dy = 1; dy <= NEAR_GROUND; dy++) {
            BlockPos below = feet.below(dy);
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Hostile mobs near the rift vanish in a puff of smoke. */
    private static void sweep(ServerLevel level, Spectacle spectacle) {
        AABB box = new AABB(spectacle.x - SAFE_RADIUS, level.getMinBuildHeight(), spectacle.z - SAFE_RADIUS,
                spectacle.x + SAFE_RADIUS + 1, level.getMaxBuildHeight(), spectacle.z + SAFE_RADIUS + 1);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box, mob -> mob instanceof Enemy
                && spectacle.flatDistanceSq(mob.getX(), mob.getZ()) <= (double) SAFE_RADIUS * SAFE_RADIUS)) {
            level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(),
                    10, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.02);
            mob.discard();
        }
    }

    /** No hostile mob spawns or arrives near the rift while the event lasts. */
    private static void onJoin(EntityJoinLevelEvent event) {
        Spectacle spectacle = current;
        Entity entity = event.getEntity();
        if (spectacle != null && entity instanceof Enemy && entity instanceof Mob && event.getLevel().dimension() == Level.OVERWORLD
                && spectacle.flatDistanceSq(entity.getX(), entity.getZ()) <= (double) SAFE_RADIUS * SAFE_RADIUS) {
            event.setCanceled(true);
        }
    }
}
