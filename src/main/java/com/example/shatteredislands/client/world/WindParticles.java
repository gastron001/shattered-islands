package com.example.shatteredislands.client.world;

import com.example.shatteredislands.ShatteredIslands;
import com.example.shatteredislands.client.depths.DepthsView;
import com.example.shatteredislands.rift.RiftTravel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Visible wind in the Shattered Islands: vanilla cloud particles that sweep past the player in open
 * sky, the way the wind blows (see Wind), more of them in gusts. Within {@link #PULL_RADIUS} blocks
 * of the central rift they bend towards it and spiral in, faster the closer they get, and vanish
 * into it.
 */
@EventBusSubscriber(modid = ShatteredIslands.MOD_ID, value = Dist.CLIENT)
public final class WindParticles {
    private static final int MAX = 45;
    /** Puffs appear within this many blocks of the player (sideways), and this far up or down. */
    private static final float SPREAD = 22, SPREAD_Y = 10;
    /** Puffs move this many times faster than the fog drifts. */
    private static final float SPEED_FACTOR = 2.2f;
    /** Size, as a multiple of a vanilla cloud particle. */
    private static final float SCALE = 0.7f;
    /** The central rift pulls puffs in within this many blocks, and swallows them this close. */
    private static final double PULL_RADIUS = 64, SWALLOW = 2.5;

    /** A particle being blown along. The game drops particles unasked (reloads), so its end is timed here too. */
    private record Puff(Particle particle, int end, double lift) {}

    private static final List<Puff> puffs = new ArrayList<>();
    private static int ticks;

    private WindParticles() {}

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || !level.dimension().equals(ShatteredIslands.DIMENSION) || DepthsView.active()) {
            clear();
            return;
        }
        if (minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        ticks++;
        float strength = Wind.strength(Wind.seconds(0));
        double speed = Wind.SPEED * SPEED_FACTOR * (0.6 + 0.6 * strength) / 20;  // blocks per tick

        for (Iterator<Puff> it = puffs.iterator(); it.hasNext(); ) {
            Puff puff = it.next();
            if (!puff.particle.isAlive() || ticks > puff.end) {
                it.remove();
            } else if (!blow(puff, speed)) {
                puff.particle.remove();
                it.remove();
            }
        }

        // New puffs, more in a gust.
        ParticleStatus setting = minecraft.options.particles().get();
        if (setting == ParticleStatus.MINIMAL) {
            return;
        }
        RandomSource random = level.random;
        float chance = strength * strength * (setting == ParticleStatus.DECREASED ? 0.5f : 1);
        if (puffs.size() >= MAX || random.nextFloat() >= chance) {
            return;
        }
        Vec3 at = minecraft.player.position().add((random.nextFloat() * 2 - 1) * SPREAD,
                (random.nextFloat() * 2 - 1) * SPREAD_Y + 1, (random.nextFloat() * 2 - 1) * SPREAD);
        BlockPos pos = BlockPos.containing(at);
        if (!level.getBlockState(pos).isAir() || !level.canSeeSky(pos)) {
            return;  // only out in the open air
        }
        Particle particle = minecraft.particleEngine.createParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, 0, 0, 0);
        if (particle != null) {
            particle.scale(SCALE);
            Puff puff = new Puff(particle, ticks + particle.getLifetime() + 1, (random.nextFloat() - 0.5) * 0.03);
            blow(puff, speed);
            puffs.add(puff);
        }
    }

    /** Sets how the puff moves in the next tick; false if the central rift swallows it. */
    private static boolean blow(Puff puff, double speed) {
        Vec3 velocity = new Vec3(Wind.dirX() * speed, puff.lift, Wind.dirZ() * speed);
        Vec3 toRift = new Vec3(RiftTravel.CENTRAL_X, RiftTravel.CENTRAL_Y, RiftTravel.CENTRAL_Z).subtract(puff.particle.getPos());
        double distance = toRift.length();
        if (distance < PULL_RADIUS) {
            // Drawn in, swirling round the rift, ever faster towards it.
            double pull = 1 - distance / PULL_RADIUS;
            pull = pull * pull * (3 - 2 * pull);
            Vec3 in = toRift.normalize();
            Vec3 swirl = in.cross(new Vec3(0, 1, 0)).normalize().scale(0.6);
            Vec3 drawn = in.add(swirl).normalize().scale(speed * (1.2 + 2.5 * pull));
            velocity = velocity.lerp(drawn, pull);
            if (distance < SWALLOW + velocity.length()) {
                return false;
            }
        }
        puff.particle.setParticleSpeed(velocity.x, velocity.y, velocity.z);
        return true;
    }

    private static void clear() {
        puffs.forEach(puff -> puff.particle.remove());
        puffs.clear();
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }
}
