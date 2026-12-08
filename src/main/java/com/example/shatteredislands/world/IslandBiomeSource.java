package com.example.shatteredislands.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Biomes in irregular patches about {@code patch_size} blocks across, so a normal island
 * usually spans a few biomes and a giant one many. Each patch is picked by weight, except
 * the patch holding 0,0 and patches centred within {@code center_radius} blocks of it,
 * which are always {@code center}. Within {@code rift_radius} blocks of the central rift (0, 0) it
 * is {@code rift_biome}, if set, with a slightly wavy edge.
 *
 * <p>The patches depend only on position, not the world seed, so they are the same in every
 * world. The islands themselves still differ per seed.
 */
public class IslandBiomeSource extends BiomeSource {
    public record Entry(Holder<Biome> biome, int weight) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Biome.CODEC.fieldOf("biome").forGetter(Entry::biome),
                Codec.intRange(1, 1000).fieldOf("weight").forGetter(Entry::weight)
        ).apply(instance, Entry::new));
    }

    public static final MapCodec<IslandBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(8, 4096).optionalFieldOf("patch_size", 56).forGetter(s -> s.patchSize),
            Biome.CODEC.fieldOf("center").forGetter(s -> s.center),
            Codec.intRange(0, 4096).optionalFieldOf("center_radius", 45).forGetter(s -> s.centerRadius),
            Entry.CODEC.listOf().fieldOf("biomes").forGetter(s -> s.biomes),
            Biome.CODEC.optionalFieldOf("rift_biome").forGetter(s -> s.riftBiome),
            Codec.intRange(0, 4096).optionalFieldOf("rift_radius", 60).forGetter(s -> s.riftRadius)
    ).apply(instance, IslandBiomeSource::new));

    private final int patchSize;
    private final Holder<Biome> center;
    private final int centerRadius;
    private final List<Entry> biomes;
    private final Optional<Holder<Biome>> riftBiome;
    private final int riftRadius;
    private final int totalWeight;
    /** The patch that holds 0,0 is always the centre biome, wherever its point lies. */
    private final long originPatch;

    public IslandBiomeSource(int patchSize, Holder<Biome> center, int centerRadius, List<Entry> biomes,
                             Optional<Holder<Biome>> riftBiome, int riftRadius) {
        if (biomes.isEmpty()) {
            throw new IllegalArgumentException("Island biome source needs at least one biome");
        }
        this.patchSize = patchSize;
        this.center = center;
        this.centerRadius = centerRadius;
        this.biomes = biomes;
        this.riftBiome = riftBiome;
        this.riftRadius = riftRadius;
        this.totalWeight = biomes.stream().mapToInt(Entry::weight).sum();
        this.originPatch = nearestPoint(0, 0).hash();
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(Stream.concat(Stream.of(center), riftBiome.stream()), biomes.stream().map(Entry::biome)).distinct();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        int x = QuartPos.toBlock(quartX) + 2, z = QuartPos.toBlock(quartZ) + 2;
        if (riftBiome.isPresent()) {
            double angle = Math.atan2(z, x);
            double radius = riftRadius + 4 * Math.sin(angle * 3 + 0.8) + 2.5 * Math.sin(angle * 7 + 2.1);
            if ((double) x * x + (double) z * z < radius * radius) {
                return riftBiome.get();
            }
        }
        Patch patch = nearestPoint(x, z);
        long hash = patch.hash();
        if (hash == originPatch || patch.x() * patch.x() + patch.z() * patch.z() < (double) centerRadius * centerRadius) {
            return center;
        }
        int pick = (int) Math.floorMod(hash >>> 32, (long) totalWeight);
        for (Entry entry : biomes) {
            pick -= entry.weight();
            if (pick < 0) {
                return entry.biome();
            }
        }
        return biomes.get(0).biome();
    }

    /**
     * Whether x, z lies in the rift's biome, or within margin blocks outside its edge (where the
     * rift's colour still blends in).
     */
    public boolean nearRift(int x, int z, int margin) {
        if (riftBiome.isEmpty()) {
            return false;
        }
        double angle = Math.atan2(z, x);
        double radius = riftRadius + margin + 4 * Math.sin(angle * 3 + 0.8) + 2.5 * Math.sin(angle * 7 + 2.1);
        return (double) x * x + (double) z * z < radius * radius;
    }

    private record Patch(double x, double z, long hash) {}

    /** @return the patch point that owns this position */
    private Patch nearestPoint(double x, double z) {
        // Bend the borders so patches are not plain polygons.
        double scale = patchSize / 56.0;
        double wx = x + scale * (14 * Math.sin(z * 0.035 / scale + 1.3) + 6 * Math.sin(z * 0.09 / scale + 4.1));
        double wz = z + scale * (14 * Math.sin(x * 0.033 / scale + 0.7) + 6 * Math.sin(x * 0.087 / scale + 2.6));

        // Nearest of one jittered point per grid square decides the patch.
        int gridX = (int) Math.floor(wx / patchSize);
        int gridZ = (int) Math.floor(wz / patchSize);
        double best = Double.MAX_VALUE;
        Patch result = null;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                long hash = hash(gridX + i, gridZ + j);
                double px = (gridX + i + 0.1 + 0.8 * ((hash & 0xFFFF) / 65535.0)) * patchSize;
                double pz = (gridZ + j + 0.1 + 0.8 * (((hash >>> 16) & 0xFFFF) / 65535.0)) * patchSize;
                double d = (px - wx) * (px - wx) + (pz - wz) * (pz - wz);
                if (d < best) {
                    best = d;
                    result = new Patch(px, pz, hash);
                }
            }
        }
        return result;
    }

    private static long hash(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 32;
        return h;
    }
}
