package net.unbeta.content.cube;

import com.mojang.serialization.DataResult;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryOps;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.StructureSet;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.noise.NoiseConfig;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * What a cube planet will hold for a seed, worked out before the world exists, for the Customize Planet screen: the
 * biome at any spot of any face, and how many of each structure land on the faces. It runs the planet's own terrain
 * generator (a copy of it, given the seed), so the biomes and seas are the ones the world will have, as structures
 * see them. Moderner Beta is reached by reflection, as everywhere else in Unbeta.
 */
public final class PlanetSampler {

    /** Blocks from an edge within which a structure is taken not to fit (structures do not cross edges). */
    public static final int EDGE_MARGIN = 48;

    public final long seed;
    public final CubeLayout layout;
    private final DynamicRegistryManager registries;
    private final ChunkGenerator generator;
    private final Object injector;
    private final Method biomeAtBlock;
    private final Object stepAll;
    private final MultiNoiseUtil.MultiNoiseSampler noise = MultiNoiseUtil.createEmptyMultiNoiseSampler();
    private final int seaLevel;

    private PlanetSampler(long seed, CubeLayout layout, DynamicRegistryManager registries, ChunkGenerator generator) throws ReflectiveOperationException {
        this.seed = seed;
        this.layout = layout;
        this.registries = registries;
        this.generator = generator;
        generator.getClass().getMethod("initProvider", long.class).invoke(generator, seed);
        Object source = generator.getBiomeSource();
        source.getClass().getMethod("initProvider", long.class).invoke(source, seed);
        this.injector = generator.getClass().getMethod("getBiomeInjector").invoke(generator);
        Class<?> step = Class.forName("mod.bluestaggo.modernerbeta.world.biome.injector.BiomeInjector$BiomeInjectionStep");
        Object all = null;
        for (Object c : step.getEnumConstants()) if (((Enum<?>) c).name().equals("ALL")) all = c;
        this.stepAll = all;
        this.biomeAtBlock = this.injector.getClass().getMethod("getBiomeAtBlock", int.class, int.class, int.class,
                MultiNoiseUtil.MultiNoiseSampler.class, step);
        this.seaLevel = generator.getSeaLevel();
    }

    /**
     * A sampler for the planet that {@code template} (the overworld generator of a world about to be made) would
     * make with this seed and size; null when it is not a Moderner Beta generator.
     */
    public static @Nullable PlanetSampler create(ChunkGenerator template, DynamicRegistryManager registries, long seed, int chunks) {
        try {
            // A copy, so the generator of the world itself is left alone.
            RegistryOps<NbtElement> ops = RegistryOps.of(NbtOps.INSTANCE, registries);
            DataResult<NbtElement> encoded = ChunkGenerator.CODEC.encodeStart(ops, template);
            NbtElement nbt = encoded.result().orElse(null);
            if (nbt == null) return null;
            ChunkGenerator copy = ChunkGenerator.CODEC.parse(ops, nbt).result().orElse(null);
            if (copy == null) return null;
            return new PlanetSampler(seed, new CubeLayout(chunks), registries, copy);
        } catch (Throwable t) {
            org.slf4j.LoggerFactory.getLogger("Unbeta Cube").warn("Can't preview the planet: {}", t.toString());
            return null;
        }
    }

    /** The surface biome at a storage column, as the world will have it (land, or sea where the ground is low). */
    public RegistryEntry<Biome> biomeAt(int x, int z) {
        int height = this.generator.getHeight(x, z, Heightmap.Type.OCEAN_FLOOR_WG, null, null);
        int y = Math.max(height, this.seaLevel);
        try {
            @SuppressWarnings("unchecked")
            RegistryEntry<Biome> biome = (RegistryEntry<Biome>) this.biomeAtBlock.invoke(this.injector, x, y, z, this.noise, this.stepAll);
            return biome;
        } catch (ReflectiveOperationException e) {
            return this.generator.getBiomeSource().getBiome(x >> 2, y >> 2, z >> 2, this.noise);
        }
    }

