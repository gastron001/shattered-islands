package com.example.shatteredislands;

import com.example.shatteredislands.landmarks.LandmarkBlocks;
import com.example.shatteredislands.landmarks.Landmarks;
import com.example.shatteredislands.landmarks.TelescopeAimPayload;
import com.example.shatteredislands.lore.Discovery;
import com.example.shatteredislands.lore.Library;
import com.example.shatteredislands.lore.Lore;
import com.example.shatteredislands.rift.RiftEventPayload;
import com.example.shatteredislands.rift.RiftEvents;
import com.example.shatteredislands.rift.RiftMessagePayload;
import com.example.shatteredislands.rift.RiftSkyPayload;
import com.example.shatteredislands.rift.RiftSpectacle;
import com.example.shatteredislands.rift.RiftTravel;
import com.example.shatteredislands.rift.SwordRifts;
import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.solarium.Solarium;
import com.example.shatteredislands.sunstone.Sunstone;
import com.example.shatteredislands.wings.SoaringRite;
import com.example.shatteredislands.wings.WingChargePayload;
import com.example.shatteredislands.wings.Wings;
import com.example.shatteredislands.world.ArrivalSpot;
import com.example.shatteredislands.world.CloudCharm;
import com.example.shatteredislands.world.FogFloor;
import com.example.shatteredislands.world.StrayPearls;
import com.example.shatteredislands.world.FogReturnPayload;
import com.example.shatteredislands.world.IslandBiomeSource;
import com.example.shatteredislands.world.IslandChunkGenerator;
import com.example.shatteredislands.world.MagicLinks;
import com.example.shatteredislands.world.MobEdges;
import com.example.shatteredislands.world.MobRules;
import com.example.shatteredislands.world.NoBrooms;
import com.example.shatteredislands.world.NoElytra;
import com.example.shatteredislands.world.ShatteredPondFeature;
import com.example.shatteredislands.world.ShatteredTime;
import com.example.shatteredislands.world.depths.DescentPayloads;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(ShatteredIslands.MOD_ID)
public class ShatteredIslands {
    public static final String MOD_ID = "shatteredislands";

