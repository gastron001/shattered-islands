package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.landmarks.Landmarks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The static spot: a round place in the fog sea of the Shattered Islands that stays where it is, found
 * once in a world at most, where the fog is not there. Its radius is {@link #MIN_RADIUS} to {@link #MAX_RADIUS} blocks, and its edge
 * ripples in and out by up to {@link #WOBBLE} blocks, more on some sides than on others (see
 * {@link Shape}). There the fog is not drawn: it is only a sight, it still catches whoever falls
 * (see client/world/StaticSpotClient and VoidFog), but for those who jump from the broken bridge in its
 * middle (see depths/Descent).
 *
 * <p>It is set off by a trigger, for now only the operator command
 * {@code /shatteredislands static_spot trigger [x z]} (with x z, aimed there instead). That picks a random direction and a random distance
 * between the farthest landmark island (the farthest builds of the world, see Landmarks) and the world
 * border. If any chunk under it has been generated already, it moves outward, a chunk at a time, to
 * the nearest place where none has; if that would take it past the border, it looks inward instead.
 * It then waits there, and appears when that place is first generated, as part of the world's
 * generation. Once triggered, it is never placed again in that world.
 */
public final class StaticSpot extends SavedData {
    public static final double MIN_RADIUS = 40, MAX_RADIUS = 70, WOBBLE = 10;
    /** Kept between the spot and the world border, in blocks. */
    private static final double BORDER_MARGIN = 16;
    /** How far a place moves at a time while looking for one never generated (blocks). */
    private static final double STEP = 16;
    /** Most places tried along one direction before giving up on it, and most random directions tried. */
    private static final int MAX_STEPS = 20000, DIRECTIONS = 64;

    private enum State { NONE, WAITING, APPEARED }

    private State state = State.NONE;
    private int x, z;
    private double baseRadius;
    private long seed;

    /**
     * How the spot fades in, for the whole server alike: it cannot be told apart from the fog until a
     * player in the dimension comes within its radius + {@link #FADE_FROM} blocks of its middle
     * (sideways; the radius being its edge on that player's side); closer, it opens up, the nearer the
     * wider, and is at its full size from radius + {@link #FULL_AT} on. The nearest player decides, and
     * every client is told (StaticSpotPayload.Open).
     */
    public static final double FADE_FROM = 100, FULL_AT = 20;
    /** Not saved: how far open the spot is now, what clients were last told, and the edge's shape. */
    private float open, sentOpen = -1;
    private Shape shape;

    private StaticSpot() {}

    private static StaticSpot get(ServerLevel sky) {
        return sky.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(StaticSpot::new, StaticSpot::load), ShatteredIslands.MOD_ID + "_static_spot");
    }

    private static StaticSpot load(CompoundTag tag, HolderLookup.Provider registries) {
        StaticSpot spot = new StaticSpot();
        spot.state = State.values()[Mth.clamp(tag.getInt("state"), 0, State.values().length - 1)];
        spot.x = tag.getInt("x");
        spot.z = tag.getInt("z");
        spot.baseRadius = tag.getDouble("radius");
        spot.seed = tag.getLong("seed");
        return spot;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("state", state.ordinal());
        tag.putInt("x", x);
        tag.putInt("z", z);
        tag.putDouble("radius", baseRadius);
        tag.putLong("seed", seed);
        return tag;
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(StaticSpot::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(StaticSpot::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(StaticSpot::onServerTick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> sync(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> sync(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> sync(event.getEntity()));
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ShatteredIslands.MOD_ID)
                .then(Commands.literal("static_spot")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("trigger")
                                .executes(context -> trigger(context.getSource(), null))
                                .then(Commands.argument("position", net.minecraft.commands.arguments.coordinates.ColumnPosArgument.columnPos())
                                        .executes(context -> trigger(context.getSource(),
                                                net.minecraft.commands.arguments.coordinates.ColumnPosArgument.getColumnPos(context, "position")))))));
    }

    /**
     * The trigger: places the spot, to appear when its place is generated. With a position, it is
     * meant to go there instead of somewhere at random: in that direction, at that distance as far as
     * the landmarks and the border allow, and moved like any other if that place has been generated.
     */
    private static int trigger(CommandSourceStack source, net.minecraft.server.level.ColumnPos aim) {
        MinecraftServer server = source.getServer();
        ServerLevel sky = server.getLevel(ShatteredIslands.DIMENSION);
        if (sky == null) {
            source.sendFailure(Component.translatable("shatteredislands.landmarks.none"));
            return 0;
        }
        StaticSpot spot = get(sky);
        if (spot.state == State.WAITING) {
            source.sendFailure(Component.translatable("shatteredislands.static_spot.waiting", spot.x, spot.z));
            return 0;
        }
        if (spot.state == State.APPEARED) {
            source.sendFailure(Component.translatable("shatteredislands.static_spot.appeared", spot.x, spot.z));
            return 0;
        }

        RandomSource random = sky.getRandom();
        double baseRadius = MIN_RADIUS + random.nextDouble() * (MAX_RADIUS - MIN_RADIUS);
        double reach = baseRadius + WOBBLE;
        double nearest = farthestBuild(sky) + reach;
        double[] place = null;
        // The border is square: some directions may have no room past the landmarks, so try others.
        for (int attempt = 0; attempt < (aim == null ? DIRECTIONS : 1) && place == null; attempt++) {
            double angle = aim == null ? random.nextDouble() * Math.PI * 2 : Math.atan2(aim.z(), aim.x());
            double dirX = Math.cos(angle), dirZ = Math.sin(angle);
            double farthest = borderReach(sky.getWorldBorder(), dirX, dirZ) - reach - BORDER_MARGIN;
            if (farthest < nearest) {
                continue;
            }
            double wanted = aim == null ? nearest + random.nextDouble() * (farthest - nearest)
                    : Mth.clamp(Math.hypot(aim.x(), aim.z()), nearest, farthest);
            double found = nearestUngenerated(sky, dirX, dirZ, wanted, nearest, farthest, reach);
            if (!Double.isNaN(found)) {
                place = new double[] {dirX * found, dirZ * found};
            }
        }
        if (place == null) {
            source.sendFailure(Component.translatable("shatteredislands.static_spot.no_room"));
            return 0;
        }

        spot.state = State.WAITING;
        spot.x = (int) Math.round(place[0]);
        spot.z = (int) Math.round(place[1]);
        spot.baseRadius = baseRadius;
        spot.seed = random.nextLong();
        spot.setDirty();
        int x = spot.x, z = spot.z, radius = (int) Math.round(baseRadius);
        source.sendSuccess(() -> Component.translatable("shatteredislands.static_spot.triggered", x, z, radius), true);
        return 1;
    }

    /**
     * The distance along a direction, from {@code wanted}, of the nearest place where no chunk under
     * the spot has been generated: going outward first, then, if that runs into the border, inward
     * from {@code wanted}. NaN if there is none between {@code nearest} and {@code farthest}.
     */
    private static double nearestUngenerated(ServerLevel sky, double dirX, double dirZ, double wanted,
                                             double nearest, double farthest, double reach) {
        int steps = 0;
        for (double d = wanted; d <= farthest && steps < MAX_STEPS; d += STEP, steps++) {
            if (!generated(sky, dirX * d, dirZ * d, reach)) {
                return d;
            }
        }
        for (double d = wanted - STEP; d >= nearest && steps < MAX_STEPS; d -= STEP, steps++) {
            if (!generated(sky, dirX * d, dirZ * d, reach)) {
                return d;
            }
        }
        return Double.NaN;
    }

    /** How far from the centre the landmark islands reach, the farthest builds of the world. */
    private static double farthestBuild(ServerLevel sky) {
        if (!(sky.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            return 0;
        }
        var randomState = sky.getChunkSource().randomState();
        double farthest = 0;
        for (Landmarks.Site site : Landmarks.sites(generator, randomState)) {
            var island = generator.islandInfo(site.cellX(), site.cellZ(), randomState);
            double far = island == null
                    ? Math.hypot(site.cellX() + 0.5, site.cellZ() + 0.5) * generator.spacing() + generator.spacing()
                    : Math.hypot(island.x(), island.z()) + 2 * island.radius();
            farthest = Math.max(farthest, far);
        }
        return farthest;
    }

    /** How far from 0, 0 along a direction the world border is. */
    private static double borderReach(WorldBorder border, double dirX, double dirZ) {
        double reach = Double.MAX_VALUE;
        if (dirX > 1e-9) {
            reach = Math.min(reach, border.getMaxX() / dirX);
        } else if (dirX < -1e-9) {
            reach = Math.min(reach, border.getMinX() / dirX);
        }
        if (dirZ > 1e-9) {
            reach = Math.min(reach, border.getMaxZ() / dirZ);
        } else if (dirZ < -1e-9) {
            reach = Math.min(reach, border.getMinZ() / dirZ);
        }
        return reach;
    }

    /** True if any chunk within {@code reach} of x, z has been generated (or is being), loaded now or saved. */
    private static boolean generated(ServerLevel level, double x, double z, double reach) {
        int minX = Mth.floor(x - reach) >> 4, maxX = Mth.floor(x + reach) >> 4;
        int minZ = Mth.floor(z - reach) >> 4, maxZ = Mth.floor(z + reach) >> 4;
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                if (!touches(cx, cz, x, z, reach)) {
                    continue;
                }
                if (level.getChunkSource().getChunk(cx, cz, ChunkStatus.EMPTY, false) != null
                        || level.getChunkSource().chunkMap.read(new ChunkPos(cx, cz)).join().isPresent()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True if chunk cx, cz comes within {@code reach} of x, z. */
    private static boolean touches(int cx, int cz, double x, double z, double reach) {
        double nearX = Mth.clamp(x, cx * 16, cx * 16 + 16), nearZ = Mth.clamp(z, cz * 16, cz * 16 + 16);
        double dx = nearX - x, dz = nearZ - z;
        return dx * dx + dz * dz <= reach * reach;
    }

    /** A chunk under the waiting spot has just been generated: the spot appears. */
    private static void onChunkLoad(ChunkEvent.Load event) {
        if (!event.isNewChunk() || !(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(ShatteredIslands.DIMENSION)) {
            return;
        }
        StaticSpot spot = get(level);
        ChunkAccess chunk = event.getChunk();
        if (spot.state != State.WAITING
                || !touches(chunk.getPos().x, chunk.getPos().z, spot.x, spot.z, spot.baseRadius + WOBBLE)) {
            return;
        }
        spot.state = State.APPEARED;
        spot.setDirty();
        PacketDistributor.sendToAllPlayers(spot.payload());
    }

    /** Works out how far open the spot is, from the nearest player, and tells the clients when it changes. */
    private static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        ServerLevel sky = event.getServer().getLevel(ShatteredIslands.DIMENSION);
        if (sky == null) {
            return;
        }
        StaticSpot spot = get(sky);
        if (spot.state != State.APPEARED) {
            return;
        }
        if (spot.shape == null) {
            spot.shape = new Shape(spot.baseRadius, spot.seed);
        }
        double seconds = sky.getGameTime() / 20.0;
        double nearest = Double.MAX_VALUE;
        for (ServerPlayer player : sky.players()) {
            if (player.isSpectator()) {
                continue;
            }
            double dx = player.getX() - spot.x, dz = player.getZ() - spot.z;
            nearest = Math.min(nearest, Math.sqrt(dx * dx + dz * dz) - spot.shape.radius(Math.atan2(dz, dx), seconds));
        }
        double t = Mth.clamp((FADE_FROM - nearest) / (FADE_FROM - FULL_AT), 0, 1);
        spot.open = (float) (t * t * (3 - 2 * t));
        // Told only when it has changed enough to see, or come to rest closed or open.
        if (Math.abs(spot.open - spot.sentOpen) > 0.004f
                || spot.open != spot.sentOpen && (spot.open == 0 || spot.open == 1)) {
            spot.sentOpen = spot.open;
            PacketDistributor.sendToPlayersInDimension(sky, new StaticSpotPayload.Open(spot.open));
        }
    }

    /** The middle of the spot (at y 0) if it has appeared, else null. */
    public static net.minecraft.core.BlockPos appearedAt(ServerLevel sky) {
        StaticSpot spot = get(sky);
        return spot.state == State.APPEARED ? new net.minecraft.core.BlockPos(spot.x, 0, spot.z) : null;
    }

    /** The middle of the spot (at y 0) if it has been placed, appeared yet or not, else null. */
    public static net.minecraft.core.BlockPos placedAt(ServerLevel sky) {
        StaticSpot spot = get(sky);
        return spot.state == State.NONE ? null : new net.minecraft.core.BlockPos(spot.x, 0, spot.z);
    }

    private StaticSpotPayload payload() {
        return new StaticSpotPayload(state == State.APPEARED, x, z, (float) baseRadius, seed);
    }

    private static void sync(net.minecraft.world.entity.player.Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            ServerLevel sky = serverPlayer.server.getLevel(ShatteredIslands.DIMENSION);
            if (sky != null) {
                StaticSpot spot = get(sky);
                PacketDistributor.sendToPlayer(serverPlayer, spot.payload());
                PacketDistributor.sendToPlayer(serverPlayer, new StaticSpotPayload.Open(spot.open));
            }
        }
    }

    /**
     * The shape of a spot's edge: its base radius, rippled in and out by up to {@link #WOBBLE} blocks.
     * A few waves of different lengths run round the edge at their own speeds, and a slow swell of
     * strength around it makes some sides move more than others. Worked out from the spot's seed, so
     * every client sees the same edge.
     */
    public static final class Shape {
        private static final int WAVES = 6;
        private final double baseRadius, weights, swellPhase;
        private final double[] weight = new double[WAVES], phase = new double[WAVES], speed = new double[WAVES];

        public Shape(double baseRadius, long seed) {
            this.baseRadius = baseRadius;
            RandomSource random = RandomSource.create(seed);
            double total = 0;
            for (int i = 0; i < WAVES; i++) {
                weight[i] = 0.3 + random.nextDouble() * 0.7;
                phase[i] = random.nextDouble() * Math.PI * 2;
                speed[i] = (0.05 + random.nextDouble() * 0.2) * (random.nextBoolean() ? 1 : -1);
                total += weight[i];
            }
            weights = total;
            swellPhase = random.nextDouble() * Math.PI * 2;
        }

        /** The radius in direction {@code angle} (radians) at {@code seconds} of game time. */
        public double radius(double angle, double seconds) {
            double sum = 0;
            for (int i = 0; i < WAVES; i++) {
                // Waves of 2 to 7 bumps round the edge.
                sum += weight[i] * Math.sin((i + 2) * angle + phase[i] + speed[i] * seconds);
            }
            double swell = 0.35 + 0.65 * (0.5 + 0.5 * Math.sin(angle + swellPhase + 0.03 * seconds));
            return baseRadius + WOBBLE * swell * sum / weights;
        }
    }
}
