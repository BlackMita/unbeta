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
 * Where strongholds, skyholds and darkholds stand on a cube planet. Each face is given one kind of hold, never two:
 * the top face (spawn) strongholds, at least one other face darkholds and one skyholds, the rest picked by the seed
 * (strongholds likeliest). A face has at least one hold of its kind, more on a bigger planet, spread over it so they
 * keep apart. On a planet too small for a kind to fit on a face, that kind is left out (nothing is promised).
 *
 * <p>Each hold tries a few spots in its part of the face, and stands at the first where it can (right biome and
 * ground, all of it on the face, not too near spawn); when none of a face's holds could stand anywhere, spare spots
 * over the whole face are tried too. Trying a spot means laying the hold out, so the answer is kept for each face
 * once worked out.
 */
public final class CubeHolds {

    private CubeHolds() {}

    public enum Kind {
        /** About 1.7 a face on a Small planet. */
        STRONGHOLD("stronghold", 150_000, 130, 0x51A7E3),
        /** About one for every 1.5 faces on a Small planet. */
        DARKHOLD("darkhold", 393_000, 72, 0x2C6B9D),
        /** About one for every 2 faces on a Small planet. */
        SKYHOLD("skyhold", 524_000, 114, 0x7F3B1C);

        public final String id;
        /** Face area (square blocks) for each hold. */
        final double areaEach;
        /** Blocks from every edge the spot keeps, for the hold to fit on its face. */
        final int margin;
        final int salt;

        Kind(String id, double areaEach, int margin, int salt) {
            this.id = id;
            this.areaEach = areaEach;
            this.margin = margin;
            this.salt = salt;
        }