    /** The biome at a spot of a face: {@code u}, {@code v} from -radius to radius across it. */
    public RegistryEntry<Biome> biomeOnFace(int face, int u, int v) {
        return this.biomeAt(this.layout.offsetX(face) + u, v);
    }

    /** Every biome the planet's generator can make, in its own order. */
    public List<RegistryEntry<Biome>> allBiomes() {
        // The surface biomes only (Moderner Beta's biome source also holds its cave biomes).
        try {
            Object source = this.generator.getBiomeSource();
            Object provider = source.getClass().getMethod("getBiomeProvider").invoke(source);
            @SuppressWarnings("unchecked")
            List<RegistryEntry<Biome>> list = (List<RegistryEntry<Biome>>) provider.getClass().getMethod("getBiomes").invoke(provider);
            return new ArrayList<>(new java.util.LinkedHashSet<>(list));
        } catch (ReflectiveOperationException | ClassCastException e) {
            return new ArrayList<>(this.generator.getBiomeSource().getBiomes());
        }
    }

    /** True when a block lies on a face far enough from every edge for a structure there to be built. */
    public boolean fitsOnFace(int x, int z) {
        if (!this.layout.inRegion(x, z)) return false;
        int face = this.layout.faceIndexAt(x);
        int u = x - this.layout.offsetX(face);
        return Math.max(Math.abs(u), Math.abs(z)) <= this.layout.radius - EDGE_MARGIN;
    }

    /** One kind of structure (a structure set), and where on the planet it will likely stand. */
    public record Found(RegistryKey<StructureSet> key, List<ChunkPos> places) {}

    /**
     * The structures of the planet: every structure set that builds anything (except mineshafts, which are
     * everywhere), with the places on the faces where one will likely stand. A place counts when it is clear of the
     * edges and its biome suits the structure. Stops early (returning what it has) when {@code cancelled} says so.
     */
    public Map<RegistryKey<StructureSet>, Found> structures(BooleanSupplier cancelled) {
        Map<RegistryKey<StructureSet>, Found> out = new LinkedHashMap<>();
        var sets = this.registries.get(RegistryKeys.STRUCTURE_SET);
        StructurePlacementCalculator calculator = null;
        for (var entry : sets.streamEntries().toList()) {
            if (cancelled.getAsBoolean()) break;
            StructureSet set = entry.value();
            RegistryKey<StructureSet> key = entry.registryKey();
            if (set.structures().isEmpty() || key.getValue().getPath().equals("mineshafts")) continue;
            // Only structures that can stand in this planet's biomes (Moderner Beta also has some for other kinds of world).
            boolean possible = false;
            for (StructureSet.WeightedEntry e : set.structures()) {
                for (RegistryEntry<Biome> b : this.generator.getBiomeSource().getBiomes()) {
                    if (e.structure().value().getValidBiomes().contains(b)) { possible = true; break; }
                }
            }
            if (!possible) continue;
            List<ChunkPos> places = new ArrayList<>();
            if (set.placement() instanceof RandomSpreadStructurePlacement spread) {
                int spacing = spread.getSpacing();
                for (int face = 0; face < CubeLayout.FACES.length; face++) {
                    int x0 = this.layout.offsetX(face) - this.layout.radius, x1 = this.layout.offsetX(face) + this.layout.radius;
                    int cellX0 = Math.floorDiv(x0 >> 4, spacing), cellX1 = Math.floorDiv(x1 >> 4, spacing);
                    int cellZ0 = Math.floorDiv(-this.layout.radius >> 4, spacing), cellZ1 = Math.floorDiv(this.layout.radius >> 4, spacing);
                    for (int cx = cellX0; cx <= cellX1; cx++) {
                        for (int cz = cellZ0; cz <= cellZ1; cz++) {
                            ChunkPos start = spread.getStartChunk(this.seed, cx * spacing, cz * spacing);
                            if (this.suits(set, start)) places.add(start);
                        }
                    }
                }
            } else if (set.placement() instanceof ConcentricRingsStructurePlacement rings) {
                if (calculator == null) {
                    NoiseConfig noiseConfig = NoiseConfig.create(this.registries.createRegistryLookup(), Cube.SETTINGS, this.seed);
                    calculator = StructurePlacementCalculator.create(noiseConfig, this.seed, this.generator.getBiomeSource(), sets.streamEntries().map(e -> (RegistryEntry<StructureSet>) e));
                }
                List<ChunkPos> all = calculator.getPlacementPositions(rings);
                if (all != null) for (ChunkPos p : all) if (this.fitsOnFace(p.getCenterX(), p.getCenterZ())) places.add(p);
            } else {
                continue;
            }
            out.put(key, new Found(key, places));
        }
        return out;
    }