    public static final ResourceKey<Level> DIMENSION =
            ResourceKey.create(Registries.DIMENSION, id("shattered_islands"));

    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, MOD_ID);

    private static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, MOD_ID);
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, MOD_ID);

    static {
        GENERATORS.register("islands", () -> IslandChunkGenerator.CODEC);
        BIOME_SOURCES.register("islands", () -> IslandBiomeSource.CODEC);
        FEATURES.register("pond", ShatteredPondFeature::new);
    }

    public ShatteredIslands(IEventBus modBus) {
        ModBlocks.register(modBus);
        ModEntities.register(modBus);
        Solarium.register(modBus);
        Sunstone.register(modBus);
        Refining.register(modBus);
        Lore.register(modBus);
        LandmarkBlocks.register(modBus);
        com.example.shatteredislands.world.depths.DepthsItems.register(modBus);
        Wings.register(modBus);
        SwordRifts.register(modBus);
        CloudCharm.register(modBus);
        SoaringRite.register();
        NoElytra.register();
        NoBrooms.register();
        ModTab.register(modBus);
        Discovery.register();
        SharedAdvancements.register();
        AdvancementOrder.register();
        MagicLinks.register();
        Landmarks.register();
        Library.register();
        com.example.shatteredislands.entity.RelicColossus.register();
        com.example.shatteredislands.lore.Legend.register();
        ModSounds.register(modBus);
        GENERATORS.register(modBus);
        BIOME_SOURCES.register(modBus);
        FEATURES.register(modBus);
        RiftEvents.register();
        RiftSpectacle.register();
        modBus.addListener(ShatteredIslands::registerPayloads);
        MobRules.register();
        ArrivalSpot.register();
        RiftTravel.register();
        FogFloor.register();
        com.example.shatteredislands.world.StaticSpot.register();
        com.example.shatteredislands.world.depths.Descent.register();
        StrayPearls.register();
        MobEdges.register();
        NeoForge.EVENT_BUS.addListener(this::onSleepFinished);
    }

    /** The handler only runs on the client, so the client-only overlay class is never loaded on a server. */
    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(RiftMessagePayload.TYPE, RiftMessagePayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.rift.RiftOverlay.show(payload));
        event.registrar("1").playToClient(RiftSkyPayload.TYPE, RiftSkyPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.rift.RiftSky.update(payload));
        event.registrar("1").playToClient(RiftEventPayload.TYPE, RiftEventPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.rift.OverworldRifts.eventStarted(payload));
        event.registrar("1").playToClient(FogReturnPayload.TYPE, FogReturnPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.world.FogReturnOverlay.caught());
        event.registrar("1").playToClient(com.example.shatteredislands.world.StaticSpotPayload.TYPE,
                com.example.shatteredislands.world.StaticSpotPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.world.StaticSpotClient.set(payload));
        event.registrar("1").playToClient(com.example.shatteredislands.world.StaticSpotPayload.Open.TYPE,
                com.example.shatteredislands.world.StaticSpotPayload.Open.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.world.StaticSpotClient.setOpen(payload.open()));
        event.registrar("1").playToClient(Discovery.Payload.TYPE, Discovery.Payload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.TabSections.setDiscovery(payload.flags()));
        event.registrar("1").playToClient(Library.Payload.TYPE, Library.Payload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.lore.LibraryScreen.set(payload));
        event.registrar("1").playToClient(com.example.shatteredislands.lore.Legend.CameraPayload.TYPE,
                com.example.shatteredislands.lore.Legend.CameraPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.lore.LegendCamera.follow(payload.entity()));
        event.registrar("1").playToClient(com.example.shatteredislands.lore.Legend.Payload.TYPE,
                com.example.shatteredislands.lore.Legend.Payload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.lore.LibraryScreen.setLegend(payload.book()));
        event.registrar("1").playToServer(Library.NotePayload.TYPE, Library.NotePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        Library.noteOpen(player, payload.open());
                    }
                });
        event.registrar("1").playToServer(TelescopeAimPayload.TYPE, TelescopeAimPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        TelescopeAimPayload.handle(payload, player);
                    }
                });
        event.registrar("1").playToServer(Discovery.ReadPayload.TYPE, Discovery.ReadPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        Discovery.onRead(payload, player);
                    }
                });
        event.registrar("1").playToClient(SwordRifts.ListPayload.TYPE, SwordRifts.ListPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.rift.RiftDestinationScreen.open(payload));
        event.registrar("1").playToServer(SwordRifts.ChoosePayload.TYPE, SwordRifts.ChoosePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        SwordRifts.choose(payload, player);
                    }
                });
        event.registrar("1").playToClient(RiftSpectacle.CameraPayload.TYPE, RiftSpectacle.CameraPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.rift.RiftCamera.update(payload));
        event.registrar("1").playToClient(MagicLinks.Payload.TYPE, MagicLinks.Payload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.world.MagicLinksClient.set(payload.links()));
        event.registrar("1").playToClient(Discovery.LearnedPayload.TYPE, Discovery.LearnedPayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.lore.LoreBookScreen.learned(payload.message()));
        event.registrar("1").playToClient(Discovery.NoticePayload.TYPE, Discovery.NoticePayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.lore.UnknownItems.notice(payload.stack()));
        event.registrar("1").playToClient(DescentPayloads.Ask.TYPE, DescentPayloads.Ask.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.DescentScreen.ask(payload.leaving()));
        event.registrar("1").playToClient(DescentPayloads.Jump.TYPE, DescentPayloads.Jump.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.DescentCutscene.jump(payload));
        event.registrar("1").playToClient(DescentPayloads.Arena.TYPE, DescentPayloads.Arena.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.DepthsView.arena(payload));
        event.registrar("1").playToClient(DescentPayloads.Fight.TYPE, DescentPayloads.Fight.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.ColossusFightView.fight(payload));
        event.registrar("1").playToClient(DescentPayloads.Strike.TYPE, DescentPayloads.Strike.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.ColossusFightView.strike(payload.strike()));
        event.registrar("1").playToClient(DescentPayloads.Caught.TYPE, DescentPayloads.Caught.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.ColossusFightView.caught(payload));
        event.registrar("1").playToClient(DescentPayloads.Dying.TYPE, DescentPayloads.Dying.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.DeathScene.dying(payload));
        event.registrar("1").playToClient(DescentPayloads.Beaten.TYPE, DescentPayloads.Beaten.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.world.RiftCompass.beaten(payload.beaten()));
        event.registrar("1").playToClient(DescentPayloads.Hunt.TYPE, DescentPayloads.Hunt.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.HuntView.strike(payload.strike()));
        event.registrar("1").playToClient(DescentPayloads.Moves.TYPE, DescentPayloads.Moves.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.HuntView.moves(payload.place()));
        event.registrar("1").playToClient(DescentPayloads.Grip.TYPE, DescentPayloads.Grip.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.HuntView.grip(payload));
        event.registrar("1").playToClient(DescentPayloads.Volley.TYPE, DescentPayloads.Volley.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.HuntView.volley(payload));
        event.registrar("1").playToClient(DescentPayloads.Arrived.TYPE, DescentPayloads.Arrived.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.HuntView.arrived(payload));
        event.registrar("1").playToClient(DescentPayloads.Crumbles.TYPE, DescentPayloads.Crumbles.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.StormView.crumbles(payload));
        event.registrar("1").playToClient(DescentPayloads.Remains.TYPE, DescentPayloads.Remains.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.RemainsView.lies(payload));
        event.registrar("1").playToClient(DescentPayloads.Storm.TYPE, DescentPayloads.Storm.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.depths.StormView.storm(payload));
        event.registrar("1").playToServer(DescentPayloads.Tell.TYPE, DescentPayloads.Tell.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        com.example.shatteredislands.world.depths.Descent.told(player, payload);
                    }
                });
        event.registrar("1").playToClient(WingChargePayload.TYPE, WingChargePayload.STREAM_CODEC,
                (payload, context) -> com.example.shatteredislands.client.wings.WingsHud.update(payload));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /**
     * Custom dimensions share the overworld's clock and weather and cannot change them,
     * so vanilla sleeping would not skip the night here. Apply it to the overworld.
     */
    private void onSleepFinished(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(DIMENSION)) {
            return;
        }

        // Wake up at the Shattered Islands' own morning (its days are longer, see ShatteredTime).
        ServerLevel overworld = level.getServer().overworld();
        overworld.setDayTime(ShatteredTime.nextMorning(overworld.getDayTime()));
        if (overworld.isRaining()) {
            overworld.setWeatherParameters(0, 0, false, false);
        }
    }
}