        public static @Nullable Kind byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return k;
            return null;
        }
    }

    /** Blocks of room a face needs, past the margin, for a kind to be placed on it at all. */
    private static final int MIN_ROOM = 32;

    /** True when a kind can fit on a face of this planet. */
    public static boolean fits(Kind kind, CubeLayout layout) {
        return layout.radius - kind.margin >= MIN_ROOM;
    }

    /** The kind of hold each face has (null: none), fixed by the seed. */
    public static Kind[] faceKinds(CubeLayout layout, long seed) {
        Kind[] out = new Kind[CubeLayout.FACES.length];
        List<Kind> fitting = new ArrayList<>();
        for (Kind k : Kind.values()) if (fits(k, layout)) fitting.add(k);
        if (fitting.isEmpty()) return out;
        Random random = new Random(seed * 6364136223846793005L + layout.diameterChunks * 1442695040888963407L + 0x5EED);
        List<Integer> free = new ArrayList<>();
        for (int f = 1; f < out.length; f++) free.add(f);
        Collections.shuffle(free, random);
        // Spawn's face: strongholds (skyholds and darkholds keep away from spawn).
        if (fitting.contains(Kind.STRONGHOLD)) out[0] = Kind.STRONGHOLD;
        else free.add(0, 0);
        // At least one face of every other kind that fits.
        for (Kind k : fitting) {
            if (k == Kind.STRONGHOLD && out[0] == Kind.STRONGHOLD) continue;
            if (!free.isEmpty()) out[free.remove(0)] = k;
        }
        // The rest by chance, strongholds likeliest.
        for (int f : free) {
            int total = 0;
            for (Kind k : fitting) total += k == Kind.STRONGHOLD ? 2 : 1;
            int pick = random.nextInt(total);
            for (Kind k : fitting) {
                pick -= k == Kind.STRONGHOLD ? 2 : 1;
                if (pick < 0) {
                    out[f] = k;
                    break;
                }
            }
        }
        return out;
    }

    /** Spots tried for each hold of a face before giving it up (the first where the hold can stand is used). */
    private static final int TRIES = 6;
    /** Spare spots tried on a face when the rule asks for one and none of its holds could stand anywhere. */
    private static final int SPARES = 40;

    private static final Map<String, List<ChunkPos>> CHOSEN = new ConcurrentHashMap<>();

    /** The spots of a face: for each hold, the spots to try in turn; then the spares. Fixed by the seed. */
    private record Spots(List<List<ChunkPos>> holds, List<ChunkPos> spares) {
        boolean has(ChunkPos p) {
            for (List<ChunkPos> h : this.holds) if (h.contains(p)) return true;
            return this.spares.contains(p);
        }
    }

    private static Spots spots(Kind kind, CubeLayout layout, long seed, int face) {
        if (faceKinds(layout, seed)[face] != kind) return new Spots(List.of(), List.of());
        Random random = new Random(seed * 341873128712L + (long) kind.salt * 132897987541L + face * 7919L + layout.diameterChunks);
        int r = layout.radius;
        int half = Math.max(8, r - kind.margin);
        double expected = (2.0 * r) * (2.0 * r) / kind.areaEach;
        int count = (int) Math.floor(expected);
        if (random.nextDouble() < expected - count) count++;
        count = Math.max(1, count);
        List<List<ChunkPos>> holds = new ArrayList<>();
        if (count > 0) {
            // A jittered grid over the face, so holds of a kind keep apart: each hold tries spots in its own cell.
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
                holds.add(tries);
            }
        }
        List<ChunkPos> spares = new ArrayList<>();
        for (int i = 0; i < SPARES; i++) {
            spares.add(chunkAt(layout, face, -half + random.nextDouble() * 2 * half, -half + random.nextDouble() * 2 * half));
        }
        return new Spots(holds, spares);
    }

    private static ChunkPos chunkAt(CubeLayout layout, int face, double u, double v) {
        int x = layout.offsetX(face) + (int) Math.floor(u), z = (int) Math.floor(v);
        return new ChunkPos(x >> 4, z >> 4);
    }

    /**
     * The start chunks of holds of a kind on a face: for each hold, the first of its spots where it can stand
     * ({@code builds} tries a spot by laying the hold out); when no hold of the face could stand anywhere, the first
     * spare spot where one can. Without {@code builds} (nothing to try spots with), the
     * answer worked out before if there is one, else each hold's first spot.
     */
    public static List<ChunkPos> chosen(Kind kind, CubeLayout layout, long seed, int face, @Nullable Predicate<ChunkPos> builds) {
        String key = kind.id + "/" + seed + "/" + layout.diameterChunks + "/" + face;
        List<ChunkPos> known = CHOSEN.get(key);
        if (known != null) return known;
        Spots spots = spots(kind, layout, seed, face);
        List<ChunkPos> mine = new ArrayList<>();
        if (builds == null) {
            for (List<ChunkPos> h : spots.holds) mine.add(h.get(0));
            return mine;
        }
        for (List<ChunkPos> h : spots.holds) {
            for (ChunkPos p : h) {
                if (builds.test(p)) {
                    mine.add(p);
                    break;
                }
            }
        }
        if (mine.isEmpty()) {
            for (ChunkPos p : spots.spares) {
                if (builds.test(p)) {
                    mine.add(p);
                    break;
                }
            }
        }
        List<ChunkPos> done = List.copyOf(mine);
        CHOSEN.putIfAbsent(key, done);
        return CHOSEN.get(key);
    }

    /** True when a hold of this kind starts in this chunk. */
    public static boolean isStart(Kind kind, CubeLayout layout, long seed, int chunkX, int chunkZ, @Nullable Predicate<ChunkPos> builds) {
        int x = (chunkX << 4) + 8, z = (chunkZ << 4) + 8;
        if (!layout.inRegion(x, z)) return false;
        int face = layout.faceIndexAt(x);
        ChunkPos pos = new ChunkPos(chunkX, chunkZ);
        // Most chunks are no spot at all: answer those without trying any.
        if (!spots(kind, layout, seed, face).has(pos)) return false;
        return chosen(kind, layout, seed, face, builds).contains(pos);
    }

    /** Every start chunk of a kind on the planet (for finding holds, as an Eye of Ender or /locate would). */
    public static List<ChunkPos> all(Kind kind, CubeLayout layout, long seed) {
        List<ChunkPos> out = new ArrayList<>();
        for (int f = 0; f < CubeLayout.FACES.length; f++) out.addAll(chosen(kind, layout, seed, f, null));
        return out;
    }

    // ------------------------------------------------------------------ trying a spot while the world makes structures

    /** What laying out a hold needs, while the world makes the structures of a chunk (set by CubeHoldContextMixin). */
    public interface Tester {
        boolean builds(Kind kind, ChunkPos pos);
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