    private boolean suits(StructureSet set, ChunkPos start) {
        int x = start.getCenterX(), z = start.getCenterZ();
        if (!this.fitsOnFace(x, z)) return false;
        // Unbeta's own strongholds keep away from spawn (the middle of the top face).
        if (set.structures().get(0).structure().getKey().map(k -> k.getValue().getNamespace().equals("unbeta-content")).orElse(false)
                && net.unbeta.content.skyhold.SkyholdSpawnGuard.tooClose(x, z)) return false;
        RegistryEntry<Biome> biome = this.biomeAt(x, z);
        for (StructureSet.WeightedEntry e : set.structures()) {
            if (e.structure().value().getValidBiomes().contains(biome)) return true;
        }
        return false;
    }

    /** Test aid: compares the preview with the world itself at spots on every face (-Dunbeta.cube.previewTest). */
    public static void selfTest(net.minecraft.server.world.ServerWorld world) {
        CubeLayout l = Cube.of(world);
        if (l == null) return;
        var log = org.slf4j.LoggerFactory.getLogger("Unbeta Cube");
        long t0 = System.currentTimeMillis();
        PlanetSampler s = create(world.getChunkManager().getChunkGenerator(), world.getRegistryManager(), world.getSeed(), l.diameterChunks);
        if (s == null) { log.info("preview test: no sampler"); return; }
        int same = 0, total = 0;
        StringBuilder diff = new StringBuilder();
        for (int face = 0; face < 6; face++) {
            for (int i = 0; i < 8; i++) {
                int u = (int) ((i * 37 % 15 - 7) / 8.0 * (l.radius - 20)), v = (int) ((i * 53 % 13 - 6) / 7.0 * (l.radius - 20));
                int x = l.offsetX(face) + u, z = v;
                RegistryEntry<Biome> preview = s.biomeOnFace(face, u, v);
                world.getChunk(x >> 4, z >> 4);
                int top = world.getTopY(Heightmap.Type.OCEAN_FLOOR, x, z);
                RegistryEntry<Biome> real = world.getBiome(new net.minecraft.util.math.BlockPos(x, Math.max(top, world.getSeaLevel()), z));
                total++;
                if (real.equals(preview)) same++;
                else diff.append(" | f").append(face).append(" ").append(u).append(",").append(v).append(" preview ")
                        .append(preview.getKey().map(k -> k.getValue().getPath()).orElse("?")).append(" real ")
                        .append(real.getKey().map(k -> k.getValue().getPath()).orElse("?")).append(" top ").append(top);
            }
        }
        log.info("preview test: {}/{} biomes match in {} ms{}", same, total, System.currentTimeMillis() - t0, diff);
        long t1 = System.currentTimeMillis();
        for (Found f : s.structures(() -> false).values()) log.info("preview test: {} x{} {}", f.key().getValue(), f.places().size(), f.places());
        log.info("preview test: structures in {} ms", System.currentTimeMillis() - t1);
    }
}
