package com.example.shatteredislands.compat;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.rift.RiftEvents;
import com.example.shatteredislands.rift.RiftTravel;
import com.example.shatteredislands.ShatteredIslands;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import dev.ryanhcode.sable.util.SableNBTUtils;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sable ships (sub-levels) go through rifts both ways.
 * <ul>
 *   <li>Into an opened overworld rift: out in the Shattered Islands {@link #TO_SKY_DISTANCE} blocks from
 *       the central island's rift, or further if another island is in the way there.</li>
 *   <li>Into the central island's rift: out in the overworld {@link #TO_OVERWORLD_DISTANCE}
 *       blocks from the overworld rift the ship came through (kept in the ship's own saved data),
 *       or the most recently opened one.</li>
 * </ul>
 * Either way the ship comes out in the direction it was flying, centred at the height of the exit
 * rift, turned the same way and keeping its speed; the chunks there are loaded first. Players on
 * board come along, standing where they stood; seated ones stay seated. A player on or next to a
 * ship is never taken by a rift alone (see RiftTravel), only with the ship. Ships tied to it
 * (ropes, springs, swivel bearings, docking connectors) go through with it, keeping their places
 * around it, and stay tied.
 *
 * <p>Sable has no way to move a ship to another dimension, so this saves every ship of the group
 * the way Sable saves it to disk, loads those copies in the other dimension at the new place, moves
 * the entities on them (contraptions such as propeller bearings, seats) and the players over, and
 * only then removes the originals. Each copy keeps its ship's id and storage slot (plot), so
 * whatever ties the ships to each other still finds them; SubLevelContainerMixin keeps the slots
 * of the two dimensions apart so that the slot is free. If anything fails before the copies have
 * loaded, the originals stay where they were. Uses Sable classes outside its public API (tested
 * against Sable 2.0.6): with another version that lacks them, ships simply do not go through, and
 * the log says why once.
 *
 * <p>This is also used with Create Cosmonautics installed: the Dimensional Sable built into it
 * (1.0.x) rebuilds ships from block positions counted from the bottom of the world, so between the
 * overworld (bottom at y=-64) and the Shattered Islands (bottom at y=0) every block entity on board
 * would be lost, and with them the ties between ships.
 *
 * <p>Only loaded when Sable is installed.
 */
public final class SableRiftShips {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Ships come out this far (sideways) from the rift on the other side. */
    private static final double TO_SKY_DISTANCE = 400, TO_OVERWORLD_DISTANCE = 100;
    /**
     * Looking for open sky to come out in: how much further out at most, in what steps, and how much
     * room to leave to the land beside and above a ship, and below it (for trees and houses).
     */
    private static final int CLEAR_REACH = 400, CLEAR_STEP = 8, CLEAR_MARGIN = 12, CLEAR_BELOW = 24;
    /** How close to a rift's centre a ship has to get (any part of it), in blocks. */
    private static final double OVERWORLD_REACH = 10, CENTRAL_REACH = 6;
    /**
     * Where a ship comes out, the chunks under it (and {@link #ARRIVAL_MARGIN} around) are loaded
     * first and kept loaded for {@link #ARRIVAL_TICKS} ticks, so it does not land in unloaded
     * terrain, where it would stop.
     */
    private static final int ARRIVAL_MARGIN = 1, ARRIVAL_TICKS = 300;
    private static final TicketType<ChunkPos> ARRIVAL =
            TicketType.create("shatteredislands_rift_ship", Comparator.comparingLong(ChunkPos::toLong), ARRIVAL_TICKS);
    /** After a failed try, wait this long (ticks) before trying the same ship again. */
    private static final int RETRY = 100;
    /** Where in a ship's saved data the overworld rift it came through is kept. */
    private static final String ORIGIN_KEY = "shatteredislands_rift_origin";

    /**
     * After a trip, players who were on board are held at their place on the ship until they stand
     * on something (at least {@link #HOLD_MIN} ticks, at most {@link #HOLD_MAX}), and put back
     * whenever they are more than {@link #HOLD_SLACK} blocks off. Their game needs a moment to load
     * the other dimension and the ship in it; until then they would fall, and the ship, keeping its
     * speed, would fly on without them.
     */
    private static final int HOLD_MIN = 10, HOLD_MAX = 60;
    private static final double HOLD_SLACK = 1.0;

    /** A player being held on a ship: where on it (relative to its pose), and since when. */
    private record Hold(UUID ship, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> level,
                        Vector3d local, int since) {}

    private static final Map<UUID, Hold> holds = new HashMap<>();
    private static final Map<UUID, Integer> waitUntil = new HashMap<>();

    /**
     * A ship entering an overworld rift mostly up or down (sideways speed below its vertical speed,
     * or below this many blocks per second) comes out resting on the northernmost point of the
     * central island instead, stopped, at least {@link #NORTH_INSET} blocks in from the edge.
     */
    private static final double VERTICAL_SIDEWAYS_SPEED = 1.0;
    private static final double NORTH_INSET = 2;

    /**
     * Ticks after arrival at which a ship is set again to where it is. Clients can miss its first
     * position updates while they switch dimension and see it slightly off until it moves again
     * (for example when grabbed); this sends them its real position early, while the arrival
     * particles hide the step.
     */
    private static final int[] SETTLE_AFTER = {10, 40};

    /** A ship to set again to where it is, in which dimension, and when. */
    private record Settle(UUID ship, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> level, int at) {}

    private static final List<Settle> settles = new ArrayList<>();
    private static boolean broken;
    /** One way through: the rift a ship enters, the rift it comes out by, and how far from it. */
    private record Trip(ServerLevel from, ServerLevel to, Vector3d entry, Vector3d exit, double distance,
                        int[] overworldRift, boolean toSky) {}

    private SableRiftShips() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SableRiftShips::onServerTick);
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (broken) {
            return;
        }
        MinecraftServer server = event.getServer();
        try {
            holdPlayers(server);
            settleShips(server);
            List<int[]> rifts = RiftEvents.openRifts(server);
            if (rifts.isEmpty()) {
                return;
            }
            ServerLevel overworld = server.overworld();
            ServerLevel sky = server.getLevel(ShatteredIslands.DIMENSION);
            if (sky == null) {
                return;
            }
            Vector3d central = new Vector3d(RiftTravel.CENTRAL_X, RiftTravel.CENTRAL_Y, RiftTravel.CENTRAL_Z);
            // Overworld rifts into the Shattered Islands.
            for (int[] rift : rifts) {
                Vector3d entry = new Vector3d(rift[0] + 0.5, rift[1] + 0.5, rift[2] + 0.5);
                for (ServerSubLevel ship : shipsNear(server, overworld, entry, OVERWORLD_REACH)) {
                    tryMove(server, ship, new Trip(overworld, sky, entry, central, TO_SKY_DISTANCE, rift, true));
                }
            }
            // The central island's rift back to the overworld.
            for (ServerSubLevel ship : shipsNear(server, sky, central, CENTRAL_REACH)) {
                int[] rift = returnRift(ship, rifts);
                Vector3d exit = new Vector3d(rift[0] + 0.5, rift[1] + 0.5, rift[2] + 0.5);
                tryMove(server, ship, new Trip(sky, overworld, central, exit, TO_OVERWORLD_DISTANCE, rift, false));
            }
        } catch (LinkageError e) {
            broken = true;
            LOGGER.error("Shattered Islands: this Sable version does not have what moving ships through rifts needs; ships will not go through", e);
        }
    }

    private static List<ServerSubLevel> shipsNear(MinecraftServer server, ServerLevel level, Vector3d centre, double reach) {
        List<ServerSubLevel> ships = new ArrayList<>();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return ships;
        }
        BoundingBox3d area = new BoundingBox3d(centre.x - reach, centre.y - reach, centre.z - reach,
                centre.x + reach, centre.y + reach, centre.z + reach);
        for (SubLevel subLevel : container.queryIntersecting(area)) {
            if (subLevel instanceof ServerSubLevel ship && !ship.isRemoved()) {
                Integer until = waitUntil.get(ship.getUniqueId());
                if (until == null || server.getTickCount() >= until) {
                    ships.add(ship);
                }
            }
        }
        return ships;
    }

    /** The overworld rift a ship in the Shattered Islands goes back to: the one it came through, if still open. */
    private static int[] returnRift(ServerSubLevel ship, List<int[]> open) {
        CompoundTag data = ship.getUserDataTag();
        if (data != null && data.contains(ORIGIN_KEY)) {
            int[] origin = data.getIntArray(ORIGIN_KEY);
            for (int[] rift : open) {
                if (origin.length == 3 && rift[0] == origin[0] && rift[2] == origin[2]) {
                    return rift;
                }
            }
        }
        return open.get(open.size() - 1);
    }

    private static void tryMove(MinecraftServer server, ServerSubLevel ship, Trip trip) {
        // Another ship of its group may have taken it along earlier this tick.
        if (ship.isRemoved() || ship.getLevel() != trip.from()) {
            return;
        }
        if (!move(ship, trip)) {
            waitUntil.put(ship.getUniqueId(), server.getTickCount() + RETRY);
        }
    }

    /**
     * The ship and every ship tied to it, the ship first; null if one of them is not a live ship in
     * {@code level}.
     */
    private static List<ServerSubLevel> group(ServerSubLevel ship, ServerLevel level) {
        List<ServerSubLevel> group = new ArrayList<>();
        group.add(ship);
        for (SubLevel member : SubLevelHelper.getConnectedChain(ship)) {
            if (member == ship) {
                continue;
            }
            if (!(member instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != level) {
                return null;
            }
            group.add(s);
        }
        return group;
    }

    /** The smallest box around all the ships. */
    private static BoundingBox3d bounds(List<ServerSubLevel> group) {
        BoundingBox3dc first = group.get(0).boundingBox();
        double minX = first.minX(), minY = first.minY(), minZ = first.minZ();
        double maxX = first.maxX(), maxY = first.maxY(), maxZ = first.maxZ();
        for (ServerSubLevel s : group) {
            BoundingBox3dc b = s.boundingBox();
            minX = Math.min(minX, b.minX());
            minY = Math.min(minY, b.minY());
            minZ = Math.min(minZ, b.minZ());
            maxX = Math.max(maxX, b.maxX());
            maxY = Math.max(maxY, b.maxY());
            maxZ = Math.max(maxZ, b.maxZ());
        }
        return new BoundingBox3d(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static AABB aabb(BoundingBox3dc b) {
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    /** A ship's linear and angular velocity. */
    private record Motion(Vector3d linear, Vector3d angular) {}

    private static Motion motion(ServerSubLevel ship) {
        Motion motion = new Motion(new Vector3d(), new Vector3d());
        RigidBodyHandle handle = RigidBodyHandle.of(ship);
        if (handle != null && handle.isValid()) {
            handle.getLinearVelocity(motion.linear());
            handle.getAngularVelocity(motion.angular());
        }
        return motion;
    }

    /** Sets a ship's velocity to {@code motion}, whatever it had. */
    private static void setMotion(ServerSubLevel ship, Motion motion) {
        RigidBodyHandle handle = RigidBodyHandle.of(ship);
        if (handle != null && handle.isValid()) {
            handle.addLinearAndAngularVelocity(new Vector3d(motion.linear()).sub(handle.getLinearVelocity(new Vector3d())),
                    new Vector3d(motion.angular()).sub(handle.getAngularVelocity(new Vector3d())));
        }
    }

    /** Players standing on or next to any of the ships (not seated: seats take them along). */
    private static List<ServerPlayer> standing(ServerLevel level, List<ServerSubLevel> group) {
        List<ServerPlayer> standing = new ArrayList<>();
        for (ServerSubLevel s : group) {
            for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, aabb(s.boundingBox()).inflate(3),
                    p -> !p.isPassenger() && !p.isSpectator())) {
                if (!standing.contains(player)) {
                    standing.add(player);
                }
            }
        }
        return standing;
    }

    /** The ship of the group a player at {@code pos} is on: the one whose box is nearest. */
    private static ServerSubLevel nearest(List<ServerSubLevel> ships, Vec3 pos) {
        ServerSubLevel best = ships.get(0);
        double bestDistance = Double.MAX_VALUE;
        for (ServerSubLevel s : ships) {
            double distance = aabb(s.boundingBox()).distanceToSqr(pos);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = s;
            }
        }
        return best;
    }

    private static void markTraveller(ServerPlayer player, Trip trip) {
        player.getPersistentData().putBoolean(RiftTravel.PLACED_TAG, true);
        if (trip.toSky()) {
            player.getPersistentData().putIntArray(RiftTravel.ORIGIN_TAG, trip.overworldRift());
        }
    }

    /** Remembers which overworld rift a ship came through, for the way back; saved with the ship. */
    private static void rememberOrigin(ServerSubLevel ship, Trip trip) {
        if (trip.toSky()) {
            CompoundTag data = ship.getUserDataTag() == null ? new CompoundTag() : ship.getUserDataTag();
            data.putIntArray(ORIGIN_KEY, trip.overworldRift());
            ship.setUserDataTag(data);
        }
    }

    /** After a trip: no going straight back through, and the clients are sent the ship's real place. */
    private static void arrived(ServerSubLevel copy, ServerLevel to) {
        waitUntil.put(copy.getUniqueId(), to.getServer().getTickCount() + 200);
        settleLater(copy.getUniqueId(), to);
    }

    /** @return false if the ships could not be moved (they then stay where they are) */
    private static boolean move(ServerSubLevel ship, Trip trip) {
        ServerLevel from = trip.from();
        ServerLevel to = trip.to();
        ServerSubLevelContainer fromContainer = SubLevelContainer.getContainer(from);
        ServerSubLevelContainer toContainer = SubLevelContainer.getContainer(to);
        if (fromContainer == null || toContainer == null) {
            return false;
        }
        List<ServerSubLevel> group = group(ship, from);
        if (group == null) {
            tell(from, ship, "shatteredislands.rift.ship_tied", "it is tied to a ship that is not here");
            return false;
        }

        try {
            Vector3d velocity = motion(ship).linear();
            BoundingBox3d bounds = bounds(group);
            Vector3d centre = bounds.center();

            // Coming down or up into an overworld rift: out on the north point of the central island.
            double sideways = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
            boolean vertical = trip.toSky() && sideways < Math.max(VERTICAL_SIDEWAYS_SPEED, Math.abs(velocity.y));
            Vector3d north = vertical ? northLanding(to, bounds) : null;

            // Where it comes out: along its sideways direction of travel (or straight away from the
            // rift if it is barely moving), the trip's distance from the exit rift.
            double dirX = velocity.x, dirZ = velocity.z;
            if (dirX * dirX + dirZ * dirZ < 0.01) {
                dirX = centre.x - trip.entry().x;
                dirZ = centre.z - trip.entry().z;
            }
            double length = Math.sqrt(dirX * dirX + dirZ * dirZ);
            if (length < 1e-6) {
                dirX = 1;
                dirZ = 0;
                length = 1;
            }
            dirX /= length;
            dirZ /= length;
            // At the height of the exit rift, unless the ships would then stick out of the world.
            double half = (bounds.maxY() - bounds.minY()) / 2 + 1;
            double targetY = Math.max(to.getMinBuildHeight() + half, Math.min(to.getMaxBuildHeight() - half, trip.exit().y));
            double distance = trip.toSky() && north == null ? clearDistance(to, bounds, trip, dirX, dirZ, targetY) : trip.distance();
            Vector3d target = north != null ? north
                    : new Vector3d(trip.exit().x + dirX * distance, targetY, trip.exit().z + dirZ * distance);
            Vector3d shift = new Vector3d(target).sub(centre);

            boolean moved = moveGroup(group, trip, fromContainer, toContainer, bounds, shift, north != null);
            if (moved) {
                effects(ship, group.size(), trip, centre, target);
            }
            return moved;
        } catch (LinkageError e) {
            throw e;
        } catch (RuntimeException e) {
            LOGGER.error("Shattered Islands: moving ship {} through a rift failed", ship.getUniqueId(), e);
            return false;
        }
    }

    /**
     * Shattered Islands' own transfer: saves every ship of the group as Sable would, loads the copies
     * in the other dimension moved by {@code shift} (same ids, same storage slots), brings over what
     * is on board, and removes the originals.
     */
    private static boolean moveGroup(List<ServerSubLevel> group, Trip trip, ServerSubLevelContainer fromContainer,
                                     ServerSubLevelContainer toContainer, BoundingBox3dc bounds, Vector3d shift, boolean stop) {
        ServerLevel from = trip.from();
        ServerLevel to = trip.to();
        ServerSubLevel ship = group.get(0);

        // Save each ship, then move the saved pose and bounds.
        List<CompoundTag> tags = new ArrayList<>();
        for (ServerSubLevel s : group) {
            SubLevelData data = SubLevelSerializer.toData(s, List.of());
            CompoundTag tag = data.fullTag().copy();
            Pose3d moved = SableNBTUtils.readPose3d(tag.getCompound("pose"));
            moved.position().add(shift);
            tag.put("pose", SableNBTUtils.writePose3d(moved));
            if (tag.contains("world_bounds")) {
                BoundingBox3d b = SableNBTUtils.readBoundingBox(tag.getCompound("world_bounds"));
                tag.put("world_bounds", SableNBTUtils.writeBoundingBox(new BoundingBox3d(
                        b.minX + shift.x, b.minY + shift.y, b.minZ + shift.z, b.maxX + shift.x, b.maxY + shift.y, b.maxZ + shift.z)));
            }
            if (stop) {
                // Landing on the island: stopped.
                tag.put("linear_velocity", SableNBTUtils.writeVector3d(new Vector3d()));
                tag.put("angular_velocity", SableNBTUtils.writeVector3d(new Vector3d()));
            }
            // Remember which overworld rift it came through, for the way back.
            CompoundTag userData = tag.getCompound("user_data");
            if (trip.toSky()) {
                userData.putIntArray(ORIGIN_KEY, trip.overworldRift());
            }
            tag.put("user_data", userData);
            CompoundTag plot = tag.getCompound("plot");
            // Sable saves the ship's blocks by section index, counted from the bottom of the world;
            // the dimensions start at different heights, so renumber them for the other side.
            if (!SableSavedShips.shiftSections(plot, from.getMinSection() - to.getMinSection(), to.getSectionsCount())) {
                tell(from, ship, "shatteredislands.rift.ship_blocked", "the blocks of ship " + s.getUniqueId() + " would not fit in the other dimension's height");
                return false;
            }
            // Dimensional Sable, if installed anyway, would renumber them again when it sees this.
            plot.remove("min_section_y");
            // The copy takes the same storage slot on the other side; it has to be free there.
            int plotX = plot.getInt("plot_x"), plotZ = plot.getInt("plot_z");
            if (toContainer.getSubLevel(plotX, plotZ) != null || toContainer.getOccupancy().get(toContainer.getIndex(plotX, plotZ))) {
                tell(from, ship, "shatteredislands.rift.ship_slot_taken", "the storage slot " + plotX + ", " + plotZ
                        + " of ship " + s.getUniqueId() + " is taken in the other dimension");
                return false;
            }
            tags.add(tag);
        }

        // Who is on board, before anything moves: players standing on the ships, and everything on
        // the ships themselves (contraptions, seats, and whoever sits in them).
        Map<UUID, Motion> motions = new HashMap<>();
        Map<UUID, Pose3d> poses = new HashMap<>();
        List<Entity> aboard = new ArrayList<>();
        for (ServerSubLevel s : group) {
            motions.put(s.getUniqueId(), motion(s));
            poses.put(s.getUniqueId(), new Pose3d(s.logicalPose()));
            ChunkPos min = s.getPlot().getChunkMin();
            ChunkPos max = s.getPlot().getChunkMax();
            AABB plotArea = new AABB(min.getMinBlockX(), from.getMinBuildHeight(), min.getMinBlockZ(),
                    max.getMaxBlockX() + 1, from.getMaxBuildHeight(), max.getMaxBlockZ() + 1);
            aboard.addAll(from.getEntities((Entity) null, plotArea, e -> e.getVehicle() == null && !(e instanceof Player)));
        }
        List<ServerPlayer> standing = standing(from, group);
        Map<ServerPlayer, ServerSubLevel> standingOn = new HashMap<>();
        for (ServerPlayer player : standing) {
            standingOn.put(player, nearest(group, player.position()));
        }

        // Load the copies. If this fails, take away what was loaded: nothing else has changed yet.
        loadArrival(to, bounds, shift);
        Map<UUID, ServerSubLevel> copies = new HashMap<>();
        try {
            for (CompoundTag tag : tags) {
                ServerSubLevel copy = SubLevelSerializer.fullyLoad(to, SubLevelSerializer.fromData(tag));
                if (copy == null) {
                    throw new IllegalStateException("Sable could not load ship " + tag.getUUID("uuid"));
                }
                copies.put(copy.getUniqueId(), copy);
            }
        } catch (RuntimeException e) {
            for (ServerSubLevel s : group) {
                SubLevel stray = toContainer.getSubLevel(s.getUniqueId());
                if (stray != null) {
                    toContainer.removeSubLevel(stray, SubLevelRemovalReason.REMOVED);
                }
            }
            LOGGER.warn("Shattered Islands: could not load ship {} in {}; it stays where it was",
                    ship.getUniqueId(), to.dimension().location(), e);
            tell(from, ship, "shatteredislands.rift.ship_blocked", "Sable could not load the copy");
            return false;
        }
        for (ServerSubLevel copy : copies.values()) {
            rememberOrigin(copy, trip);
            setMotion(copy, stop ? new Motion(new Vector3d(), new Vector3d()) : motions.get(copy.getUniqueId()));
        }

        // Things on the ships keep their place on them: same storage slots, so same coordinates.
        for (Entity entity : aboard) {
            try {
                entity.changeDimension(new DimensionTransition(to, entity.position(), entity.getDeltaMovement(),
                        entity.getYRot(), entity.getXRot(), DimensionTransition.DO_NOTHING));
            } catch (RuntimeException e) {
                LOGGER.error("Shattered Islands: could not bring {} along through the rift", entity, e);
            }
        }
        // Players standing on them keep their place relative to their ship, and are held there a moment.
        for (ServerPlayer player : standing) {
            ServerSubLevel on = standingOn.get(player);
            ServerSubLevel copy = copies.get(on.getUniqueId());
            Vector3d local = toLocal(poses.get(on.getUniqueId()), player.position());
            Vector3d out = toWorld(copy.logicalPose(), local);
            markTraveller(player, trip);
            player.teleportTo(to, out.x, out.y, out.z, player.getYRot(), player.getXRot());
            player.resetFallDistance();
            hold(player, copy.getUniqueId(), to, local);
        }

        // Now remove the originals (this also deletes anything left on them).
        for (ServerSubLevel s : group) {
            fromContainer.removeSubLevel(s, SubLevelRemovalReason.REMOVED);
        }
        // The copies keep the same ids; give them a moment before they can go through again.
        for (ServerSubLevel copy : copies.values()) {
            arrived(copy, to);
        }
        return true;
    }

    /**
     * Loads the chunks where the ship will be (its bounds moved by {@code shift}), generating them
     * if needed, and keeps them loaded for a while.
     */
    private static void loadArrival(ServerLevel to, BoundingBox3dc bounds, Vector3d shift) {
        int minX = ((int) Math.floor(bounds.minX() + shift.x) >> 4) - ARRIVAL_MARGIN;
        int maxX = ((int) Math.floor(bounds.maxX() + shift.x) >> 4) + ARRIVAL_MARGIN;
        int minZ = ((int) Math.floor(bounds.minZ() + shift.z) >> 4) - ARRIVAL_MARGIN;
        int maxZ = ((int) Math.floor(bounds.maxZ() + shift.z) >> 4) + ARRIVAL_MARGIN;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                ChunkPos pos = new ChunkPos(x, z);
                // Radius 2 makes this chunk fully ticking, entities included.
                to.getChunkSource().addRegionTicket(ARRIVAL, pos, 2, pos);
                to.getChunk(x, z);
            }
        }
    }

    /**
     * How far from the central rift, in direction dirX, dirZ, the ships come out: the trip's distance,
     * or the nearest further one where no island is in their way. The trip's if there is none.
     */
    private static double clearDistance(ServerLevel sky, BoundingBox3dc bounds, Trip trip, double dirX, double dirZ, double y) {
        if (!(sky.getChunkSource().getGenerator() instanceof com.example.shatteredislands.world.IslandChunkGenerator generator)) {
            return trip.distance();
        }
        double halfX = (bounds.maxX() - bounds.minX()) / 2, halfY = (bounds.maxY() - bounds.minY()) / 2, halfZ = (bounds.maxZ() - bounds.minZ()) / 2;
        for (double distance = trip.distance(); distance <= trip.distance() + CLEAR_REACH; distance += CLEAR_STEP) {
            double x = trip.exit().x + dirX * distance, z = trip.exit().z + dirZ * distance;
            if (clear(generator, sky.getChunkSource().randomState(), x, z, halfX + CLEAR_MARGIN, halfZ + CLEAR_MARGIN,
                    y - halfY - CLEAR_BELOW, y + halfY + CLEAR_MARGIN)) {
                return distance;
            }
        }
        return trip.distance();
    }

    /** True if the islands have no land from minY to maxY within halfX, halfZ of x, z. */
    private static boolean clear(com.example.shatteredislands.world.IslandChunkGenerator generator,
                                 net.minecraft.world.level.levelgen.RandomState random,
                                 double x, double z, double halfX, double halfZ, double minY, double maxY) {
        for (int bx = (int) Math.floor(x - halfX); bx <= x + halfX; bx += 4) {
            for (int bz = (int) Math.floor(z - halfZ); bz <= z + halfZ; bz += 4) {
                for (var land : generator.columns(bx, bz, random)) {
                    if (land.top() >= minY && land.bottom() <= maxY) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Where a ship's bounding-box centre goes to rest on the northernmost point of the central
     * island: moved in (south) far enough that its north side is {@link #NORTH_INSET} blocks inside
     * the edge, its bottom just above the highest ground or treetop under it. Null if the sky
     * islands do not use the islands generator.
     */
    private static Vector3d northLanding(ServerLevel sky, BoundingBox3dc bounds) {
        if (!(sky.getChunkSource().getGenerator() instanceof com.example.shatteredislands.world.IslandChunkGenerator generator)) {
            return null;
        }
        int[] north = generator.centralNorth(sky.getChunkSource().randomState());
        double halfX = (bounds.maxX() - bounds.minX()) / 2, halfZ = (bounds.maxZ() - bounds.minZ()) / 2;
        double x = north[0], z = north[1] + NORTH_INSET + halfZ;
        Vector3d centre = bounds.center();
        Vector3d shift = new Vector3d(x - centre.x, 0, z - centre.z);
        loadArrival(sky, bounds, shift);
        int ground = north[2] + 1;
        for (int bx = (int) Math.floor(x - halfX); bx <= (int) Math.ceil(x + halfX); bx++) {
            for (int bz = (int) Math.floor(z - halfZ); bz <= (int) Math.ceil(z + halfZ); bz++) {
                ground = Math.max(ground, sky.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz));
            }
        }
        return new Vector3d(x, ground + (centre.y - bounds.minY()) + 0.5, z);
    }

    private static void settleLater(UUID ship, ServerLevel level) {
        int now = level.getServer().getTickCount();
        for (int after : SETTLE_AFTER) {
            settles.add(new Settle(ship, level.dimension(), now + after));
        }
    }

    /** Sets ships that came through a moment ago again to where they are, see {@link #SETTLE_AFTER}. */
    private static void settleShips(MinecraftServer server) {
        if (settles.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        settles.removeIf(settle -> {
            if (now < settle.at()) {
                return false;
            }
            ServerLevel level = server.getLevel(settle.level());
            ServerSubLevelContainer container = level == null ? null : SubLevelContainer.getContainer(level);
            SubLevel found = container == null ? null : container.getSubLevel(settle.ship());
            if (found instanceof ServerSubLevel ship && !ship.isRemoved()) {
                RigidBodyHandle handle = RigidBodyHandle.of(ship);
                if (handle != null && handle.isValid()) {
                    Vector3d linear = handle.getLinearVelocity(new Vector3d());
                    Vector3d angular = handle.getAngularVelocity(new Vector3d());
                    Pose3dc pose = ship.logicalPose();
                    handle.teleport(new Vector3d(pose.position()), new org.joml.Quaterniond(pose.orientation()));
                    // Keep its motion.
                    handle.addLinearAndAngularVelocity(linear.sub(handle.getLinearVelocity(new Vector3d())),
                            angular.sub(handle.getAngularVelocity(new Vector3d())));
                }
            }
            return true;
        });
    }

    /** A position relative to a ship's pose: its offset from the pose position, turned back. */
    private static Vector3d toLocal(Pose3dc pose, Vec3 world) {
        Vector3d offset = new Vector3d(world.x, world.y, world.z).sub(pose.position());
        return new org.joml.Quaterniond(pose.orientation()).conjugate().transform(offset);
    }

    /** The reverse of {@link #toLocal}. */
    private static Vector3d toWorld(Pose3dc pose, Vector3d local) {
        return new org.joml.Quaterniond(pose.orientation()).transform(new Vector3d(local)).add(pose.position());
    }

    private static void hold(ServerPlayer player, UUID ship, ServerLevel level, Vector3d local) {
        holds.put(player.getUUID(), new Hold(ship, level.dimension(), local, level.getServer().getTickCount()));
    }

    /** Keeps players who just came through on a ship on it, see {@link #HOLD_MIN}. */
    private static void holdPlayers(MinecraftServer server) {
        if (holds.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        holds.entrySet().removeIf(entry -> {
            Hold hold = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            int held = now - hold.since();
            if (player == null || !player.isAlive() || held > HOLD_MAX
                    || !player.level().dimension().equals(hold.level())) {
                return true;
            }
            ServerSubLevelContainer container = SubLevelContainer.getContainer(player.serverLevel());
            SubLevel found = container == null ? null : container.getSubLevel(hold.ship());
            if (!(found instanceof ServerSubLevel ship) || ship.isRemoved()) {
                return true;
            }
            Vector3d target = toWorld(ship.logicalPose(), hold.local());
            boolean off = player.position().distanceToSqr(target.x, target.y, target.z) > HOLD_SLACK * HOLD_SLACK;
            if (!off && held >= HOLD_MIN && player.onGround()) {
                return true;  // standing on the ship: let go
            }
            if (off) {
                player.connection.teleport(target.x, target.y, target.z, player.getYRot(), player.getXRot());
            }
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            return false;
        });
    }

    private static void effects(ServerSubLevel ship, int count, Trip trip, Vector3d centre, Vector3d target) {
        ServerLevel from = trip.from();
        ServerLevel to = trip.to();
        from.sendParticles(ParticleTypes.REVERSE_PORTAL, centre.x, centre.y, centre.z, 200, 4, 4, 4, 0.5);
        from.playSound(null, centre.x, centre.y, centre.z, ModSounds.RIFT_SHATTER.get(), SoundSource.AMBIENT, 4f, 0.8f);
        to.sendParticles(ParticleTypes.REVERSE_PORTAL, target.x, target.y, target.z, 200, 4, 4, 4, 0.5);
        to.playSound(null, target.x, target.y, target.z, ModSounds.RIFT_STATIC.get(), SoundSource.AMBIENT, 4f, 0.7f);
        LOGGER.info("Shattered Islands: ship {} ({} with the ships tied to it) went through a rift from {} to {} at {}",
                ship.getUniqueId(), count, from.dimension().location(), to.dimension().location(), new Vec3(target.x, target.y, target.z));
    }

    /**
     * True if a ship holds storage slot {@code index} on the other side of the rifts from
     * {@code container}'s dimension (the overworld and the Shattered Islands, each to the other).
     * Sable gives new ships the first slot free in their own dimension; skipping these too keeps a
     * ship from ever finding its slot taken when it goes through (see SubLevelContainerMixin).
     */
    public static boolean slotTakenAcrossRift(SubLevelContainer container, int index) {
        if (broken || !(container.getLevel() instanceof ServerLevel level)) {
            return false;
        }
        try {
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> other;
            if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
                other = ShatteredIslands.DIMENSION;
            } else if (level.dimension() == ShatteredIslands.DIMENSION) {
                other = net.minecraft.world.level.Level.OVERWORLD;
            } else {
                return false;
            }
            ServerLevel otherLevel = level.getServer().getLevel(other);
            ServerSubLevelContainer otherContainer = otherLevel == null ? null : SubLevelContainer.getContainer(otherLevel);
            return otherContainer != null && otherContainer.getLogSideLength() == container.getLogSideLength()
                    && otherContainer.getOccupancy().get(index);
        } catch (LinkageError e) {
            return false;
        }
    }

    /** True if the player is on or right next to a ship, which then takes them through rifts instead. */
    public static boolean isOnShip(ServerPlayer player) {
        if (broken) {
            return false;
        }
        try {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(player.serverLevel());
            if (container == null) {
                return false;
            }
            AABB box = player.getBoundingBox().inflate(2);
            BoundingBox3d area = new BoundingBox3d(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
            return container.queryIntersecting(area).iterator().hasNext();
        } catch (LinkageError e) {
            return false;
        }
    }

    /** A short message above the hotbar for the players near a ship. */
    private static void tell(ServerLevel level, ServerSubLevel ship, String key, String reason) {
        LOGGER.info("Shattered Islands: ship {} cannot go through the rift: {}", ship.getUniqueId(), reason);
        BoundingBox3dc b = ship.boundingBox();
        AABB around = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()).inflate(16);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, around)) {
            player.displayClientMessage(Component.translatable(key), true);
        }
    }
}
