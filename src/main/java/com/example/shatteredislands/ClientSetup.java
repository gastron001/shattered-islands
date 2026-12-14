package com.example.shatteredislands;

import com.example.shatteredislands.rift.SwordRifts;
import com.example.shatteredislands.solarium.Refining;
import com.example.shatteredislands.sunstone.LiquidSunstone;
import com.example.shatteredislands.sunstone.Sunstone;
import com.example.shatteredislands.wings.SoaringRite;
import com.example.shatteredislands.wings.Wings;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import com.example.shatteredislands.client.rift.RiftOverlay;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;

import java.util.Map;
import java.util.function.Supplier;

/** Removes vanilla clouds in the sky dimension, and draws its sky; colours the clouds. */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(Wings::clientSetup);
        // Books of Soaring have a look of their own, one for each level: assets/minecraft/models/
        // item/enchanted_book.json picks it by this value, the book's Soaring level over three.
        // Items not yet discovered look unknown (client/UnknownItems).
        event.enqueueWork(com.example.shatteredislands.client.lore.UnknownItems::registerProperties);
        // In the Shattered Islands compasses lead to the rift, or to the colossus (client/world/RiftCompass).
        event.enqueueWork(com.example.shatteredislands.client.world.RiftCompass::register);
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                net.minecraft.world.item.Items.ENCHANTED_BOOK, ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "soaring"),
                (stack, level, entity, seed) -> {
                    var stored = stack.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
                    if (stored != null) {
                        for (var entry : stored.entrySet()) {
                            if (entry.getKey().is(Wings.SOARING)) {
                                return Math.min(SoaringRite.MAX_LEVEL, entry.getIntValue()) / (float) SoaringRite.MAX_LEVEL;
                            }
                        }
                    }
                    return 0;
                }));
    }

    /** Waves from the colossus' place on the screens of Create: Radars; last, so that mods that draw those themselves come first. */
    @SubscribeEvent
    static void loaded(net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent event) {
        if (net.neoforged.fml.ModList.get().isLoaded("create_radar")) {
            event.enqueueWork(() -> {
                try {
                    com.example.shatteredislands.compat.RadarWaves.register();
                } catch (LinkageError error) {
                    // Before 5 it had no API to draw with.
                    com.mojang.logging.LogUtils.getLogger().warn("Shattered Islands cannot draw on this version of Create: Radars", error);
                }
            });
        }
    }

    /** Liquid Sunstone's look (it only exists with Create, see LiquidSunstone). */
    @SubscribeEvent
    static void clientExtensions(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event) {
        if (!Refining.CREATE) {
            return;
        }
        event.registerFluidType(new net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions() {
            private static final ResourceLocation STILL =
                    ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "block/liquid_sunstone_still");
            private static final ResourceLocation FLOW =
                    ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "block/liquid_sunstone_flow");

            @Override
            public ResourceLocation getStillTexture() {
                return STILL;
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return FLOW;
            }
        }, LiquidSunstone.TYPE.get());
    }

    /** Rift messages, drawn just above the crosshair layer so they sit over it. */
    @SubscribeEvent
    static void guiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, RiftOverlay.LAYER_ID, RiftOverlay::render);
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, com.example.shatteredislands.client.solarium.MultitoolHud.LAYER_ID,
                com.example.shatteredislands.client.solarium.MultitoolHud::render);
        event.registerAbove(VanillaGuiLayers.HOTBAR, com.example.shatteredislands.client.wings.WingsHud.LAYER_ID,
                com.example.shatteredislands.client.wings.WingsHud::render);
        // Inside a cloud, like powder snow's frost.
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, com.example.shatteredislands.client.world.CloudOverlay.LAYER_ID,
                com.example.shatteredislands.client.world.CloudOverlay::render);
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, com.example.shatteredislands.client.depths.ColossusHud.LAYER_ID,
                com.example.shatteredislands.client.depths.ColossusHud::render);
        event.registerAboveAll(com.example.shatteredislands.client.depths.DescentCutscene.LAYER_ID,
                com.example.shatteredislands.client.depths.DescentCutscene::render);
        // Blacks out the whole HUD, so above everything.
        event.registerAboveAll(com.example.shatteredislands.client.world.FogReturnOverlay.LAYER_ID,
                com.example.shatteredislands.client.world.FogReturnOverlay::render);
    }

    /** The animals' own model shapes (see client/ShatteredAnimalRenderers). */
    @SubscribeEvent
    static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        com.example.shatteredislands.client.ShatteredAnimalRenderers.registerLayers(event);
        event.registerLayerDefinition(com.example.shatteredislands.client.boss.RelicColossusModel.LAYER,
                com.example.shatteredislands.client.boss.RelicColossusModel::createLayer);
    }

    /** Players wearing Solarium Wings show them on their back, and so do armor stands. */
    @SubscribeEvent
    static void playerLayers(EntityRenderersEvent.AddLayers event) {
        for (net.minecraft.client.resources.PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer) {
                renderer.addLayer(new com.example.shatteredislands.client.wings.WingLayers.Player(renderer,
                        new com.example.shatteredislands.client.wings.MetalWings(event.getEntityModels()
                                .bakeLayer(com.example.shatteredislands.client.wings.MetalWings.LAYER))));
            }
        }
        // Armor stands show them too, posed by crouching and using the stand (see wings/StandWings).
        if (event.getRenderer(net.minecraft.world.entity.EntityType.ARMOR_STAND)
                instanceof net.minecraft.client.renderer.entity.ArmorStandRenderer stand) {
            stand.addLayer(new com.example.shatteredislands.client.wings.WingLayers.Stand(stand,
                    new com.example.shatteredislands.client.wings.MetalWings(event.getEntityModels()
                            .bakeLayer(com.example.shatteredislands.client.wings.MetalWings.LAYER))));
        }
    }

    /** Sky animals: their own models and textures, see client/ShatteredAnimalRenderers. */
    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SHATTERED_PIG.get(), com.example.shatteredislands.client.ShatteredAnimalRenderers.Pig::new);
        event.registerEntityRenderer(ModEntities.SHATTERED_COW.get(), com.example.shatteredislands.client.ShatteredAnimalRenderers.Cow::new);
        event.registerEntityRenderer(ModEntities.SHATTERED_SHEEP.get(), com.example.shatteredislands.client.ShatteredAnimalRenderers.SheepRenderer::new);
        event.registerEntityRenderer(ModEntities.RIFT_SWORD.get(), com.example.shatteredislands.client.rift.RiftSwordRenderer::new);
        event.registerEntityRenderer(ModEntities.RELIC_COLOSSUS.get(), com.example.shatteredislands.client.boss.RelicColossusRenderer::new);
        event.registerEntityRenderer(SwordRifts.RIFT_CUT.get(), com.example.shatteredislands.client.rift.RiftCutRenderer::new);
        event.registerBlockEntityRenderer(SwordRifts.PEDESTAL_ENTITY.get(), com.example.shatteredislands.client.rift.SwordPedestalRenderer::new);
        event.registerBlockEntityRenderer(Sunstone.SUNSTONE_FOCUS_ENTITY.get(), com.example.shatteredislands.client.sunstone.SunstoneFocusRenderer::new);
        event.registerBlockEntityRenderer(Refining.SUNSTONE_PEDESTAL_ENTITY.get(), com.example.shatteredislands.client.sunstone.SunstonePedestalRenderer::new);
        // The enchanting table, with the book laid on it for the Soaring rite (see SoaringRite).
        event.registerBlockEntityRenderer(net.minecraft.world.level.block.entity.BlockEntityType.ENCHANTING_TABLE,
                com.example.shatteredislands.client.wings.RiteTableRenderer::new);
    }

    /**
     * Sky like the overworld's but without the vanilla cloud layer: a NaN cloud height turns
     * cloud rendering off. The sky itself is the islands' own (client/world/StarSky). Used by
     * dimension type shatteredislands:shattered_islands ("effects").
     */
    @SubscribeEvent
    static void dimensionEffects(RegisterDimensionSpecialEffectsEvent event) {
        event.register(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, "shattered_islands"),
                new DimensionSpecialEffects(Float.NaN, true, DimensionSpecialEffects.SkyType.NORMAL, false, false) {
                    @Override
                    public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
                        return fogColor.multiply(brightness * 0.94F + 0.06F, brightness * 0.94F + 0.06F,
                                brightness * 0.91F + 0.09F);
                    }

                    @Override
                    public boolean isFoggyAt(int x, int y) {
                        return false;
                    }

                    // The Depths: no weather, and a gloom of their own.
                    @Override
                    public boolean renderSnowAndRain(net.minecraft.client.multiplayer.ClientLevel level, int ticks, float partialTick,
                                                     net.minecraft.client.renderer.LightTexture light, double x, double y, double z) {
                        return com.example.shatteredislands.client.depths.DepthsView.active();
                    }

                    @Override
                    public boolean tickRain(net.minecraft.client.multiplayer.ClientLevel level, int ticks, net.minecraft.client.Camera camera) {
                        return com.example.shatteredislands.client.depths.DepthsView.active();
                    }

                    @Override
                    public void adjustLightmapColors(net.minecraft.client.multiplayer.ClientLevel level, float partialTick, float skyDarken,
                                                     float blockFlicker, float skyLight, int block, int sky, org.joml.Vector3f colour) {
                        if (com.example.shatteredislands.client.depths.DepthsView.active()) {
                            com.example.shatteredislands.client.depths.DepthsView.light(block, sky, colour);
                        }
                    }

                    @Override
                    public boolean renderSky(net.minecraft.client.multiplayer.ClientLevel level, int ticks, float partialTick,
                                             org.joml.Matrix4f modelViewMatrix, net.minecraft.client.Camera camera,
                                             org.joml.Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
                        if (com.example.shatteredislands.client.depths.DepthsView.active()) {
                            return true;  // nothing but fog
                        }
                        return com.example.shatteredislands.client.world.StarSky.renderSky(level, partialTick,
                                modelViewMatrix, camera, projectionMatrix, isFoggy, setupFog);
                    }
                });
    }

    @SubscribeEvent
    static void blockColors(RegisterColorHandlersEvent.Block event) {
        // Grey while it rains in the Shattered Islands (client/CloudWeather).
        event.register((state, level, pos, tintIndex) -> com.example.shatteredislands.client.world.CloudWeather.colour(),
                ModBlocks.CLOUD.get());
    }

}
