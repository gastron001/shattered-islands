package com.example.shatteredislands.client.world;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.rift.RiftTravel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.CompassItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.CompassItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * Where a plain compass leads in the Shattered Islands: to the central rift (RiftTravel), until the static spot
 * has appeared (StaticSpot); from then on to the spot, the way down to the colossus (depths/Descent), for as long
 * as this player has not beaten it, and after that back to the rift, until it has rebuilt itself. Elsewhere, and lodestone compasses
 * everywhere, as in vanilla.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class RiftCompass {
    /** Whether this player has beaten the colossus, as the server says (DescentPayloads.Beaten). */
    private static boolean beaten;

    private RiftCompass() {}

    /** Replaces the compass' needle (vanilla's "angle"); run once, on the main thread. */
    public static void register() {
        ItemProperties.register(Items.COMPASS, ResourceLocation.withDefaultNamespace("angle"),
                new CompassItemPropertyFunction(RiftCompass::target));
    }

    public static void beaten(boolean value) {
        beaten = value;
    }

    /** Whether the colossus is broken, for this player, and nothing to be heard of it (ArenaGrind). */
    static boolean beaten() {
        return beaten;
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        beaten = false;
    }

    private static GlobalPos target(ClientLevel level, ItemStack stack, Entity entity) {
        LodestoneTracker tracker = stack.get(DataComponents.LODESTONE_TRACKER);
        if (tracker != null) {
            return tracker.target().orElse(null);
        }
        if (!level.dimension().equals(ShatteredIslands.DIMENSION)) {
            return CompassItem.getSpawnPosition(level);
        }
        Vec3 spot = StaticSpotClient.middle();
        if (spot != null && !beaten) {
            return GlobalPos.of(level.dimension(), BlockPos.containing(spot));
        }
        return GlobalPos.of(level.dimension(),
                BlockPos.containing(RiftTravel.CENTRAL_X, RiftTravel.CENTRAL_Y, RiftTravel.CENTRAL_Z));
    }
}
