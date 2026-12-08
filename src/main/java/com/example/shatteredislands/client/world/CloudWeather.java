package com.example.shatteredislands.client.world;

import com.example.shatteredislands.ModBlocks;
import com.example.shatteredislands.ShatteredIslands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * In the Shattered Islands, the clouds turn grey while it rains, a dark slate grey once it
 * thunders, and white again after (the cloud models are tinted, see ClientSetup). The tint is baked into the
 * chunks as they are built, so it changes in a few steps, and each step rebuilds only the chunk
 * sections that hold clouds.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class CloudWeather {
    private static final int CLEAR = 0xFFFFFF, RAIN = 0x9A9EA6, STORM = 0x50545C;
    /** How many shades between clear and full rain (and again to a storm). */
    private static final int STEPS = 5;
    private static int rain, storm;

    private CloudWeather() {}

    /** The clouds' tint now. */
    public static int colour() {
        int wet = FastColor.ARGB32.lerp((float) rain / STEPS, CLEAR, RAIN);
        return FastColor.ARGB32.lerp((float) storm / STEPS, wet, STORM) & 0xFFFFFF;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        boolean here = level != null && level.dimension().equals(ShatteredIslands.DIMENSION);
        int newRain = here ? Math.round(level.getRainLevel(1) * STEPS) : 0;
        int newStorm = here ? Math.round(level.getThunderLevel(1) * STEPS) : 0;
        if (newRain == rain && newStorm == storm) {
            return;
        }
        rain = newRain;
        storm = newStorm;
        if (level != null) {
            rebuildClouds(level);
        }
    }

    /** Asks for every loaded chunk section that may hold a cloud to be built again, with the new tint. */
    private static void rebuildClouds(ClientLevel level) {
        Minecraft minecraft = Minecraft.getInstance();
        Block cloud = ModBlocks.CLOUD.get();
        int radius = minecraft.options.getEffectiveRenderDistance() + 1;
        SectionPos centre = SectionPos.of(minecraft.gameRenderer.getMainCamera().getPosition());
        for (int cx = centre.x() - radius; cx <= centre.x() + radius; cx++) {
            for (int cz = centre.z() - radius; cz <= centre.z() + radius; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (!sections[i].hasOnlyAir() && sections[i].maybeHas(state -> state.is(cloud))) {
                        minecraft.levelRenderer.setSectionDirty(cx, level.getSectionYFromSectionIndex(i), cz);
                    }
                }
            }
        }
    }
}
