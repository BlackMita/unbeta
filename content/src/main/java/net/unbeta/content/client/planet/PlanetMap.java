package net.unbeta.content.client.planet;

import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.StructureSet;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.PlanetSampler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The biomes of one seed's planet, worked out cell by cell on background threads for the Customize Planet screen:
 * first a coarse grid over every face, then finer, so the whole planet shows at once and sharpens. Then its
 * structures. The screen reads it while it fills.
 */
final class PlanetMap {

    /** Cells along each face edge (fewer on a small planet: about one per 8 blocks). */
    static int cellsFor(int chunks) {
        return Math.max(16, Math.min(64, chunks * 2));
    }

    final long seed;
    final int chunks;
    final int cells;
    final CubeLayout layout;
    /** Per face, per cell (row-major, i along u, j along v): the index in {@link #palette}, or -1 not yet known. */
    final int[][] biome;
    /** Every biome the planet can have, in its generator's order (more are added if the generator makes others). */
    final List<RegistryEntry<Biome>> palette = new ArrayList<>();
    /** Per palette index: true once some cell has that biome. */
    volatile boolean[] present = new boolean[0];
    volatile @Nullable Map<RegistryKey<StructureSet>, PlanetSampler.Found> structures;
    /** The kinds of structure listed, known at once (their counts come later, in {@link #structures}). */
    volatile List<RegistryKey<StructureSet>> structureKinds = List.of();
    volatile boolean failed;
    volatile boolean cancelled;
    private final AtomicInteger next = new AtomicInteger();
    final AtomicInteger done = new AtomicInteger();
    private final AtomicInteger workers = new AtomicInteger();
    private final int[] order;

    PlanetMap(long seed, int chunks) {
        this.seed = seed;
        this.chunks = chunks;
        this.cells = cellsFor(chunks);
        this.layout = new CubeLayout(chunks);
        this.biome = new int[CubeLayout.FACES.length][this.cells * this.cells];
        for (int[] f : this.biome) Arrays.fill(f, -1);
        // Coarse to fine: every 8th cell, then every 4th, 2nd, and the rest.
        List<Integer> list = new ArrayList<>();
        boolean[][] taken = new boolean[CubeLayout.FACES.length][this.cells * this.cells];
        for (int step = 8; step >= 1; step /= 2) {
            for (int f = 0; f < CubeLayout.FACES.length; f++) {
                for (int i = 0; i < this.cells; i += step) {
                    for (int j = 0; j < this.cells; j += step) {
                        int c = i * this.cells + j;
                        if (taken[f][c]) continue;
                        taken[f][c] = true;
                        list.add(f * this.cells * this.cells + c);
                    }
                }
            }
        }
        this.order = list.stream().mapToInt(Integer::intValue).toArray();
    }

    int total() {
        return this.order.length;
    }

    /** Starts the work: {@code threads} workers share the cells, and the last one to finish finds the structures. */
    void start(ChunkGenerator template, DynamicRegistryManager registries, net.minecraft.structure.@Nullable StructureTemplateManager templates,
               net.minecraft.world.HeightLimitView heights, net.unbeta.content.cube.CubePresets.Preset preset, ExecutorService pool, int threads) {
        this.preset = preset;
        pool.execute(() -> {
            PlanetSampler sampler = PlanetSampler.create(template, registries, this.seed, this.chunks, templates, heights);
            if (sampler == null) {
                this.failed = true;
                return;
            }
            this.structureKinds = sampler.structureKinds();
            synchronized (this.palette) {
                this.palette.addAll(sampler.allBiomes());
                this.present = new boolean[this.palette.size()];
            }
            this.workers.set(threads);
            for (int t = 0; t < threads; t++) pool.execute(() -> this.work(sampler));
        });
    }

    /** The planet type (its climates are worked out on the threads doing the work). */
    private net.unbeta.content.cube.CubePresets.Preset preset = net.unbeta.content.cube.CubePresets.Preset.NORMAL;

    private void work(PlanetSampler sampler) {
        net.unbeta.content.cube.CubePresets.preview(this.layout, this.preset);
        try {
            this.workAs(sampler);
        } finally {
            net.unbeta.content.cube.CubePresets.preview(null, null);
        }
    }

    private void workAs(PlanetSampler sampler) {
        int per = this.cells * this.cells;
        double size = 2.0 * this.layout.radius / this.cells;
        try {
            while (!this.cancelled) {
                int n = this.next.getAndIncrement();
                if (n >= this.order.length) break;
                int packed = this.order[n];
                int f = packed / per, c = packed % per;
                int i = c / this.cells, j = c % this.cells;
                int u = (int) Math.floor(-this.layout.radius + (i + 0.5) * size);
                int v = (int) Math.floor(-this.layout.radius + (j + 0.5) * size);
                this.biome[f][c] = this.indexOf(sampler.biomeOnFace(f, u, v));
                this.done.incrementAndGet();
            }
        } catch (Throwable t) {
            org.slf4j.LoggerFactory.getLogger("Unbeta Cube").warn("Planet preview stopped: {}", t.toString());
            this.failed = true;
        }
        if (this.workers.decrementAndGet() == 0 && !this.cancelled && !this.failed) {
            try {
                this.structures = sampler.structures(() -> this.cancelled);
            } catch (Throwable t) {
                org.slf4j.LoggerFactory.getLogger("Unbeta Cube").warn("Planet preview: structures failed: {}", t.toString());
                this.structures = Map.of();
            }
        }
    }

    private int indexOf(RegistryEntry<Biome> biome) {
        synchronized (this.palette) {
            int i = this.palette.indexOf(biome);
            if (i < 0) {
                this.palette.add(biome);
                i = this.palette.size() - 1;
                this.present = Arrays.copyOf(this.present, this.palette.size());
            }
            if (!this.present[i]) {
                boolean[] p = this.present.clone();
                p[i] = true;
                this.present = p;
            }
            return i;
        }
    }

    /** The biome index shown at a cell: its own, or while that is not known yet, the nearest coarser cell's. */
    int shown(int face, int i, int j) {
        int[] f = this.biome[face];
        int b = f[i * this.cells + j];
        for (int step = 2; b < 0 && step <= 8; step *= 2) {
            b = f[(i - i % step) * this.cells + (j - j % step)];
        }
        return b;
    }

    boolean biomesDone() {
        return this.done.get() >= this.order.length;
    }
}
