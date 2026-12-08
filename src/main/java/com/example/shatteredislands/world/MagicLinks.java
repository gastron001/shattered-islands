package com.example.shatteredislands.world;

import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The magic links between the islands and their fragments (see Bridges), kept as coordinates
 * rather than blocks: no block marks where a link comes out of the stone, so none can leave a hole
 * in an island. The server works them out from the world generator, as it does the islands
 * themselves, and tells each player in the Shattered Islands those of the cells around them;
 * the client draws them (client/MagicLinksClient), as long as the rock at both ends is still there.
 */
public final class MagicLinks {
    /** A link: from one end to the other (the rock block each comes out of the underside below) and the seed of its curve. */
    public record Link(BlockPos from, BlockPos to, long seed) {
        static final StreamCodec<RegistryFriendlyByteBuf, Link> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Link::from, BlockPos.STREAM_CODEC, Link::to, ByteBufCodecs.VAR_LONG, Link::seed, Link::new);
    }

    /** Server to client: the links around the player now (empty: none, or left the islands). */
    public record Payload(List<Link> links) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "magic_links"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC =
                Link.STREAM_CODEC.apply(ByteBufCodecs.list()).map(Payload::new, Payload::links);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The cell each player was last told about (cellX, cellZ packed), by player. */
    private static final Map<UUID, Long> SENT = new ConcurrentHashMap<>();
    private static final long NONE = Long.MIN_VALUE;

    private MagicLinks() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
                update(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                SENT.remove(player.getUUID());
                update(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> SENT.remove(event.getEntity().getUUID()));
    }

    /** Tells the player the links of the 3 by 3 cells around them, when they have moved into another cell. */
    private static void update(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(ShatteredIslands.DIMENSION)
                || !(level.getChunkSource().getGenerator() instanceof IslandChunkGenerator generator)) {
            if (SENT.remove(player.getUUID()) != null) {
                PacketDistributor.sendToPlayer(player, new Payload(List.of()));
            }
            return;
        }
        int cellX = IslandLayout.cell(player.getBlockX(), generator.spacing());
        int cellZ = IslandLayout.cell(player.getBlockZ(), generator.spacing());
        long key = (long) cellX << 32 | (cellZ & 0xFFFFFFFFL);
        if (SENT.getOrDefault(player.getUUID(), NONE) == key) {
            return;
        }
        SENT.put(player.getUUID(), key);
        List<Link> links = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                links.addAll(Bridges.magicLinks(generator, level.getChunkSource().randomState(), cellX + dx, cellZ + dz));
            }
        }
        PacketDistributor.sendToPlayer(player, new Payload(links));
    }
}
