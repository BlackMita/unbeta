package net.unbeta.content.cube;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.unbeta.content.burnhold.Burnholds;
import net.unbeta.content.island.Island;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Where every stronghold stands ("strongholds" means all kinds: normal strongholds, burnholds, skyholds, darkholds,
 * haunted villages, iceholds). Nothing here is the game's own way of placing them.
 *
 * <p>The land is a chessboard of cells with one stronghold in each. Going from cell to cell, an underground kind (normal
 * stronghold, burnhold) always alternates with one above it (skyhold, darkhold), so two caverns never run into each
 * other; and each colour of the board alternates its own kinds, now and then another one instead, so the same kind
 * is hardly ever next to itself. Where a kind can't stand (a darkhold at sea, a volcano by a village), the other of its
 * pair takes the cell.
 *
 * <p>The measure is an eight-minute walk ({@link #WALK}, about 1,400 blocks) from one stronghold to the next. In a flat
 * world the cells are that wide. A cube planet is finite, so it has at least one of every kind whatever its size, and at
 * least one on each face: up to Large that is all (the walk is shorter there, but the world is small). On a bigger planet
 * a face has one for each walk across it, squared: two on a Huge one, never two of a kind on a face while there are other
 * kinds, each face favouring what the planet has least of; from Giant on, a board of walk-wide cells, as a flat world.
 *
 * <p>Kinds to come: add them to {@link CubeHolds.Kind} and to {@link #UNDER} or {@link #OVER}.
 */
public final class HoldPlan {

    private HoldPlan() {}

    public record Place(CubeHolds.Kind kind, ChunkPos pos) {}

    /** The two halves of the board: the kinds underground, and those above (on it, then over it). */
    static final CubeHolds.Kind[] UNDER = {CubeHolds.Kind.STRONGHOLD, CubeHolds.Kind.BURNHOLD};
    static final CubeHolds.Kind[] OVER = {CubeHolds.Kind.SKYHOLD, CubeHolds.Kind.DARKHOLD, CubeHolds.Kind.ICEHOLD, CubeHolds.Kind.HAUNTED};
    public static final List<CubeHolds.Kind> KINDS = List.of(CubeHolds.Kind.STRONGHOLD, CubeHolds.Kind.BURNHOLD, CubeHolds.Kind.DARKHOLD, CubeHolds.Kind.HAUNTED, CubeHolds.Kind.SKYHOLD, CubeHolds.Kind.ICEHOLD);

    /** Flat world: blocks across a cell. */
    /**
     * The measure of it all: about eight minutes' walk from one stronghold to the next (walking and sprinting at about 5
     * blocks a second, a third more ground for going round hills and lakes, a quarter of the time stopped to mine or
     * fight: about 3 blocks a second of headway).
     */
    public static final int WALK = 1400;
    /** Flat world: blocks across a cell (strongholds come out 1,100 to 2,000 blocks apart, mostly about 1,400). */
    private static final int CELL = 96 * 16;
    /** Blocks two strongholds keep apart, at least. */
    private static final int APART = 1100;
    /** How often a cell tries the other kind of its pair first (so a kind isn't always on the same squares). */
    private static double swap(CubeHolds.Kind mine) {
        return 0.15;
    }
    /** Boards bigger than this (across a face) are worked out cell by cell, not a face at a time. */
    private static final int WHOLE_FACE = 10;

    // ------------------------------------------------------------------ the board

    private static long mix(long seed, long a, long b, long c) {
        long h = seed ^ a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ c * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return h ^ h >>> 31;
    }

    /** The kinds to try in a cell, in order. board: which board (a face, or -1 for the flat world). */
    private static CubeHolds.Kind[] kindsFor(long seed, int board, int i, int j, boolean swaps, Random random) {
        long turn = mix(seed, board, 77, 1);
        boolean under = (i + j & 1) == (int) (turn & 1);
        if (under) {
            boolean second = (i & 1) == (int) (turn >> 1 & 1);
            if (swaps && random.nextDouble() < swap(UNDER[second ? 1 : 0])) second = !second;
            return second ? new CubeHolds.Kind[] {UNDER[1], UNDER[0]} : UNDER.clone();
        }
        // Four kinds above ground: going corner to corner over the board, each neighbour is another one.
        int a = Math.floorDiv(i + j, 2) + (int) (turn >> 1 & 1), b = Math.floorDiv(i - j, 2) + (int) (turn >> 2 & 1);
        int which = (a & 1) + 2 * (b & 1);
        if (swaps && random.nextDouble() < swap(OVER[which])) which = random.nextInt(4);
        CubeHolds.Kind[] out = new CubeHolds.Kind[4];
        // If it can't stand here: one overhead (they always can), then the rest.
        int n = 0;
        out[n++] = OVER[which];
        for (CubeHolds.Kind k : OVER) if (k.sky() && k != OVER[which]) out[n++] = k;
        for (CubeHolds.Kind k : OVER) if (!k.sky() && k != OVER[which]) out[n++] = k;
        return out;
    }

    private static int triesFor(CubeHolds.Kind kind) {
        return kind == CubeHolds.Kind.DARKHOLD ? 12 : kind == CubeHolds.Kind.HAUNTED ? 8 : 4;
    }

    // ------------------------------------------------------------------ flat worlds

    private record Cell(long seed, int i, int j) {}

    private static final Map<Cell, java.util.Optional<Place>> FLAT = new ConcurrentHashMap<>();

    private static @Nullable Place flatCell(long seed, int i, int j, @Nullable CubeHolds.Tester tester) {
        Cell cell = new Cell(seed, i, j);
        java.util.Optional<Place> known = FLAT.get(cell);
        if (known != null) return known.orElse(null);
        if (tester == null) return null;
        if (FLAT.size() > 50000) FLAT.clear();
        return FLAT.computeIfAbsent(cell, c -> java.util.Optional.ofNullable(flatPlace(seed, i, j, tester))).orElse(null);
    }

    private static @Nullable Place flatPlace(long seed, int i, int j, CubeHolds.Tester tester) {
        Random random = new Random(mix(seed, i, j, 2));
        int jitter = (CELL - APART) / 2;
        for (CubeHolds.Kind kind : kindsFor(seed, -1, i, j, true, random)) {
            Set<ChunkPos> tried = new java.util.HashSet<>();
            for (int t = 0; t < triesFor(kind) * 2 && tried.size() < triesFor(kind); t++) {
                int x = i * CELL + CELL / 2 + random.nextInt(jitter * 2 + 1) - jitter, z = j * CELL + CELL / 2 + random.nextInt(jitter * 2 + 1) - jitter;
                ChunkPos p = new ChunkPos(x >> 4, z >> 4);
                if (!tried.add(p)) continue;
                // No volcano on top of the middle of the world, where a new game starts.
                if (kind == CubeHolds.Kind.BURNHOLD && Math.hypot(x, z) < 220) continue;
                // (Villages keep well off a haunted one themselves: see nearHaunted.)
                if ((kind == CubeHolds.Kind.BURNHOLD || kind == CubeHolds.Kind.DARKHOLD) && tester.byVillage(p)) continue;
                if (tester.builds(kind, p)) return new Place(kind, p);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ cube planets

    /** Strongholds to a face: one for each eight-minute walk across it, squared; at least one. */
    static int perFace(int chunks) {
        double across = chunks * 16.0 / WALK;
        return Math.max(1, (int) Math.round(across * across));
    }

    /** Cells across a face of a planet this many chunks wide: 1 while it has few enough to place one by one. */
    static int board(int chunks) {
        if (perFace(chunks) <= 4) return 1;
        return Math.max(2, (int) Math.round(chunks * 16.0 / WALK));
    }

    private record Face(long seed, int chunks, int type, int face) {}

    private record FaceCell(Face face, int i, int j) {}

    private static final Map<Face, List<Place>> FACES = new ConcurrentHashMap<>();
    private static final Map<FaceCell, java.util.Optional<Place>> FACE_CELLS = new ConcurrentHashMap<>();

    /** Forgets everything worked out (a world has closed). */
    public static void clear() {
        FLAT.clear();
        FACES.clear();
        FACE_CELLS.clear();
        net.unbeta.content.island.IslandHolds.clear();
    }

    /** How far from the middle of a face this kind can stand on this planet, at most; negative: nowhere. */
    static int reach(CubeHolds.Kind kind, CubeLayout layout) {
        int r = layout.radius;
        return switch (kind) {
            // Deep down a face's space is narrower, by the depth.
            case BURNHOLD -> Math.min(r, r - layout.coreDepth + 3) - Burnholds.span(layout) - 6;
            case STRONGHOLD -> r - 100;
            case SKYHOLD -> r - 108;
            case ICEHOLD -> r - 88;
            case DARKHOLD -> r - 50;
            case HAUNTED -> r - 105;
            default -> -1;
        };
    }

    private static ChunkPos onFace(CubeLayout layout, int face, double u, double v) {
        return new ChunkPos(layout.offsetX(face) + (int) Math.floor(u) >> 4, (int) Math.floor(v) >> 4);
    }

    private static Face faceKey(long seed, CubeLayout layout, int face) {
        return new Face(seed, layout.diameterChunks, CubePresets.current().ordinal(), face);
    }

    /** One cell of a face's board: its stronghold, or null. */
    private static @Nullable Place tryCell(long seed, CubeLayout layout, int face, int g, int i, int j, CubeHolds.Kind[] kinds, int more, Random random,
                                           List<Place> others, CubeHolds.Tester tester) {
        double w = 2.0 * layout.radius / g, jitter = w * 0.15;
        double cu = -layout.radius + (i + 0.5) * w, cv = -layout.radius + (j + 0.5) * w;
        for (CubeHolds.Kind kind : kinds) {
            int reach = reach(kind, layout);
            if (reach < 8 || Math.max(Math.abs(cu), Math.abs(cv)) - reach > w / 2 - 8) continue;   // no part of the cell is in reach
            Set<ChunkPos> tried = new java.util.HashSet<>();
            for (int t = 0; t < triesFor(kind) * more; t++) {
                double u = clamp(cu + (random.nextDouble() * 2 - 1) * jitter, reach), v = clamp(cv + (random.nextDouble() * 2 - 1) * jitter, reach);
                ChunkPos p = onFace(layout, face, u, v);
                if (!tried.add(p) || crowds(p, kind, others, (int) (w * 0.6))) continue;
                if (tester.builds(kind, p)) return new Place(kind, p);
            }
        }
        return null;
    }

    private static double clamp(double v, double most) {
        return Math.max(-most, Math.min(most, v));
    }

    /** Too near one already there (skyholds, far overhead, only mind each other and darkholds' towers less). */
    private static boolean crowds(ChunkPos p, CubeHolds.Kind kind, List<Place> others, int apart) {
        for (Place o : others) {
            double d = Math.hypot(o.pos.getCenterX() - p.getCenterX(), o.pos.getCenterZ() - p.getCenterZ());
            boolean over = o.kind.sky() != kind.sky();
            if (d < (over ? apart * 0.6 : apart)) return true;
        }
        return false;
    }

    /** All the strongholds of a face (of a planet whose board is worked out a face at a time). */
    private static List<Place> wholeFace(long seed, CubeLayout layout, int face, CubeHolds.Tester tester) {
        Face key = faceKey(seed, layout, face);
        List<Place> known = FACES.get(key);
        if (known != null) return known;
        // A seed search goes through thousands of planets: keep only the latest.
        if (FACES.size() > 600) FACES.clear();
        if (board(layout.diameterChunks) == 1) {
            // One to a face: shared out over the whole planet at once, so every kind gets one.
            return FACES.computeIfAbsent(faceKey(seed, layout, -1), k -> List.copyOf(onePerFace(seed, layout, tester))).stream()
                    .filter(p -> layout.faceIndexAt(p.pos.getCenterX()) == face).toList();
        }
        return FACES.computeIfAbsent(key, k -> List.copyOf(layOut(seed, layout, face, tester)));
    }

    /** A smaller planet's strongholds: first one of every kind, the hardest to please choosing its face first; then the faces left over. */
    private static List<Place> onePerFace(long seed, CubeLayout layout, CubeHolds.Tester tester) {
        Random random = new Random(mix(seed, layout.diameterChunks, 6, 3));
        List<Integer> free = new ArrayList<>();
        for (int f = 0; f < CubeLayout.FACES.length; f++) free.add(f);
        Collections.shuffle(free, random);
        List<Place> out = new ArrayList<>();
        List<CubeHolds.Kind> kinds = new ArrayList<>(List.of(CubeHolds.Kind.DARKHOLD, CubeHolds.Kind.BURNHOLD, CubeHolds.Kind.STRONGHOLD, CubeHolds.Kind.SKYHOLD));
        for (CubeHolds.Kind kind : kinds) {
            List<Integer> faces = new ArrayList<>(free);
            // A volcano only on the face the game starts on if there's no other.
            if (kind == CubeHolds.Kind.BURNHOLD && faces.remove((Integer) 0)) faces.add(0);
            for (int face : faces) {
                Place p = somewhere(kind, layout, face, random, List.of(), tester);
                if (p == null) continue;
                out.add(p);
                free.remove((Integer) face);
                break;
            }
        }
        // A haunted village (after the others, so that planets keep theirs where they were); beside another if need be.
        kinds.add(CubeHolds.Kind.HAUNTED);
        List<Integer> anywhere = new ArrayList<>(free);
        for (int f = 0; f < CubeLayout.FACES.length; f++) if (!anywhere.contains(f)) anywhere.add(f);
        for (int face : anywhere) {
            List<Place> here = out.stream().filter(p -> layout.faceIndexAt(p.pos.getCenterX()) == face).toList();
            Place p = somewhere(CubeHolds.Kind.HAUNTED, layout, face, random, here, tester);
            if (p == null) continue;
            out.add(p);
            free.remove((Integer) face);
            break;
        }
        // And an icehold, likewise.
        kinds.add(CubeHolds.Kind.ICEHOLD);
        anywhere = new ArrayList<>(free);
        for (int f = 0; f < CubeLayout.FACES.length; f++) if (!anywhere.contains(f)) anywhere.add(f);
        for (int face : anywhere) {
            List<Place> here = out.stream().filter(p -> layout.faceIndexAt(p.pos.getCenterX()) == face).toList();
            Place p = somewhere(CubeHolds.Kind.ICEHOLD, layout, face, random, here, tester);
            if (p == null) continue;
            out.add(p);
            free.remove((Integer) face);
            break;
        }
        // The rest: a second one of some kind, a different kind each time while there are any.
        Collections.shuffle(kinds, random);
        for (int face : List.copyOf(free)) {
            for (CubeHolds.Kind kind : List.copyOf(kinds)) {
                if (kind == CubeHolds.Kind.BURNHOLD && face == 0) continue;
                Place p = somewhere(kind, layout, face, random, List.of(), tester);
                if (p == null) continue;
                out.add(p);
                kinds.remove(kind);
                kinds.add(kind);
                break;
            }
        }
        // Faces with room for more: a kind the face hasn't got, the planet's rarest first, well away from what's there.
        for (int round = 1; round < perFace(layout.diameterChunks); round++) {
            List<Integer> faces = new ArrayList<>();
            for (int f = 0; f < CubeLayout.FACES.length; f++) faces.add(f);
            Collections.shuffle(faces, random);
            for (int face : faces) {
                List<Place> here = out.stream().filter(p -> layout.faceIndexAt(p.pos.getCenterX()) == face).toList();
                Collections.shuffle(kinds, random);
                Map<CubeHolds.Kind, Integer> count = count(out);
                kinds.sort(java.util.Comparator.comparingInt(k -> count.getOrDefault(k, 0)));
                for (CubeHolds.Kind kind : kinds) {
                    if (kind == CubeHolds.Kind.BURNHOLD && face == 0 || here.stream().anyMatch(p -> p.kind == kind)) continue;
                    Place p = somewhere(kind, layout, face, random, here, tester);
                    if (p == null) continue;
                    out.add(p);
                    break;
                }
            }
        }
        return out;
    }

    /** Anywhere on this face the kind can stand (off the middle of the Top face, where the game starts, if it can), or null. */
    private static @Nullable Place somewhere(CubeHolds.Kind kind, CubeLayout layout, int face, Random random, List<Place> others, CubeHolds.Tester tester) {
        int reach = reach(kind, layout);
        if (reach < 8) return null;
        Set<ChunkPos> tried = new java.util.HashSet<>();
        for (int t = 0; t < 120; t++) {
            // Half a face from the others, or nearly, if it can be.
            int apart = (int) (Math.min(WALK * 0.8, layout.radius) * (t < 60 ? 1.0 : 0.7));
            double u = (random.nextDouble() * 2 - 1) * reach, v = (random.nextDouble() * 2 - 1) * reach;
            if (face == 0 && t < 60 && Math.hypot(u, v) < Math.min(160, reach * 0.8)) continue;
            ChunkPos p = onFace(layout, face, u, v);
            if (others.stream().anyMatch(o -> Math.hypot(o.pos.getCenterX() - p.getCenterX(), o.pos.getCenterZ() - p.getCenterZ()) < apart)) continue;
            if (tried.add(p) && tester.builds(kind, p)) return new Place(kind, p);
        }
        return null;
    }

    private static List<Place> layOut(long seed, CubeLayout layout, int face, CubeHolds.Tester tester) {
        int g = board(layout.diameterChunks);
        boolean small = false;
        Random random = new Random(mix(seed, face, layout.diameterChunks, 3));
        List<int[]> cells = new ArrayList<>();
        for (int i = 0; i < g; i++) for (int j = 0; j < g; j++) cells.add(new int[] {i, j});
        Collections.shuffle(cells, random);
        // The ones with the least choice of place first: burnholds (near the middle), then strongholds.
        List<Place> out = new ArrayList<>();
        List<int[]> where = new ArrayList<>();
        Map<int[], CubeHolds.Kind[]> wants = new java.util.IdentityHashMap<>();
        for (int[] c : cells) wants.put(c, kindsFor(seed, face, c[0], c[1], !small, random));
        if (small) cells.sort(java.util.Comparator.comparingInt(c -> reach(wants.get(c)[0], layout)));
        for (int[] c : cells) {
            CubeHolds.Kind[] kinds = wants.get(c);
            // On a small board each cell is for its own kind only: better none than two of another.
            if (small) kinds = new CubeHolds.Kind[] {kinds[0]};
            Place p = tryCell(seed, layout, face, g, c[0], c[1], kinds, 1, random, out, tester);
            if (p == null) continue;
            out.add(p);
            where.add(c);
        }
        return out;
    }

    /** A cell of a very big planet, on its own. */
    private static @Nullable Place faceCell(long seed, CubeLayout layout, int face, int g, int i, int j, CubeHolds.Tester tester) {
        FaceCell key = new FaceCell(faceKey(seed, layout, face), i, j);
        java.util.Optional<Place> known = FACE_CELLS.get(key);
        if (known != null) return known.orElse(null);
        if (FACE_CELLS.size() > 50000) FACE_CELLS.clear();
        return FACE_CELLS.computeIfAbsent(key, k -> {
            Random random = new Random(mix(seed ^ (long) face << 40, i, j, 4));
            return java.util.Optional.ofNullable(tryCell(seed, layout, face, g, i, j, kindsFor(seed, face, i, j, true, random), 1, random, List.of(), tester));
        }).orElse(null);
    }

    // ------------------------------------------------------------------ asking

    /** The tester to use: the one of the chunk being made, else the open world's. */
    private static @Nullable CubeHolds.Tester tester() {
        CubeHolds.Tester t = CubeHolds.currentTester();
        return t != null ? t : world;
    }

    private static volatile CubeHolds.@Nullable Tester world;

    /** The open world (null: closed), for questions asked outside of chunk making. */
    public static void open(CubeHolds.@Nullable Tester tester) {
        clear();
        world = tester;
    }

    /** The stronghold starting in this chunk of the overworld, or null. */
    public static @Nullable Place at(long seed, ChunkPos chunk) {
        CubeHolds.Tester tester = tester();
        CubeLayout layout = Cube.layout();
        Place p;
        if (layout == null) {
            if (Island.active()) return Island.holdAt(chunk, tester);
            p = flatCell(seed, Math.floorDiv(chunk.getCenterX(), CELL), Math.floorDiv(chunk.getCenterZ(), CELL), tester);
            return p != null && p.pos.equals(chunk) ? p : null;
        }
        int x = chunk.getCenterX(), z = chunk.getCenterZ();
        if (!layout.inRegion(x, z) || tester == null) return null;
        int face = layout.faceIndexAt(x), g = board(layout.diameterChunks);
        if (g <= WHOLE_FACE) {
            for (Place q : wholeFace(seed, layout, face, tester)) if (q.pos.equals(chunk)) return q;
            return null;
        }
        double w = 2.0 * layout.radius / g;
        int i = (int) Math.floor((x - layout.offsetX(face) + layout.radius) / w), j = (int) Math.floor((z + layout.radius) / w);
        // Chunks don't line up with these cells, and a spot can be pulled in from the rim: look at the cells around too.
        for (int di = -1; di <= 1; di++) {
            for (int dj = -1; dj <= 1; dj++) {
                if (i + di < 0 || j + dj < 0 || i + di >= g || j + dj >= g) continue;
                if ((di != 0 || dj != 0) && !nearSide(x - layout.offsetX(face) + layout.radius, w, di) && !nearSide(z + layout.radius, w, dj)) continue;
                p = faceCell(seed, layout, face, g, i + di, j + dj, tester);
                if (p != null && p.pos.equals(chunk)) return p;
            }
        }
        return null;
    }

    private static boolean nearSide(double at, double w, int d) {
        if (d == 0) return false;
        double in = at - Math.floor(at / w) * w;
        return d < 0 ? in < 16 : in > w - 16;
    }

    /** True for a planet with too many strongholds for {@link #planet} to go through them all. */
    static boolean partial(CubeLayout layout) {
        return board(layout.diameterChunks) > WHOLE_FACE;
    }

    /** Every stronghold of a cube planet (Customize Planet); of the very biggest, those about the middle of each face. */
    public static List<Place> planet(long seed, CubeLayout layout, CubeHolds.Tester tester, BooleanSupplier cancelled) {
        List<Place> out = new ArrayList<>();
        int g = board(layout.diameterChunks);
        for (int face = 0; face < CubeLayout.FACES.length; face++) {
            if (g <= WHOLE_FACE) {
                if (cancelled.getAsBoolean()) return out;
                out.addAll(wholeFace(seed, layout, face, tester));
                continue;
            }
            int from = Math.max(0, g / 2 - 4), to = Math.min(g, from + 8);
            for (int i = from; i < to; i++) {
                for (int j = from; j < to; j++) {
                    if (cancelled.getAsBoolean()) return out;
                    Place p = faceCell(seed, layout, face, g, i, j, tester);
                    if (p != null) out.add(p);
                }
            }
        }
        return out;
    }

    /** True if a darkhold or a volcano stands close by, or a haunted village not well away (villages keep off them). */
    static boolean onSurfaceNear(long seed, CubeLayout layout, ChunkPos p) {
        CubeHolds.Tester tester = tester();
        if (tester == null || board(layout.diameterChunks) > WHOLE_FACE || !layout.inRegion(p.getCenterX(), p.getCenterZ())) return false;
        for (Place q : wholeFace(seed, layout, layout.faceIndexAt(p.getCenterX()), tester)) {
            if (q.kind != CubeHolds.Kind.DARKHOLD && q.kind != CubeHolds.Kind.BURNHOLD && q.kind != CubeHolds.Kind.HAUNTED) continue;
            int blocks = q.kind == CubeHolds.Kind.HAUNTED ? OFF_HAUNTED : Math.min(120, layout.radius * 9 / 20);
            if (Math.hypot(q.pos.getCenterX() - p.getCenterX(), q.pos.getCenterZ() - p.getCenterZ()) < blocks) return true;
        }
        return false;
    }

    /** Blocks between a village and a haunted one, middle to middle: its red sky never reaches the other. */
    private static final int OFF_HAUNTED = 256;

    /** Flat world: true where a village would be too near a haunted one. */
    public static boolean nearHaunted(long seed, ChunkPos p) {
        if (Island.active()) {
            for (Place h : Island.holds(tester())) if (h.kind == CubeHolds.Kind.HAUNTED && far(h.pos, p) < OFF_HAUNTED) return true;
            return false;
        }
        CubeHolds.Tester tester = tester();
        int i0 = Math.floorDiv(p.getCenterX() - OFF_HAUNTED, CELL), i1 = Math.floorDiv(p.getCenterX() + OFF_HAUNTED, CELL);
        int j0 = Math.floorDiv(p.getCenterZ() - OFF_HAUNTED, CELL), j1 = Math.floorDiv(p.getCenterZ() + OFF_HAUNTED, CELL);
        for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
                Place h = flatCell(seed, i, j, tester);
                if (h != null && h.kind == CubeHolds.Kind.HAUNTED && far(h.pos, p) < OFF_HAUNTED) return true;
            }
        }
        return false;
    }

    private static double far(ChunkPos a, ChunkPos b) {
        return Math.hypot(a.getCenterX() - b.getCenterX(), a.getCenterZ() - b.getCenterZ());
    }

    /** The nearest stronghold of these kinds to a column of the overworld, within about so many chunks; or null. */
    public static @Nullable Place nearest(World where, Collection<CubeHolds.Kind> kinds, int x, int z, int chunks) {
        if (!(where instanceof ServerWorld sw) || where.getRegistryKey() != World.OVERWORLD) return null;
        CubeHolds.Tester tester = tester();
        if (tester == null) return null;
        long seed = sw.getChunkManager().getStructurePlacementCalculator().getStructureSeed();
        CubeLayout layout = Cube.of(where);
        Place best = null;
        double far = Double.MAX_VALUE;
        if (layout == null) {
            if (Island.active()) {
                for (Place p : Island.holds(tester)) {
                    double d = Math.hypot(p.pos.getCenterX() - x, p.pos.getCenterZ() - z);
                    if (kinds.contains(p.kind) && d < far) {
                        far = d;
                        best = p;
                    }
                }
                return best;
            }
            int ci = Math.floorDiv(x, CELL), cj = Math.floorDiv(z, CELL);
            for (int k = 0; k <= Math.min(24, chunks * 16 / CELL + 1); k++) {
                // Everything in this ring of cells is at least this far.
                if (best != null && far <= (k - 0.5) * CELL) break;
                for (int i = -k; i <= k; i++) {
                    for (int j = -k; j <= k; j++) {
                        if (Math.max(Math.abs(i), Math.abs(j)) != k) continue;
                        Place p = flatCell(seed, ci + i, cj + j, tester);
                        if (p == null || !kinds.contains(p.kind)) continue;
                        double d = Math.hypot(p.pos.getCenterX() - x, p.pos.getCenterZ() - z);
                        if (d < far) {
                            far = d;
                            best = p;
                        }
                    }
                }
            }
            return best;
        }
        int g = board(layout.diameterChunks);
        int here = layout.inRegion(x, z) ? layout.faceIndexAt(x) : 0;
        if (g > WHOLE_FACE) {
            double w = 2.0 * layout.radius / g;
            int ci = (int) Math.floor((x - layout.offsetX(here) + layout.radius) / w), cj = (int) Math.floor((z + layout.radius) / w);
            for (int k = 0; k < 24; k++) {
                if (best != null && far <= (k - 0.5) * w) break;
                for (int i = Math.max(0, ci - k); i <= Math.min(g - 1, ci + k); i++) {
                    for (int j = Math.max(0, cj - k); j <= Math.min(g - 1, cj + k); j++) {
                        if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) != k) continue;
                        Place p = faceCell(seed, layout, here, g, i, j, tester);
                        if (p == null || !kinds.contains(p.kind)) continue;
                        double d = Math.hypot(p.pos.getCenterX() - x, p.pos.getCenterZ() - z);
                        if (d < far) {
                            far = d;
                            best = p;
                        }
                    }
                }
            }
            return best;
        }
        // This face first; the others too on a planet small enough to have few, or when this one has none.
        List<Integer> faces = new ArrayList<>();
        for (int f = 0; f < CubeLayout.FACES.length; f++) if (f != here) faces.add(f);
        faces.add(0, here);
        for (int f : faces) {
            if (f != here && g > 2 && best != null) break;
            for (Place p : wholeFace(seed, layout, f, tester)) {
                if (!kinds.contains(p.kind)) continue;
                double d = layout.surfaceDistance(x, z, p.pos.getCenterX(), p.pos.getCenterZ());
                if (d < far) {
                    far = d;
                    best = p;
                }
            }
        }
        return best;
    }

    /** Both underground kinds: what an Eye of Ender finds, and what Unmasons tend. */
    public static final Set<CubeHolds.Kind> UNDERGROUND = EnumSet.of(CubeHolds.Kind.STRONGHOLD, CubeHolds.Kind.BURNHOLD);

    /** How many of each kind are in a list. */
    public static Map<CubeHolds.Kind, Integer> count(List<Place> places) {
        Map<CubeHolds.Kind, Integer> out = new EnumMap<>(CubeHolds.Kind.class);
        for (Place p : places) out.merge(p.kind, 1, Integer::sum);
        return out;
    }

    private static final ThreadLocal<Boolean> TRYING = ThreadLocal.withInitial(() -> false);

    /** True while a spot is only being tried: the big kinds then lay out just their outline, not every room. */
    public static boolean trying() {
        return TRYING.get();
    }

    static boolean trial(BooleanSupplier test) {
        TRYING.set(true);
        try {
            return test.getAsBoolean();
        } finally {
            TRYING.set(false);
        }
    }

    /** While a spot is tried as a burnhold or as a normal stronghold (they are one structure to the game). */
    static boolean asKind(CubeHolds.Kind kind, BooleanSupplier test) {
        return Burnholds.as(kind == CubeHolds.Kind.BURNHOLD, test);
    }
}
