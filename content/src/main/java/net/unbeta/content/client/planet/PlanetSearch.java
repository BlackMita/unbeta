package net.unbeta.content.client.planet;

import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.StructureSet;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.PlanetSampler;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The seed finder of Customize Planet: tries random seeds on background threads until one has every ticked biome
 * and structure. Each seed gets a quick look first (the climate on a coarse grid, which shows most of what a seed
 * has in a few milliseconds); only a seed that passes is looked at properly (the ground too, so sea where the land
 * is low, and where structures really fit). Counts how often each ticked thing turns up, so the screen can show how
 * rare it is.
 */
final class PlanetSearch {

    /** Seeds are picked below this, so they stay short enough to read and share. */
    private static final long SEED_BOUND = 10_000_000_000L;
    /** Grid of the quick look, per face edge. */
    private static final int QUICK_CELLS = 12;

    final Set<RegistryEntry<Biome>> biomes;
    final Set<RegistryKey<StructureSet>> structures;
    /** Marked with a cross: the seed must NOT have these. */
    final Set<RegistryEntry<Biome>> noBiomes;
    final Set<RegistryKey<StructureSet>> noStructures;
    final AtomicLong tried = new AtomicLong();
    /** Per ticked biome or structure: the seeds tried that had it. */
    final Map<Object, AtomicLong> hits = new ConcurrentHashMap<>();
    volatile boolean stopped;
    volatile long found = Long.MIN_VALUE;
    volatile boolean failed;
    private final AtomicInteger running = new AtomicInteger();

    PlanetSearch(Set<RegistryEntry<Biome>> biomes, Set<RegistryKey<StructureSet>> structures,
                 Set<RegistryEntry<Biome>> noBiomes, Set<RegistryKey<StructureSet>> noStructures) {
        this.biomes = Set.copyOf(biomes);
        this.structures = Set.copyOf(structures);
        this.noBiomes = Set.copyOf(noBiomes);
        this.noStructures = Set.copyOf(noStructures);
        for (Object o : this.biomes) this.hits.put(o, new AtomicLong());
        for (Object o : this.structures) this.hits.put(o, new AtomicLong());
        for (Object o : this.noBiomes) this.hits.put(o, new AtomicLong());
        for (Object o : this.noStructures) this.hits.put(o, new AtomicLong());
    }

    boolean running() {
        return this.running.get() > 0 && !this.stopped;
    }

    boolean foundOne() {
        return this.found != Long.MIN_VALUE;
    }

    void start(ChunkGenerator template, DynamicRegistryManager registries, net.minecraft.structure.@org.jetbrains.annotations.Nullable StructureTemplateManager templates,
               net.minecraft.world.HeightLimitView heights, net.unbeta.content.cube.CubePresets.Preset preset, int chunks, ExecutorService pool, int threads) {
        this.running.set(threads);
        for (int t = 0; t < threads; t++) {
            pool.execute(() -> {
                net.unbeta.content.cube.CubePresets.preview(new CubeLayout(chunks), preset);
                try {
                    PlanetSampler sampler = PlanetSampler.create(template, registries, 0L, chunks, templates, heights);
                    if (sampler == null) {
                        this.failed = true;
                        return;
                    }
                    while (!this.stopped) {
                        long seed = ThreadLocalRandom.current().nextLong(1, SEED_BOUND);
                        sampler.reseed(seed);
                        if (this.test(sampler) && !this.stopped) {
                            this.found = seed;
                            this.stopped = true;
                        }
                    }
                } catch (Throwable e) {
                    org.slf4j.LoggerFactory.getLogger("Unbeta Cube").warn("Planet search stopped: {}", e.toString());
                    this.failed = true;
                } finally {
                    net.unbeta.content.cube.CubePresets.preview(null, null);
                    this.running.decrementAndGet();
                }
            });
        }
    }

