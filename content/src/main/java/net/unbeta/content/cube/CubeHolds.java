package net.unbeta.content.cube;

import net.minecraft.util.math.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Where villages stand on a cube planet: planned for the whole planet by its size, not by the grid made for flat
 * worlds. (Strongholds of every kind: {@link HoldPlan}.) They are spread over all six faces: about three on a Small
 * planet, never fewer than two wherever one fits.
 *
 * <p>Each one tries a few spots in its part of its face and stands at the first where it can (right biome and
 * ground, all of it on the face, off any darkhold or volcano). When there are too few, spare spots are tried over every
 * face. Trying a spot means laying the village out, so the plan is kept once worked out.
 */
public final class CubeHolds {

    private CubeHolds() {}

    /** Face area of a Small planet (32 chunks across), the size the counts are set for. */
    private static final double SMALL_FACE = 512.0 * 512.0;

    public enum Kind {
        STRONGHOLD("stronghold", 0, 130, 0, 0),
        BURNHOLD("burnhold", 0, 130, 0, 0),
        DARKHOLD("darkhold", 0, 72, 0, 0),
        SKYHOLD("skyhold", 0, 114, 0, 0),
        ICEHOLD("icehold", 0, 92, 0, 0),
        HAUNTED("haunted_village", 0, 105, 0, 0),
        /** About 3 on a Small planet (half a face each), at least 2. */
        VILLAGE("village", 0.5, 105, 0x3A1F99, 2);

        public final String id;
        /** How many a face has on a Small planet, on average (holds: one for the planet). */
        final double perSmallFace;
        /** Blocks from every edge a spot keeps, for the structure to fit on its face. */
        final int margin;
        final int salt;
        /** The fewest the planet has, wherever one can fit. */
        final int least;

        Kind(String id, double perSmallFace, int margin, int salt, int least) {
            this.id = id;
            this.perSmallFace = perSmallFace;
            this.margin = margin;
            this.salt = salt;
            this.least = least;
        }

        /** Far overhead, on an island of its own. */
        public boolean sky() {
            return this == SKYHOLD || this == ICEHOLD;
        }

        public boolean hold() {
            return this != VILLAGE;
        }

