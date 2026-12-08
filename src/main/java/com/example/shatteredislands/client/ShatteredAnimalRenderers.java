package com.example.shatteredislands.client;

import com.example.shatteredislands.client.wings.MetalWings;
import com.example.shatteredislands.client.wings.WingLayers;
import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.entity.ShatteredCow;
import com.example.shatteredislands.entity.ShatteredPig;
import com.example.shatteredislands.entity.ShatteredSheep;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.CowModel;
import net.minecraft.client.model.PigModel;
import net.minecraft.client.model.SheepFurModel;
import net.minecraft.client.model.SheepModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.SaddleLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Sheep;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * The Shattered Islands' animals, winged (solarium wings, see MetalWings), drawn with the mod's own
 * model layers and the vanilla pig, cow and sheep textures. The shapes start as the vanilla ones;
 * to change one, give its layer a different LayerDefinition in {@link #registerLayers} (and give
 * it a texture of its own to match).
 */
public final class ShatteredAnimalRenderers {
    public static final ModelLayerLocation PIG = layer("shattered_pig"), PIG_SADDLE = layer("shattered_pig_saddle"),
            COW = layer("shattered_cow"), SHEEP = layer("shattered_sheep"), SHEEP_FUR = layer("shattered_sheep_fur");

    /** The vanilla animals' own textures. */
    private static final ResourceLocation PIG_TEXTURE = vanilla("pig/pig"),
            PIG_SADDLE_TEXTURE = vanilla("pig/pig_saddle"), COW_TEXTURE = vanilla("cow/cow"),
            SHEEP_TEXTURE = vanilla("sheep/sheep"), SHEEP_FUR_TEXTURE = vanilla("sheep/sheep_fur");

    private ShatteredAnimalRenderers() {}

    private static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(ShatteredIslands.MOD_ID, name), "main");
    }

    private static ResourceLocation vanilla(String name) {
        return ResourceLocation.withDefaultNamespace("textures/entity/" + name + ".png");
    }

    /** The shapes of the animals' models. */
    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(PIG, () -> PigModel.createBodyLayer(CubeDeformation.NONE));
        event.registerLayerDefinition(PIG_SADDLE, () -> PigModel.createBodyLayer(new CubeDeformation(0.5f)));
        event.registerLayerDefinition(COW, CowModel::createBodyLayer);
        event.registerLayerDefinition(SHEEP, SheepModel::createBodyLayer);
        event.registerLayerDefinition(SHEEP_FUR, SheepFurModel::createFurLayer);
        event.registerLayerDefinition(MetalWings.LAYER, MetalWings::createLayer);
    }

    public static class Pig extends MobRenderer<ShatteredPig, PigModel<ShatteredPig>> {
        public Pig(EntityRendererProvider.Context context) {
            super(context, new PigModel<>(context.bakeLayer(PIG)), 0.7f);
            addLayer(new SaddleLayer<>(this, new PigModel<>(context.bakeLayer(PIG_SADDLE)), PIG_SADDLE_TEXTURE));
            addLayer(new WingLayers.Animal<>(this, new MetalWings(context.bakeLayer(MetalWings.LAYER)), 9.5f, -4, 0.55f));
        }

        @Override
        public ResourceLocation getTextureLocation(ShatteredPig pig) {
            return PIG_TEXTURE;
        }
    }

    public static class Cow extends MobRenderer<ShatteredCow, CowModel<ShatteredCow>> {
        public Cow(EntityRendererProvider.Context context) {
            super(context, new CowModel<>(context.bakeLayer(COW)), 0.7f);
            addLayer(new WingLayers.Animal<>(this, new MetalWings(context.bakeLayer(MetalWings.LAYER)), 1.5f, -4, 0.65f));
        }

        @Override
        public ResourceLocation getTextureLocation(ShatteredCow cow) {
            return COW_TEXTURE;
        }
    }

    public static class SheepRenderer extends MobRenderer<ShatteredSheep, SheepModel<ShatteredSheep>> {
        public SheepRenderer(EntityRendererProvider.Context context) {
            super(context, new SheepModel<>(context.bakeLayer(SHEEP)), 0.7f);
            addLayer(new Wool(this, new SheepFurModel<>(context.bakeLayer(SHEEP_FUR))));
            addLayer(new WingLayers.Animal<>(this, new MetalWings(context.bakeLayer(MetalWings.LAYER)), 4.0f, -4, 0.6f));
        }

        @Override
        public ResourceLocation getTextureLocation(ShatteredSheep sheep) {
            return SHEEP_TEXTURE;
        }
    }

    /** The sheep's wool, in its dye colour, until it is sheared. */
    private static class Wool extends RenderLayer<ShatteredSheep, SheepModel<ShatteredSheep>> {
        private final SheepFurModel<ShatteredSheep> model;

        Wool(RenderLayerParent<ShatteredSheep, SheepModel<ShatteredSheep>> parent, SheepFurModel<ShatteredSheep> model) {
            super(parent);
            this.model = model;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, ShatteredSheep sheep, float limbSwing,
                           float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            if (sheep.isSheared() || sheep.isInvisible()) {
                return;
            }
            coloredCutoutModelCopyLayerRender(getParentModel(), model, SHEEP_FUR_TEXTURE, pose, buffers, light, sheep,
                    limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, partialTick,
                    Sheep.getColor(sheep.getColor()));
        }
    }
}