    /** True when the sampler's seed has everything ticked. */
    private boolean test(PlanetSampler sampler) {
        CubeLayout layout = sampler.layout;
        // The quick look: what the climate gives, as land and as sea, over a coarse grid.
        Set<RegistryEntry<Biome>> seen = new HashSet<>();
        // What the land surely has (the sea climates above are only where the ground is low, so only "maybe").
        Set<RegistryEntry<Biome>> land = new HashSet<>();
        double step = 2.0 * layout.radius / QUICK_CELLS;
        for (int f = 0; f < CubeLayout.FACES.length && !this.stopped; f++) {
            for (int i = 0; i < QUICK_CELLS; i++) {
                for (int j = 0; j < QUICK_CELLS; j++) {
                    int x = layout.offsetX(f) + (int) Math.floor(-layout.radius + (i + 0.5) * step);
                    int z = (int) Math.floor(-layout.radius + (j + 0.5) * step);
                    RegistryEntry<Biome> l = sampler.landClimate(x, z);
                    seen.add(l);
                    land.add(l);
                    seen.add(sampler.seaClimate(x, z));
                }
            }
        }
        this.tried.incrementAndGet();
        boolean all = true;
        for (RegistryEntry<Biome> b : this.biomes) {
            if (seen.contains(b)) this.hits.get(b).incrementAndGet();
            else all = false;
        }
        for (RegistryEntry<Biome> b : this.noBiomes) {
            // A crossed-out biome the land climate already shows: this seed has it (a rough look; confirmed below).
            if (land.contains(b)) {
                this.hits.get(b).incrementAndGet();
                all = false;
            }
        }
        // Structures (only the marked ones), with the real ground where they would stand.
        if ((!this.structures.isEmpty() || !this.noStructures.isEmpty()) && all) {
            Map<RegistryKey<StructureSet>, PlanetSampler.Found> got = sampler.structures(() -> this.stopped,
                    k -> this.structures.contains(k) || this.noStructures.contains(k));
            for (RegistryKey<StructureSet> k : this.structures) {
                PlanetSampler.Found f = got.get(k);
                if (f != null && !f.places().isEmpty()) this.hits.get(k).incrementAndGet();
                else all = false;
            }
            for (RegistryKey<StructureSet> k : this.noStructures) {
                PlanetSampler.Found f = got.get(k);
                if (f != null && !f.places().isEmpty()) {
                    this.hits.get(k).incrementAndGet();
                    all = false;
                }
            }
        }
        if (!all || this.stopped) return false;
        return (this.biomes.isEmpty() && this.noBiomes.isEmpty()) || this.fullBiomes(sampler);
    }

    /**
     * The proper look at the biomes: the ground too (sea where it is low). True when every ticked biome is found and
     * no crossed-out one (with none crossed out, it stops as soon as the ticked ones are all found).
     */
    private boolean fullBiomes(PlanetSampler sampler) {
        CubeLayout layout = sampler.layout;
        Set<RegistryEntry<Biome>> missing = new HashSet<>(this.biomes);
        // The same spots the preview maps, so what this finds the preview shows (it stops once all are found).
        int cells = PlanetMap.cellsFor(layout.diameterChunks);
        double step = 2.0 * layout.radius / cells;
        for (int f = 0; f < CubeLayout.FACES.length; f++) {
            for (int i = 0; i < cells; i++) {
                for (int j = 0; j < cells; j++) {
                    if (this.stopped) return false;
                    RegistryEntry<Biome> b = sampler.biomeOnFace(f, (int) Math.floor(-layout.radius + (i + 0.5) * step), (int) Math.floor(-layout.radius + (j + 0.5) * step));
                    if (this.noBiomes.contains(b)) return false;
                    missing.remove(b);
                    if (missing.isEmpty() && this.noBiomes.isEmpty()) return true;
                }
            }
        }
        return missing.isEmpty();
    }

    /** How many in a hundred tried seeds had this ticked thing, or -1 before there are enough tries to say. */
    int percent(Object ticked) {
        long n = this.tried.get();
        AtomicLong h = this.hits.get(ticked);
        if (h == null || n < 20) return -1;
        return (int) Math.round(100.0 * h.get() / n);
    }
}