        public static @Nullable Kind byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return k;
            return null;
        }
    }

    /** The salt of the game's own village placement: villages are found by it (core keeps it in its data). */
    public static final int VILLAGE_SALT = 10387312;

    /** Blocks of room a face needs, past the margin, for a kind to be placed on it at all. */
    private static final int MIN_ROOM = 32;
    /** Spots tried for each structure before giving it up (the first where it can stand is used). */
    private static final int TRIES = 6;
    /** Spare spots tried on a face when a kind has too few. */
    private static final int SPARES = 24;

    /** True when a kind can fit on a face of this planet. */
    public static boolean fits(Kind kind, CubeLayout layout) {
        return layout.radius - kind.margin >= MIN_ROOM;
    }

    private static ChunkPos chunkAt(CubeLayout layout, int face, double u, double v) {
        int x = layout.offsetX(face) + (int) Math.floor(u), z = (int) Math.floor(v);
        return new ChunkPos(x >> 4, z >> 4);
    }

    /** The spots of a kind: for each structure, the spots to try in turn; then the spares, in order. Fixed by the seed. */
    private record Spots(List<List<ChunkPos>> each, List<ChunkPos> spares) {
        boolean has(ChunkPos p) {
            for (List<ChunkPos> h : this.each) if (h.contains(p)) return true;
            return this.spares.contains(p);
        }
    }

    private static final Map<String, Spots> SPOTS = new ConcurrentHashMap<>();

    private static Spots spots(Kind kind, CubeLayout layout, long seed) {
        String key = kind.id + "/" + seed + "/" + layout.diameterChunks + "/" + CubePresets.current().ordinal();
        Spots known = SPOTS.get(key);
        if (known != null) return known;
        List<List<ChunkPos>> each = new ArrayList<>();
        List<ChunkPos> spares = new ArrayList<>();
        if (fits(kind, layout)) {
            Random random = new Random(seed * 341873128712L + (long) kind.salt * 132897987541L + layout.diameterChunks);
            int r = layout.radius;
            int half = Math.max(8, r - kind.margin);
            double perFace = kind.perSmallFace * (2.0 * r) * (2.0 * r) / SMALL_FACE;
            List<Integer> faces = new ArrayList<>();
            List<Integer> spareFaces = new ArrayList<>();
            for (int f = 0; f < CubeLayout.FACES.length; f++) {
                faces.add(f);
                spareFaces.add(f);
            }
            for (int face : faces) {
                int count = (int) Math.floor(perFace);
                if (random.nextDouble() < perFace - count) count++;
                if (count == 0) continue;
                // A jittered grid over the face, so structures of a kind keep apart: each tries spots in its own cell.
                int g = (int) Math.ceil(Math.sqrt(count));
                List<Integer> cells = new ArrayList<>();
                for (int i = 0; i < g * g; i++) cells.add(i);
                Collections.shuffle(cells, random);
                double cell = 2.0 * half / g;
                for (int i = 0; i < count; i++) {
                    int c = cells.get(i % cells.size());
                    List<ChunkPos> tries = new ArrayList<>();
                    for (int t = 0; t < TRIES; t++) {
                        ChunkPos p = chunkAt(layout, face, -half + (c % g + random.nextDouble()) * cell, -half + (c / g + random.nextDouble()) * cell);
                        if (!tries.contains(p)) tries.add(p);
                    }
                    each.add(tries);
                }
            }
            // Spares, face after face (villages: taking turns between faces, so they spread).
            for (int i = 0; i < SPARES; i++) {
                for (int face : spareFaces) spares.add(chunkAt(layout, face, -half + random.nextDouble() * 2 * half, -half + random.nextDouble() * 2 * half));
            }
        }
        Spots spots = new Spots(each, spares);
        if (SPOTS.size() > 500) SPOTS.clear();   // (a seed search goes through thousands)
        SPOTS.putIfAbsent(key, spots);
        return spots;
    }

    private static final Map<String, List<ChunkPos>> PLAN = new ConcurrentHashMap<>();

    /**
     * The start chunks of a kind on the planet: for each structure, the first of its spots where it can stand
     * ({@code builds} tries a spot by laying the structure out); then, while the planet has fewer than the kind's
     * least, spare spots where one can. Without {@code builds} (nothing to try spots with), the plan worked out
     * before if there is one, else each structure's first spot.
     */
    public static List<ChunkPos> plan(Kind kind, CubeLayout layout, long seed, @Nullable Predicate<ChunkPos> builds) {
        String key = kind.id + "/" + seed + "/" + layout.diameterChunks + "/" + CubePresets.current().ordinal();
        List<ChunkPos> known = PLAN.get(key);
        if (known != null) return known;
        Spots spots = spots(kind, layout, seed);
        List<ChunkPos> mine = new ArrayList<>();
        if (builds == null) {
            for (List<ChunkPos> h : spots.each) mine.add(h.get(0));
            return mine;
        }
        for (int i = 0; i < spots.each.size(); i++) {
            ChunkPos p = resolve(kind, layout, seed, i, spots.each.get(i), builds);
            if (p != null) mine.add(p);
        }
        for (ChunkPos p : spots.spares) {
            if (mine.size() >= kind.least) break;
            if (!mine.contains(p) && builds.test(p)) mine.add(p);
        }
        List<ChunkPos> done = List.copyOf(mine);
        if (PLAN.size() > 500) PLAN.clear();
        PLAN.put(key, done);
        return done;
    }

    /** For each structure of a kind, the spot it stands at (null: none of its spots works), once worked out. */
    private static final Map<String, java.util.Optional<ChunkPos>> EACH = new ConcurrentHashMap<>();

    private static @Nullable ChunkPos resolve(Kind kind, CubeLayout layout, long seed, int index, List<ChunkPos> tries, Predicate<ChunkPos> builds) {
        String key = kind.id + "/" + seed + "/" + layout.diameterChunks + "/" + CubePresets.current().ordinal() + "/" + index;
        java.util.Optional<ChunkPos> known = EACH.get(key);
        if (known == null) {
            ChunkPos found = null;
            for (ChunkPos p : tries) {
                if (builds.test(p)) {
                    found = p;
                    break;
                }
            }
            known = java.util.Optional.ofNullable(found);
            if (EACH.size() > 20000) EACH.clear();
            EACH.put(key, known);
        }
        return known.orElse(null);
    }

    /**
     * The nearest structure of a kind to a storage column, over the planet's surface (for /locate and the Eye of
     * Ender): its structures are tried nearest first, so on a big planet only those around are laid out, not all.
     * Null when the planet has none.
     */
    public static @Nullable ChunkPos nearest(Kind kind, CubeLayout layout, long seed, int x, int z, Predicate<ChunkPos> builds) {
        Spots spots = spots(kind, layout, seed);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < spots.each.size(); i++) order.add(i);
        java.util.function.ToDoubleFunction<ChunkPos> far = p -> layout.surfaceDistance(x, z, p.getCenterX(), p.getCenterZ());
        order.sort(java.util.Comparator.comparingDouble(i -> far.applyAsDouble(spots.each.get(i).get(0))));
        // A structure stands within its own part of its face: about this far from its first spot at most.
        double slack = 2.0 * layout.radius / Math.max(1, Math.sqrt(spots.each.size() / 6.0));
        ChunkPos best = null;
        double bestFar = Double.POSITIVE_INFINITY;
        for (int i : order) {
            if (far.applyAsDouble(spots.each.get(i).get(0)) - slack > bestFar) break;
            ChunkPos p = resolve(kind, layout, seed, i, spots.each.get(i), builds);
            if (p != null && far.applyAsDouble(p) < bestFar) {
                best = p;
                bestFar = far.applyAsDouble(p);
            }
        }
        if (best != null) return best;
        // None of them could stand anywhere: the spare spots, as the world would use them.
        for (ChunkPos p : plan(kind, layout, seed, builds)) {
            if (far.applyAsDouble(p) < bestFar) {
                best = p;
                bestFar = far.applyAsDouble(p);
            }
        }
        return best;
    }

    /**
     * A tester laying structures out as the world does (with the world's own generator, pieces and ground), for the
     * structure set(s) of a kind.
     */
    public static Tester testerFor(net.minecraft.registry.DynamicRegistryManager registries, net.minecraft.world.gen.chunk.ChunkGenerator generator,
                                   net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator calculator,
                                   net.minecraft.structure.StructureTemplateManager templates, net.minecraft.world.HeightLimitView heights) {
        return new Tester() {
            @Override
            public boolean builds(Kind kind, ChunkPos pos) {
                return HoldPlan.trial(() -> this.tries(kind, pos));
            }

            private boolean tries(Kind kind, ChunkPos pos) {
                if (kind == Kind.STRONGHOLD || kind == Kind.BURNHOLD) return HoldPlan.asKind(kind, () -> this.laysOut(Kind.STRONGHOLD, pos));
                if (kind == Kind.VILLAGE) {
                    CubeLayout layout = Cube.layout();
                    if (layout != null && HoldPlan.onSurfaceNear(calculator.getStructureSeed(), layout, pos)) return false;
                }
                return this.laysOut(kind, pos);
            }

            private boolean laysOut(Kind kind, ChunkPos pos) {
                for (var entry : calculator.getStructureSets()) {
                    net.minecraft.structure.StructureSet set = entry.value();
                    if (kindOf(set) != kind) continue;
                    for (net.minecraft.structure.StructureSet.WeightedEntry e : set.structures()) {
                        var structure = e.structure().value();
                        try {
                            net.minecraft.structure.StructureStart start = structure.createStructureStart(registries, generator, generator.getBiomeSource(),
                                    calculator.getNoiseConfig(), templates, calculator.getStructureSeed(), pos, 0, heights,
                                    b -> structure.getValidBiomes().contains(b));
                            if (start.hasChildren()) return true;
                        } catch (Throwable t) {
                            // Can't be laid out there.
                        }
                    }
                }
                return false;
            }

            @Override
            public boolean byVillage(ChunkPos pos) {
                for (var entry : calculator.getStructureSets()) {
                    if (kindOf(entry.value()) != Kind.VILLAGE
                            || !(entry.value().placement() instanceof net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement spread)) continue;
                    for (int i = -1; i <= 1; i++) {
                        for (int j = -1; j <= 1; j++) {
                            ChunkPos v = spread.getStartChunk(calculator.getStructureSeed(), pos.x + i * spread.getSpacing(), pos.z + j * spread.getSpacing());
                            if (Math.max(Math.abs(v.x - pos.x), Math.abs(v.z - pos.z)) <= 8) return true;
                        }
                    }
                }
                return false;
            }
        };
    }

    /** The kind a structure set is placed as on a cube planet, or null for a set placed the game's own way. */
    public static @Nullable Kind kindOf(net.minecraft.structure.StructureSet set) {
        var placement = set.placement();
        if (placement instanceof CubeHoldPlacement hp) return hp.kind;
        if (placement instanceof net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement
                && ((net.unbeta.content.mixin.StructurePlacementSaltAccess) placement).unbeta$salt() == VILLAGE_SALT) return Kind.VILLAGE;
        return null;
    }

    /** True when a structure of this kind starts in this chunk. */
    public static boolean isStart(Kind kind, CubeLayout layout, long seed, int chunkX, int chunkZ, @Nullable Predicate<ChunkPos> builds) {
        int x = (chunkX << 4) + 8, z = (chunkZ << 4) + 8;
        if (!layout.inRegion(x, z)) return false;
        ChunkPos pos = new ChunkPos(chunkX, chunkZ);
        // Most chunks are no spot at all: answer those without trying any.
        if (!spots(kind, layout, seed).has(pos)) return false;
        return plan(kind, layout, seed, builds).contains(pos);
    }

    // ------------------------------------------------------------------ trying a spot while the world makes structures

    /** What laying out a structure needs, while the world makes the structures of a chunk (set by CubeHoldContextMixin). */
    public interface Tester {
        boolean builds(Kind kind, ChunkPos pos);

        /** Flat worlds: a village may stand right there. */
        default boolean byVillage(ChunkPos pos) {
            return false;
        }
    }

    static @Nullable Tester currentTester() {
        return TESTER.get();
    }

    private static final ThreadLocal<Tester> TESTER = new ThreadLocal<>();

    public static void tester(@Nullable Tester t) {
        if (t == null) TESTER.remove();
        else TESTER.set(t);
    }

    public static @Nullable Predicate<ChunkPos> tester(Kind kind) {
        Tester t = TESTER.get();
        return t == null ? null : pos -> t.builds(kind, pos);
    }
}
