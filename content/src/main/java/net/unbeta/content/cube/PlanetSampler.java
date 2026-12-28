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
    private static final boolean DEBUG = Boolean.getBoolean("unbeta.planet.debug");

    public long seed;
    public final CubeLayout layout;
    private final DynamicRegistryManager registries;
    private final ChunkGenerator generator;
    private final Object injector;
    private final Method biomeAtBlock;
    private final Object stepAll;
    private final MultiNoiseUtil.MultiNoiseSampler noise = MultiNoiseUtil.createEmptyMultiNoiseSampler();
    private final int seaLevel;
    private final Method oceanBiome;
    /** The structure pieces, to build structures as the world will (null: guess from their usual size instead). */
    private final net.minecraft.structure.@Nullable StructureTemplateManager templates;
    private final net.minecraft.world.HeightLimitView heights;
    private @Nullable NoiseConfig noiseConfig;

    private PlanetSampler(long seed, CubeLayout layout, DynamicRegistryManager registries, ChunkGenerator generator,
                          net.minecraft.structure.@Nullable StructureTemplateManager templates, net.minecraft.world.HeightLimitView heights) throws ReflectiveOperationException {
        this.templates = templates;
        this.heights = heights;
        this.layout = layout;
        this.registries = registries;
        this.generator = generator;
        this.reseed(seed);
        this.oceanBiome = generator.getBiomeSource().getClass().getMethod("getOceanBiome", int.class, int.class, int.class);
        this.injector = generator.getClass().getMethod("getBiomeInjector").invoke(generator);
        Class<?> step = Class.forName("mod.bluestaggo.modernerbeta.world.biome.injector.BiomeInjector$BiomeInjectionStep");
        Object all = null;
        for (Object c : step.getEnumConstants()) if (((Enum<?>) c).name().equals("ALL")) all = c;
        this.stepAll = all;
        this.biomeAtBlock = this.injector.getClass().getMethod("getBiomeAtBlock", int.class, int.class, int.class,
                MultiNoiseUtil.MultiNoiseSampler.class, step);
        this.seaLevel = generator.getSeaLevel();
    }

    /** Switches this sampler to another seed (for a seed search: one sampler per thread, reseeded for each try). */
    public void reseed(long seed) throws ReflectiveOperationException {
        this.seed = seed;
        this.noiseConfig = null;
        if (CubePresets.current() == CubePresets.Preset.OCEAN) CubePresets.seed(seed);
        this.generator.getClass().getMethod("initProvider", long.class).invoke(this.generator, seed);
        Object source = this.generator.getBiomeSource();
        source.getClass().getMethod("initProvider", long.class).invoke(source, seed);
    }

    /** The land biome the climate gives a storage column, without working out the ground (quick, for a search). */
    public RegistryEntry<Biome> landClimate(int x, int z) {
        return this.generator.getBiomeSource().getBiome(x >> 2, this.seaLevel >> 2, z >> 2, this.noise);
    }

    /** The sea biome the climate gives a storage column, where it is sea. */
    @SuppressWarnings("unchecked")
    public RegistryEntry<Biome> seaClimate(int x, int z) {
        try {
            return (RegistryEntry<Biome>) this.oceanBiome.invoke(this.generator.getBiomeSource(), x >> 2, this.seaLevel >> 2, z >> 2);
        } catch (ReflectiveOperationException e) {
            return this.landClimate(x, z);
        }
    }

    /**
     * A sampler for the planet that {@code template} (the overworld generator of a world about to be made) would
     * make with this seed and size; null when it is not a Moderner Beta generator.
     */
    public static @Nullable PlanetSampler create(ChunkGenerator template, DynamicRegistryManager registries, long seed, int chunks) {
        return create(template, registries, seed, chunks, null, net.minecraft.world.HeightLimitView.create(CubeLayout.STORAGE_MIN_Y, 384));
    }

    /** As above; with {@code templates}, structures are built as the world will build them, so their counts are true. */
    public static @Nullable PlanetSampler create(ChunkGenerator template, DynamicRegistryManager registries, long seed, int chunks,
                                                 net.minecraft.structure.@Nullable StructureTemplateManager templates, net.minecraft.world.HeightLimitView heights) {
        try {
            // A copy, so the generator of the world itself is left alone.
            RegistryOps<NbtElement> ops = RegistryOps.of(NbtOps.INSTANCE, registries);
            DataResult<NbtElement> encoded = ChunkGenerator.CODEC.encodeStart(ops, template);
            NbtElement nbt = encoded.result().orElse(null);
            if (nbt == null) return null;
            ChunkGenerator copy = ChunkGenerator.CODEC.parse(ops, nbt).result().orElse(null);
            if (copy == null) return null;
            return new PlanetSampler(seed, new CubeLayout(chunks), registries, copy, templates, heights);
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

    /** True when a block lies on a face at least {@code margin} blocks from every edge. */
    public boolean fitsOnFace(int x, int z, int margin) {
        if (!this.layout.inRegion(x, z)) return false;
        int face = this.layout.faceIndexAt(x);
        int u = x - this.layout.offsetX(face);
        return Math.max(Math.abs(u), Math.abs(z)) <= this.layout.radius - margin;
    }

    /**
     * How far from every edge a structure's start must be for all of it to fit on its face (CubeStructureMixin):
     * its usual reach from its start, plus how far it goes below the ground (deep down a face's space is narrower).
     * Measured on beta worlds; a structure of another mod gets {@link #EDGE_MARGIN}.
     */
    /** Test aid: when 0 or more, every structure uses this margin. */
    private int marginOverride = -1;

    private int margin(RegistryKey<StructureSet> key) {
        return this.marginOverride >= 0 ? this.marginOverride : marginFor(key);
    }

    static int marginFor(RegistryKey<StructureSet> key) {
        return switch (key.getValue().toString()) {
            case "minecraft:villages" -> 105;            // reach ~95, down to ~y 51
            case "unbeta:haunted_villages" -> 105;
            case "unbeta:darkholds" -> 72;       // reach ~38, down to ~y 30
            case "unbeta:iceholds" -> 92;
            case "unbeta:skyholds" -> 114;       // reach ~112, in the sky
            case "minecraft:strongholds" -> 130;         // reach ~70, deep underground
            default -> EDGE_MARGIN;
        };
    }

    /** Burnholds: the strongholds that are volcanoes, counted apart from the stone ones. */
    public static final RegistryKey<StructureSet> BURNHOLDS = RegistryKey.of(RegistryKeys.STRUCTURE_SET,
            new net.minecraft.util.Identifier("unbeta", "burnholds"));

    private static boolean strongholds(RegistryKey<StructureSet> key) {
        return key.getValue().toString().equals("minecraft:strongholds");
    }

    /** Train stations: not a structure set (the rail network builds them), but listed and searched like one. */
    public static final RegistryKey<StructureSet> STATIONS = RegistryKey.of(RegistryKeys.STRUCTURE_SET,
            new net.minecraft.util.Identifier("unbeta", "train_stations"));

    /** Where the rail network will build its stations, face by face. */
    private List<ChunkPos> stations(BooleanSupplier cancelled) {
        List<ChunkPos> out = new ArrayList<>();
        net.unbeta.content.rails.RailPlan.Heights ground = (x, z) -> this.generator.getHeight(x, z, Heightmap.Type.OCEAN_FLOOR_WG, null, null);
        for (int face = 0; face < CubeLayout.FACES.length && !cancelled.getAsBoolean(); face++) {
            for (boolean deep : new boolean[] {false, true}) {
            var rails = new net.unbeta.content.rails.RailPlan.Net(this.seed, deep, this.layout, face, ground);
            for (var n : net.unbeta.content.rails.RailPlan.stations(rails, cancelled)) {
                ChunkPos p = new ChunkPos(n.x >> 4, n.z >> 4);
                if (!out.contains(p)) out.add(p);
                }
        }
        }
        // Worked out with the preview's ground: don't leave it for the world itself to reuse.
        net.unbeta.content.rails.RailPlan.clear();
        return out;
    }

    /**
     * One kind of structure (a structure set), and where on the planet it will likely stand. partial: only the middle of
     * each face was looked at (strongholds of the very biggest planets: there are thousands).
     */
    public record Found(RegistryKey<StructureSet> key, List<ChunkPos> places, boolean partial) {
        public Found(RegistryKey<StructureSet> key, List<ChunkPos> places) {
            this(key, places, false);
        }
    }

    /**
     * The structures of the planet: every structure set that builds anything (except mineshafts, which are
     * everywhere), with the places on the faces where one will likely stand. A place counts when it is clear of the
     * edges and its biome suits the structure. Stops early (returning what it has) when {@code cancelled} says so.
     */
    public Map<RegistryKey<StructureSet>, Found> structures(BooleanSupplier cancelled) {
        return this.structures(cancelled, key -> true);
    }

    /** As {@link #structures(BooleanSupplier)}, for only the structure sets {@code wanted} accepts. */
    public Map<RegistryKey<StructureSet>, Found> structures(BooleanSupplier cancelled, java.util.function.Predicate<RegistryKey<StructureSet>> wanted) {
        // Structures are laid out by the cube's own rules (its ground and edges), as in the world. (The biome map
        // leaves them out: they matter only right at the edges, and cost time.)
        CubeLayout before = Cube.layout();
        if (before == null) Cube.preview(this.layout);
        try {
            // Afresh: the ground worked out so far (for the biome map) was without the cube's rules.
            if (before == null) this.reseed(this.seed);
            return this.structuresAs(cancelled, wanted);
        } catch (ReflectiveOperationException e) {
            return Map.of();
        } finally {
            if (before == null) Cube.preview(null);
        }
    }

    private Map<RegistryKey<StructureSet>, Found> structuresAs(BooleanSupplier cancelled, java.util.function.Predicate<RegistryKey<StructureSet>> wanted) {
        Map<CubeHolds.Kind, StructureSet> kinds = new java.util.EnumMap<>(CubeHolds.Kind.class);
        for (var entry : this.registries.get(RegistryKeys.STRUCTURE_SET).streamEntries().toList()) {
            CubeHolds.Kind k = CubeHolds.kindOf(entry.value());
            if (k != null) kinds.putIfAbsent(k, entry.value());
        }
        // Tries spots as the world will (or, with no pieces to build with, by the usual size of things).
        CubeHolds.Tester tester = (kind, pos) -> {
            if (kind == CubeHolds.Kind.VILLAGE && HoldPlan.onSurfaceNear(this.seed, this.layout, pos)) return false;
            if (this.templates == null) return this.fitsOnFace(pos.getCenterX(), pos.getCenterZ(), kind.margin);
            StructureSet set = kinds.get(kind == CubeHolds.Kind.BURNHOLD ? CubeHolds.Kind.STRONGHOLD : kind);
            if (set == null) return false;
            return HoldPlan.trial(() -> kind == CubeHolds.Kind.BURNHOLD || kind == CubeHolds.Kind.STRONGHOLD ? HoldPlan.asKind(kind, () -> this.built(set, pos)) : this.built(set, pos));
        };
        CubeHolds.tester(tester);
        try {
            return this.structuresWith(cancelled, wanted, tester);
        } finally {
            CubeHolds.tester((CubeHolds.Tester) null);
        }
    }

    private Map<RegistryKey<StructureSet>, Found> structuresWith(BooleanSupplier cancelled, java.util.function.Predicate<RegistryKey<StructureSet>> wanted, CubeHolds.Tester tester) {
        List<HoldPlan.Place> plan = null;
        Map<RegistryKey<StructureSet>, Found> out = new LinkedHashMap<>();
        var sets = this.registries.get(RegistryKeys.STRUCTURE_SET);
        StructurePlacementCalculator calculator = null;
        for (var entry : sets.streamEntries().toList()) {
            if (cancelled.getAsBoolean()) break;
            StructureSet set = entry.value();
            RegistryKey<StructureSet> key = entry.registryKey();
            if (!wanted.test(key) && !(strongholds(key) && wanted.test(BURNHOLDS)) || !this.listed(set, key)) continue;
            List<ChunkPos> places = new ArrayList<>();
            CubeHolds.Kind hold = CubeHolds.kindOf(set);
            if (hold != null && hold.hold()) {
                if (plan == null) plan = HoldPlan.planet(this.seed, this.layout, tester, cancelled);
                List<ChunkPos> burning = new ArrayList<>();
                for (HoldPlan.Place p : plan) {
                    if (p.kind() == hold) places.add(p.pos());
                    else if (hold == CubeHolds.Kind.STRONGHOLD && p.kind() == CubeHolds.Kind.BURNHOLD) burning.add(p.pos());
                }
                if (strongholds(key)) {
                    if (wanted.test(BURNHOLDS)) out.put(BURNHOLDS, new Found(BURNHOLDS, burning, HoldPlan.partial(this.layout)));
                    if (!wanted.test(key)) continue;
                }
            } else if (hold != null) {
                // Villages stand spread over each face (CubeHolds), as in the world.
                Map<ChunkPos, Boolean> tried = new java.util.HashMap<>();
                java.util.function.Predicate<ChunkPos> builds = this.templates == null ? null
                        : p -> tried.computeIfAbsent(p, q -> tester.builds(CubeHolds.Kind.VILLAGE, q));
                for (ChunkPos p : CubeHolds.plan(hold, this.layout, this.seed, builds)) {
                    if (cancelled.getAsBoolean()) break;
                    boolean ok = builds != null ? builds.test(p) : this.fitsOnFace(p.getCenterX(), p.getCenterZ(), this.margin(key));
                    if (ok && !places.contains(p)) places.add(p);
                }
            } else if (set.placement() instanceof RandomSpreadStructurePlacement spread) {
                int spacing = spread.getSpacing();
                for (int face = 0; face < CubeLayout.FACES.length; face++) {
                    int x0 = this.layout.offsetX(face) - this.layout.radius, x1 = this.layout.offsetX(face) + this.layout.radius;
                    int cellX0 = Math.floorDiv(x0 >> 4, spacing), cellX1 = Math.floorDiv(x1 >> 4, spacing);
                    int cellZ0 = Math.floorDiv(-this.layout.radius >> 4, spacing), cellZ1 = Math.floorDiv(this.layout.radius >> 4, spacing);
                    for (int cx = cellX0; cx <= cellX1; cx++) {
                        for (int cz = cellZ0; cz <= cellZ1; cz++) {
                            ChunkPos start = spread.getStartChunk(this.seed, cx * spacing, cz * spacing);
                            // A cell of a wide spacing covers several faces' regions: count each place once.
                            if (!places.contains(start) && this.suits(set, key, start)) places.add(start);
                        }
                    }
                }
            } else if (set.placement() instanceof ConcentricRingsStructurePlacement rings) {
                if (calculator == null) {
                    // As the world makes it (the list of sets given this way, not another: the rings come out differently).
                    calculator = StructurePlacementCalculator.create(this.noiseConfig(), this.seed, this.generator.getBiomeSource(),
                            this.registries.getWrapperOrThrow(RegistryKeys.STRUCTURE_SET));
                }
                List<ChunkPos> all;
                // The world works these out as it opens, before it knows it is a cube: so without the cube's rules.
                CubeLayout rule = Cube.layout();
                Cube.preview(null);
                try {
                    all = calculator.getPlacementPositions(rings);
                } finally {
                    if (rule != null && rule == this.layout) Cube.preview(rule);
                }
                if (DEBUG && all != null) org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("planet debug: rings {}", all.subList(0, Math.min(6, all.size())));
                if (all != null) {
                    for (ChunkPos p : all) {
                        if (cancelled.getAsBoolean()) break;
                        if (this.templates != null ? this.fitsOnFace(p.getCenterX(), p.getCenterZ(), 0) && this.built(set, p)
                                : this.fitsOnFace(p.getCenterX(), p.getCenterZ(), this.margin(key))) places.add(p);
                    }
                }
            } else {
                continue;
            }
            out.put(key, new Found(key, places, hold != null && hold.hold() && HoldPlan.partial(this.layout)));
        }
        if (wanted.test(STATIONS) && !cancelled.getAsBoolean()) {
            try {
                out.put(STATIONS, new Found(STATIONS, this.stations(cancelled)));
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger("Unbeta Cube").warn("Planet preview: stations failed: {}", e.toString());
            }
        }
        return out;
    }

    /**
     * True for the structure sets the planet shows: those that build anything (except mineshafts, which are
     * everywhere) and can stand in this planet's biomes (Moderner Beta also has some for other kinds of world).
     */
    private boolean listed(StructureSet set, RegistryKey<StructureSet> key) {
        if (set.structures().isEmpty() || key.getValue().getPath().equals("mineshafts")) return false;
        if (!(set.placement() instanceof RandomSpreadStructurePlacement) && !(set.placement() instanceof ConcentricRingsStructurePlacement) && !(set.placement() instanceof CubeHoldPlacement)) return false;
        for (StructureSet.WeightedEntry e : set.structures()) {
            for (RegistryEntry<Biome> b : this.generator.getBiomeSource().getBiomes()) {
                if (e.structure().value().getValidBiomes().contains(b)) return true;
            }
        }
        return false;
    }

    /** The kinds of structure the planet shows, in the order {@link #structures} gives them. */
    public List<RegistryKey<StructureSet>> structureKinds() {
        List<RegistryKey<StructureSet>> out = new ArrayList<>();
        for (var entry : this.registries.get(RegistryKeys.STRUCTURE_SET).streamEntries().toList()) {
            if (!this.listed(entry.value(), entry.registryKey())) continue;
            out.add(entry.registryKey());
            if (strongholds(entry.registryKey())) out.add(BURNHOLDS);
        }
        out.add(STATIONS);
        return out;
    }

    private NoiseConfig noiseConfig() {
        // As the world makes it for a generator of its own kind (Moderner Beta's is not the game's noise generator).
        if (this.noiseConfig == null) this.noiseConfig = NoiseConfig.create(net.minecraft.world.gen.chunk.ChunkGeneratorSettings.createMissingSettings(),
                this.registries.getWrapperOrThrow(RegistryKeys.NOISE_PARAMETERS), this.seed);
        return this.noiseConfig;
    }

    /**
     * True when the world will build a structure of this set starting in this chunk, all of it on one face: the
     * structure is laid out as the world lays it out (its pieces, the ground and biomes under it), then checked to
     * fit. Like the world, it tries the set's structures in turn until one can stand there.
     */
    private boolean built(StructureSet set, ChunkPos start) {
        for (StructureSet.WeightedEntry e : set.structures()) {
            var structure = e.structure().value();
            try {
                net.minecraft.structure.StructureStart st = structure.createStructureStart(this.registries, this.generator,
                        this.generator.getBiomeSource(), this.noiseConfig(), this.templates, this.seed, start, 0, this.heights,
                        b -> structure.getValidBiomes().contains(b));
                if (DEBUG) org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("planet debug: {} at {} children {} box {} fits {}",
                        e.structure().getKey().map(k -> k.getValue().toString()).orElse("?"), start, st.hasChildren(),
                        st.hasChildren() ? st.getBoundingBox() : null, st.hasChildren() && this.layout.structureFits(st));
                if (st.hasChildren()) return this.layout.structureFits(st);
            } catch (Throwable t) {
                // A structure that can't be laid out here (say, a piece missing): not built.
            }
        }
        return false;
    }

    private boolean suits(StructureSet set, RegistryKey<StructureSet> key, ChunkPos start) {
        int x = start.getCenterX(), z = start.getCenterZ();
        if (this.templates != null) return this.fitsOnFace(x, z, 0) && this.built(set, start);
        if (!this.fitsOnFace(x, z, this.margin(key))) return false;
        // Unbeta's own strongholds keep away from spawn (the middle of the top face).

        RegistryEntry<Biome> biome = this.biomeAt(x, z);
        for (StructureSet.WeightedEntry e : set.structures()) {
            if (e.structure().value().getValidBiomes().contains(biome)) return true;
        }
        return false;
    }

    /** Test aid: per face, how much is sea, the sea floor's usual and lowest height, and the commonest biomes. */
    String survey() {
        StringBuilder out = new StringBuilder("\n  seed " + this.seed);
        for (int face = 0; face < 6; face++) {
            int sea = 0, n = 0, low = 999;
            long sum = 0;
            Map<String, Integer> biomes = new java.util.TreeMap<>();
            for (int u = -this.layout.radius + 40; u < this.layout.radius; u += 90) {
                for (int v = -this.layout.radius + 40; v < this.layout.radius; v += 90) {
                    int h = this.generator.getHeight(this.layout.offsetX(face) + u, v, Heightmap.Type.OCEAN_FLOOR_WG, null, null);
                    n++;
                    if (h < this.seaLevel) {
                        sea++;
                        sum += h;
                        low = Math.min(low, h);
                    }
                    biomes.merge(this.biomeOnFace(face, u, v).getKey().map(k -> k.getValue().getPath()).orElse("?"), 1, Integer::sum);
                }
            }
            out.append("\n    ").append(CubeLayout.FACE_KEYS[face]).append(": sea ").append(100 * sea / n).append("%, floor ").append(sea == 0 ? 0 : sum / sea)
                    .append(" lowest ").append(low).append(" ").append(biomes);
        }
        return out.toString();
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
        for (int face = 0; face < 6; face++) {
            java.util.Map<String, Integer> count = new java.util.TreeMap<>();
            for (int i = 0; i < 12; i++) for (int j = 0; j < 12; j++) {
                int u = (int) (-l.radius + (i + 0.5) * 2 * l.radius / 12), v = (int) (-l.radius + (j + 0.5) * 2 * l.radius / 12);
                count.merge(s.biomeOnFace(face, u, v).getKey().map(k -> k.getValue().getPath()).orElse("?"), 1, Integer::sum);
            }
            log.info("preview test: face {} {}", CubeLayout.FACE_KEYS[face], count);
        }
        long t1 = System.currentTimeMillis();
        s.marginOverride = 0;
        Map<RegistryKey<StructureSet>, Found> candidates = s.structures(() -> false);
        PlanetSampler real = create(world.getChunkManager().getChunkGenerator(), world.getRegistryManager(), world.getSeed(), l.diameterChunks,
                world.getStructureTemplateManager(), world);
        long t2 = System.currentTimeMillis();
        Map<RegistryKey<StructureSet>, Found> said = real.structures(() -> false);
        log.info("preview test: real structure check took {} ms", System.currentTimeMillis() - t2);
        for (Found f : said.values()) {
            int ok = 0;
            for (ChunkPos p : f.places()) {
                if (!world.getChunk(p.x, p.z, net.minecraft.world.chunk.ChunkStatus.STRUCTURE_STARTS).getStructureStarts().isEmpty()) ok++;
            }
            StringBuilder faces = new StringBuilder();
            for (ChunkPos p : f.places()) faces.append(l.faceIndexAt(p.getCenterX()));
            log.info("preview test: {} predicted {}, of them built {}, on faces {}", f.key().getValue(), f.places().size(), ok, faces);
        }
        for (Found f : candidates.values()) {
            int hit = 0, falseYes = 0, falseNo = 0, no = 0;
            List<ChunkPos> yes = said.containsKey(f.key()) ? said.get(f.key()).places() : List.of();
            for (ChunkPos p : f.places()) {
                var chunk = world.getChunk(p.x, p.z, net.minecraft.world.chunk.ChunkStatus.STRUCTURE_STARTS);
                boolean built = !chunk.getStructureStarts().isEmpty();
                boolean predicted = yes.contains(p);
                if (built && predicted) hit++;
                else if (predicted) falseYes++;
                else if (built) falseNo++;
                else no++;
            }
            log.info("preview test: {} candidates {}: right yes {}, right no {}, said yes but not built {}, said no but built {}",
                    f.key().getValue(), f.places().size(), hit, no, falseYes, falseNo);
        }
        log.info("preview test: structures in {} ms", System.currentTimeMillis() - t1);
    }

    /** Test aid: how far each structure reaches from its start chunk, on a flat world (-Dunbeta.planet.measure). */
    public static void measure(net.minecraft.server.world.ServerWorld world) {
        var log = org.slf4j.LoggerFactory.getLogger("Unbeta Cube");
        var sets = world.getRegistryManager().get(RegistryKeys.STRUCTURE_SET);
        for (var entry : sets.streamEntries().toList()) {
            StructureSet set = entry.value();
            if (set.structures().isEmpty() || !(set.placement() instanceof RandomSpreadStructurePlacement spread)) continue;
            String name = entry.registryKey().getValue().toString();
            if (name.contains("mineshaft") || name.contains("indev")) continue;
            int range = spread.getSpacing() > 100 ? 2 : 5;
            List<int[]> found = new ArrayList<>();
            long t0 = System.currentTimeMillis();
            for (int cx = -range; cx <= range; cx++) {
                for (int cz = -range; cz <= range; cz++) {
                    ChunkPos p = spread.getStartChunk(world.getSeed(), cx * spread.getSpacing(), cz * spread.getSpacing());
                    var chunk = world.getChunk(p.x, p.z, net.minecraft.world.chunk.ChunkStatus.STRUCTURE_STARTS);
                    for (var start : chunk.getStructureStarts().values()) {
                        if (!start.hasChildren()) continue;
                        var box = start.getBoundingBox();
                        int mx = p.getCenterX(), mz = p.getCenterZ();
                        int reach = Math.max(Math.max(Math.abs(box.getMinX() - mx), Math.abs(box.getMaxX() - mx)), Math.max(Math.abs(box.getMinZ() - mz), Math.abs(box.getMaxZ() - mz)));
                        found.add(new int[] {reach, box.getMinY(), box.getMaxY()});
                    }
                }
            }
            found.sort((a, b) -> a[0] - b[0]);
            int minY = found.stream().mapToInt(a -> a[1]).min().orElse(0);
            StringBuilder sb = new StringBuilder();
            for (int[] a : found) sb.append(" ").append(a[0]).append("/").append(a[1]);
            log.info("structure measure: {} n{} minY {} ms {} reach/minY:{}", name, found.size(), minY, System.currentTimeMillis() - t0, sb);
        }
    }
}
