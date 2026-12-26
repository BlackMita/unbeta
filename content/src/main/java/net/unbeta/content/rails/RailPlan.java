package net.unbeta.content.rails;

import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.CubeLayout;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The plan of the rail network: where every line runs and how high, worked out from the seed and the shape of the
 * land alone, never from blocks already in the world. So every chunk, whenever it is made, agrees with its
 * neighbours about each line that passes through, and a line never jumps at a chunk border.
 *
 * <p>The network: one junction ("node") in each 320-block cell, joined to its east and south neighbours most of
 * the time. A line leaves its node straight out of one side, jogs sideways halfway, and arrives at the next node
 * straight into the facing side: so lines never cross or share track, and meet only at nodes, each from its own
 * side (east, west, south, north).
 *
 * <p>Heights: a surface node sits on the ground there. Between nodes a line follows the land, smoothed, with
 * these rules: never more than 1 up or down per block; level through a curve and one block either side; level at
 * each end; no pit one block long (a rail can only slope one way). Each line has a character: most roll with the
 * land; some keep low and tunnel through the hills; some are viaducts, high on trestles. The deep network keeps
 * its fixed levels, with one ramp in the middle of each line.
 */
public final class RailPlan {

    private RailPlan() {}

    /** The height of the ground: the y of the first block above it, water not counted (so a rail on it goes there). */
    public interface Heights {
        int ground(int x, int z);
    }

    public static final int E = 0, W = 1, S = 2, N = 3;
    public static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};
    public static final Direction[] DIRS = {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};

    /** The lowest a surface rail goes: on a deck at the water line. Also the height of a gate between cube faces. */
    public static final int MIN_RAIL = 64;
    /** The highest a surface node sits. */
    public static final int MAX_NODE = 112;
    /** Blocks of level track out of a plain node, and out of a station. */
    public static final int NODE_FLAT = 3, STATION_FLAT = 22;
    /** How far from its node a station reaches along its tracks (and a little less across). */
    public static final int STATION_REACH = 20;
    /**
     * Out of 1000 junctions with a line, how many are stations: on the surface, and down on the deep network. Set so
     * stations, both kinds together, are about as common as villages, in a flat world and on a cube planet alike.
     */
    static final int STATION_CHANCE = Integer.getInteger("unbeta.rails.stationChance", 200), DEEP_STATION_CHANCE = Integer.getInteger("unbeta.rails.deepStationChance", 32);

    public static final int LOW = 0, ROLLING = 1, HIGH = 2;
    /**
     * Out of 100 level places on the ground, how many have their rail missing: an abandoned line has the odd rail
     * gone, and a cart stops there. On purpose: a reason to craft rails and mend a line before riding it.
     */
    private static final int GAP_CHANCE = 3;

    private static final int CACHE_LIMIT = 768;
    private static final Map<String, Object> CACHE = new ConcurrentHashMap<>();
    private static final Object NONE = new Object();

    /** Forgets every plan (when a world closes: another world may have the same seed and other land). */
    public static void clear() {
        CACHE.clear();
    }

    @SuppressWarnings("unchecked")
    private static <T> @Nullable T cached(String key, java.util.function.Supplier<T> maker) {
        Object got = CACHE.get(key);
        if (got == null) {
            T made = maker.get();
            if (CACHE.size() > CACHE_LIMIT) CACHE.clear();
            CACHE.put(key, made == null ? NONE : made);
            return made;
        }
        return got == NONE ? null : (T) got;
    }

    // ---- NETWORKS ----

    /** One network: the surface or the deep one, of a flat world or of one face of a cube planet. */
    public static final class Net {
        public final long worldSeed;
        public final long seed;
        public final boolean deep;
        public final @Nullable CubeLayout layout;
        public final int face;
        /** Added to a place on the face's own map (its middle at 0, 0) to get the place in the world. */
        public final int off;
        public final Heights heights;
        final String key;

        public Net(long worldSeed, boolean deep, @Nullable CubeLayout layout, int face, Heights heights) {
            this.worldSeed = worldSeed;
            this.deep = deep;
            this.layout = layout;
            this.face = layout == null ? 0 : face;
            this.off = layout == null ? 0 : layout.offsetX(face);
            this.seed = layout == null ? worldSeed : worldSeed ^ (0x9E3779B97F4A7C15L * (face + 1));
            this.heights = heights;
            this.key = worldSeed + ":" + (layout == null ? 0 : layout.radius) + ":" + this.face + (deep ? ":d:" : ":s:");
        }

        Net sibling(int otherFace) {
            return new Net(this.worldSeed, this.deep, this.layout, otherFace, this.heights);
        }

        /** Where the cell's node is in the world (from the seed alone: no heights needed). */
        public int nodeX(int cx, int cz) {
            return this.localX(cx, cz) + this.off;
        }

        public int nodeZ(int cx, int cz) {
            return this.localZ(cx, cz);
        }

        int localX(int cx, int cz) {
            return this.deep ? RailNetwork.deepNodeX(this.seed, cx, cz) : RailNetwork.nodeX(this.seed, cx, cz);
        }

        int localZ(int cx, int cz) {
            return this.deep ? RailNetwork.deepNodeZ(this.seed, cx, cz) : RailNetwork.nodeZ(this.seed, cx, cz);
        }

        /**
         * True when the cell's node is part of this network. On a cube: well inside the face; and for the deep
         * network, inside the face's wedge at its depth (under the ground a face narrows toward the planet's core).
         */
        public boolean exists(int cx, int cz) {
            if (this.layout == null) return true;
            int margin = 24;
            if (this.deep) margin += MIN_RAIL - RailNetwork.deepNodeY(this.seed, cx, cz) + 10;
            return onFace(this.layout, this.localX(cx, cz), this.localZ(cx, cz), margin);
        }

        /** True when the cell's node is joined to its east (or else south) neighbour. */
        public boolean joined(int cx, int cz, boolean east) {
            if (!this.exists(cx, cz) || !this.exists(east ? cx + 1 : cx, east ? cz : cz + 1)) return false;
            if (this.deep) return RailNetwork.deepHasConnection(this.seed, cx, cz, east ? RailNetwork.DEEP_DIR_EAST : RailNetwork.DEEP_DIR_SOUTH);
            return RailNetwork.hasConnection(this.seed, cx, cz, east ? RailNetwork.DIR_EAST : RailNetwork.DIR_SOUTH);
        }

        /** The cells that can hold a node of a cube face: from, to (inclusive). */
        int[] cellRange() {
            int r = this.layout.radius;
            return new int[] {RailNetwork.cellOf(-r) - 1, RailNetwork.cellOf(r) + 1};
        }

        /** On a cube face too small to hold a node: true, and the face has one node at its middle. */
        public boolean centreOnly() {
            if (this.layout == null || this.deep) return false;
            Boolean b = cached(this.key + "centre", () -> {
                int[] range = this.cellRange();
                for (int cx = range[0]; cx <= range[1]; cx++) {
                    for (int cz = range[0]; cz <= range[1]; cz++) if (this.exists(cx, cz)) return Boolean.FALSE;
                }
                return Boolean.TRUE;
            });
            return b != null && b;
        }
    }

    /** True when a place on a face's own map is inside the face by a margin. */
    public static boolean onFace(CubeLayout layout, int lx, int lz, int margin) {
        int limit = layout.radius - margin;
        return Math.abs(lx) <= limit && Math.abs(lz) <= limit;
    }

    // ---- NODES ----

    /** A junction: where it is, which sides have a line, and whether a station stands there. */
    public static final class Node {
        public final int x, y, z;
        public final boolean[] sides = new boolean[4];
        public boolean station;
        /** On the deep network: an underground station. */
        public boolean deep;
        /** For a station: true when its main track (with the platforms) runs east-west. */
        public boolean alongX;
        public final long seed;

        Node(int x, int y, int z, long seed) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.seed = seed;
        }

        public int count() {
            int c = 0;
            for (boolean b : this.sides) if (b) c++;
            return c;
        }

        public int flat() {
            return this.station ? STATION_FLAT : NODE_FLAT;
        }
    }

    /** The node of a cell, or null when the cell has none. */
    public static @Nullable Node node(Net net, int cx, int cz) {
        if (!net.exists(cx, cz)) return null;
        return cached(net.key + "n" + cx + "," + cz, () -> {
            int x = net.localX(cx, cz) + net.off, z = net.localZ(cx, cz);
            Node node = new Node(x, nodeY(net, cx, cz, x, z), z, RailNetwork.segmentSeed(net.seed, cx, cz, 77));
            node.sides[E] = net.joined(cx, cz, true);
            node.sides[W] = net.joined(cx - 1, cz, true);
            node.sides[S] = net.joined(cx, cz, false);
            node.sides[N] = net.joined(cx, cz - 1, false);
            if (net.layout != null && !net.deep) {
                for (int side = 0; side < 4; side++) {
                    if (node.sides[side]) continue;
                    for (Gate g : gates(net, side)) if (g.open && !g.centre && g.cx == cx && g.cz == cz) node.sides[side] = true;
                }
            }
            station(net, node, cx, cz);
            return node;
        });
    }

    /** Every station of this network (for the planet preview's list of buildings). */
    public static java.util.List<Node> stations(Net net, java.util.function.BooleanSupplier cancelled) {
        java.util.List<Node> out = new java.util.ArrayList<>();
        if (net.layout == null) return out;
        int[] range = net.cellRange();
        for (int cx = range[0]; cx <= range[1]; cx++) {
            for (int cz = range[0]; cz <= range[1]; cz++) {
                if (cancelled.getAsBoolean()) return out;
                Node n = node(net, cx, cz);
                if (n != null && n.station) out.add(n);
            }
        }
        return out;
    }

    /** The node at the middle of a cube face too small for any other, or null. */
    public static @Nullable Node centre(Net net) {
        if (!net.centreOnly()) return null;
        return cached(net.key + "nc", () -> {
            int y = MathHelper.clamp(Math.max(net.heights.ground(net.off, 0), MIN_RAIL), MIN_RAIL, MIN_RAIL + 8);
            Node node = new Node(net.off, y, 0, RailNetwork.segmentSeed(net.seed, 0, 0, 78));
            for (int side = 0; side < 4; side++) {
                for (Gate g : gates(net, side)) if (g.open && g.centre) node.sides[side] = true;
            }
            return node;
        });
    }

    private static int nodeY(Net net, int cx, int cz, int x, int z) {
        if (net.deep) return RailNetwork.deepNodeY(net.seed, cx, cz);
        int[][] around = {{0, 0}, {7, 0}, {-7, 0}, {0, 7}, {0, -7}};
        int sum = 0;
        for (int[] a : around) sum += Math.max(net.heights.ground(x + a[0], z + a[1]), MIN_RAIL);
        int y = MathHelper.clamp(Math.round(sum / (float) around.length), MIN_RAIL, MAX_NODE);
        if (net.layout != null) {
            // Near the edge of a face a line must come down to the gate's height in the room there is.
            int edge = net.layout.radius - Math.max(Math.abs(x - net.off), Math.abs(z));
            y = Math.min(y, MIN_RAIL + Math.max(0, edge - 18));
        }
        return y;
    }

    private static void station(Net net, Node node, int cx, int cz) {
        node.deep = net.deep;
        if (node.count() == 0) return;
        if (RailNetwork.roll(net.seed, cx, cz, 7, 1000) >= (net.deep ? DEEP_STATION_CHANCE : STATION_CHANCE)) return;
        if (net.deep) {
            if (net.layout == null || onFace(net.layout, node.x - net.off, node.z, 24 + STATION_REACH + 8)) {
                node.station = true;
                node.alongX = node.sides[E] || node.sides[W];
            }
            return;
        }
        if (net.layout != null && !onFace(net.layout, node.x - net.off, node.z, 24 + STATION_REACH + 8)) return;
        // On land: not where the ground around is under water.
        int wet = 0;
        for (int dx = -12; dx <= 12; dx += 12) {
            for (int dz = -12; dz <= 12; dz += 12) if (net.heights.ground(node.x + dx, node.z + dz) < MIN_RAIL - 1) wet++;
        }
        if (wet > 2) return;
        node.station = true;
        node.alongX = node.sides[E] || node.sides[W];
    }

    // ---- GATES (cube planets) ----
    // Along each edge two faces share, gates sit at the same places on both sides (worked out on the cube itself,
    // so both faces agree). Each face runs a line from one of its nodes straight out to the gate, the two lines meet
    // over the edge, and minecarts ride from one onto the other.

    /** Blocks between the gates along an edge (one in each such stretch, at a hashed place, most of the time). */
    private static final int GATE_SPACING = RailNetwork.CELL_SIZE;

    /** A gate on an edge of a face: the rail on the face's last column, and the node its line comes from. */
    public static final class Gate {
        public final int side, k, other;
        public final int x, z;
        int cx, cz;
        boolean centre, taken;
        /** True when both faces run a line to it. */
        public boolean open;

        Gate(int side, int k, int other, int x, int z) {
            this.side = side;
            this.k = k;
            this.other = other;
            this.x = x;
            this.z = z;
        }
    }

    /** Where a gate's line starts (its node), as {x, z}, from the seed alone. */
    public static int[] gateFrom(Net net, Gate gate) {
        if (gate.centre) return new int[] {net.off, 0};
        return new int[] {net.nodeX(gate.cx, gate.cz), net.nodeZ(gate.cx, gate.cz)};
    }

    /** The gates on one side of a cube face, each with its node chosen. */
    public static List<Gate> gates(Net net, int side) {
        List<Gate> none = List.of();
        if (net.layout == null || net.deep) return none;
        List<Gate> list = cached(net.key + "g" + side, () -> {
            List<Gate> mine = assign(net, side);
            if (mine.isEmpty()) return mine;
            // Open only where the face across runs a line to the same gate.
            Net across = net.sibling(mine.get(0).other);
            int back = -1;
            for (int s = 0; s < 4; s++) if (faceBeyond(net.layout, across.face, DX[s], DZ[s]) == net.face) back = s;
            List<Gate> theirs = back < 0 ? none : assign(across, back);
            for (Gate g : mine) {
                for (Gate t : theirs) if (t.k == g.k && t.taken) g.open = g.taken;
            }
            return mine;
        });
        return list == null ? none : list;
    }

    /**
     * The gates of all four sides of a face, each given the nearest node whose side is free (no line to a
     * neighbour, no earlier gate). A gate whose line would cross a line already there gets none: lines never cross.
     */
    private static List<Gate> assign(Net net, int side) {
        List<List<Gate>> all = cached(net.key + "a", () -> {
            List<List<Gate>> sides = new ArrayList<>();
            for (int s = 0; s < 4; s++) sides.add(choose(net, s));
            if (net.centreOnly()) return sides;
            // Every place a line between two nodes runs over.
            java.util.Set<Long> laid = new java.util.HashSet<>();
            int[] range = net.cellRange();
            for (int cx = range[0]; cx <= range[1]; cx++) {
                for (int cz = range[0]; cz <= range[1]; cz++) {
                    for (int e = 0; e < 2; e++) {
                        boolean east = e == 0;
                        if (!net.joined(cx, cz, east)) continue;
                        int[][] pts = path(net.nodeX(cx, cz), net.nodeZ(cx, cz), net.nodeX(east ? cx + 1 : cx, east ? cz : cz + 1),
                                net.nodeZ(east ? cx + 1 : cx, east ? cz : cz + 1), east);
                        for (int i = 1; i < pts.length - 1; i++) laid.add(spot(pts[i][0], pts[i][1]));
                    }
                }
            }
            for (int s = 0; s < 4; s++) {
                for (Gate g : sides.get(s)) {
                    if (!g.taken) continue;
                    int[][] pts = path(net.nodeX(g.cx, g.cz), net.nodeZ(g.cx, g.cz), g.x, g.z, s == E || s == W);
                    boolean clear = true;
                    for (int i = 1; i < pts.length && clear; i++) clear = !laid.contains(spot(pts[i][0], pts[i][1]));
                    if (!clear) {
                        g.taken = false;
                        continue;
                    }
                    for (int i = 1; i < pts.length; i++) laid.add(spot(pts[i][0], pts[i][1]));
                }
            }
            return sides;
        });
        return all == null ? List.of() : all.get(side);
    }

    private static long spot(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static List<Gate> choose(Net net, int side) {
        List<Gate> out = ((java.util.function.Supplier<List<Gate>>) () -> {
            List<Gate> made = new ArrayList<>();
            int other = faceBeyond(net.layout, net.face, DX[side], DZ[side]);
            if (other < 0) return made;
            for (int[] g : gatePlaces(net.worldSeed, net.layout, net.face, other)) made.add(new Gate(side, g[2], other, g[0], g[1]));
            if (net.centreOnly()) {
                if (!made.isEmpty()) {
                    made.get(0).centre = true;
                    made.get(0).taken = true;
                }
                return made;
            }
            int[] range = net.cellRange();
            java.util.Set<Long> used = new java.util.HashSet<>();
            for (Gate g : made) {
                long best = Long.MAX_VALUE;
                for (int cx = range[0]; cx <= range[1]; cx++) {
                    for (int cz = range[0]; cz <= range[1]; cz++) {
                        if (!net.exists(cx, cz) || used.contains(((long) cx << 32) ^ (cz & 0xffffffffL))) continue;
                        boolean busy = switch (side) {
                            case E -> net.joined(cx, cz, true);
                            case W -> net.joined(cx - 1, cz, true);
                            case S -> net.joined(cx, cz, false);
                            default -> net.joined(cx, cz - 1, false);
                        };
                        if (busy) continue;
                        long dx = net.localX(cx, cz) + net.off - g.x, dz = net.localZ(cx, cz) - g.z;
                        long d = dx * dx + dz * dz;
                        if (d < best) {
                            best = d;
                            g.cx = cx;
                            g.cz = cz;
                            g.taken = true;
                        }
                    }
                }
                if (g.taken) used.add(((long) g.cx << 32) ^ (g.cz & 0xffffffffL));
            }
            return made;
        }).get();
        return out;
    }

    /** The face beyond the edge of a face in a direction on its own map (+x, -x, +z or -z), or -1. */
    public static int faceBeyond(CubeLayout layout, int face, int dx, int dz) {
        int off = layout.offsetX(face);
        Vec3d c = layout.cubeOffset(face, off + dx * layout.radius + 0.5, 63.5, dz * layout.radius + 0.5);
        int best = -1;
        double most = Double.NEGATIVE_INFINITY;
        for (int g = 0; g < CubeLayout.FACES.length; g++) {
            if (!layout.sharesSeam(face, g)) continue;
            Direction n = CubeLayout.FACES[g];
            double out = c.x * n.getOffsetX() + c.y * n.getOffsetY() + c.z * n.getOffsetZ();
            if (out > most) {
                most = out;
                best = g;
            }
        }
        return best;
    }

    /**
     * The gates on the edge between two faces, as rail places on {@code face}: {x, z, index}, the rail on the face's
     * last column at the edge. Worked out along the edge on the cube itself from the two faces alone, so the other
     * face finds the same gates and its rail meets this one over the edge.
     */
    private static List<int[]> gatePlaces(long seed, CubeLayout layout, int face, int other) {
        List<int[]> out = new ArrayList<>();
        int lo = Math.min(face, other), hi = Math.max(face, other);
        Direction nlo = CubeLayout.FACES[lo], nhi = CubeLayout.FACES[hi];
        Direction nf = CubeLayout.FACES[face], ng = CubeLayout.FACES[other];
        // Along the edge.
        int ax = nlo.getOffsetY() * nhi.getOffsetZ() - nlo.getOffsetZ() * nhi.getOffsetY();
        int ay = nlo.getOffsetZ() * nhi.getOffsetX() - nlo.getOffsetX() * nhi.getOffsetZ();
        int az = nlo.getOffsetX() * nhi.getOffsetY() - nlo.getOffsetY() * nhi.getOffsetX();
        int r = layout.radius;
        int margin = 48;
        for (int k = 0; ; k++) {
            int start = -r + margin + k * GATE_SPACING;
            if (start > r - margin) break;
            long h = edgeHash(seed, lo, hi, k);
            if (Math.floorMod(h, 100) >= 70) continue;
            int span = Math.max(1, Math.min(GATE_SPACING / 2, r - margin - start));
            int t = start + (int) Math.floorMod(h >>> 8, span);
            // The rail on this face's last column, on the ground: up on this face, out toward the other.
            double cx = r * nf.getOffsetX() + (r - 1) * ng.getOffsetX() + t * ax;
            double cy = r * nf.getOffsetY() + (r - 1) * ng.getOffsetY() + t * ay;
            double cz = r * nf.getOffsetZ() + (r - 1) * ng.getOffsetZ() + t * az;
            Vec3d s = layout.fromCubeOffset(face, new Vec3d(cx, cy, cz));
            out.add(new int[] {MathHelper.floor(s.x), MathHelper.floor(s.z), k});
        }
        return out;
    }

    private static long edgeHash(long seed, int lo, int hi, int k) {
        long h = seed ^ 0x5DEECE66DL;
        h = h * 6364136223846793005L + lo * 341873128712L;
        h = h * 6364136223846793005L + hi * 132897987541L;
        h = h * 6364136223846793005L + k * 2654435761L;
        h ^= (h >>> 33); h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33); h *= 0xc4ceb9fe1a85ec53L;
        h ^= (h >>> 33);
        return h;
    }

    // ---- LINES ----

    /** A line from one node to the next (or to a gate): every rail place along it, in order, ends included. */
    public static final class Line {
        public final int n;
        public final int[] xs, zs, ys;
        /** The ground under each place (surface lines), for telling a trestle from a cutting. */
        public final int[] ground;
        public final boolean[] corner, powered, gap;
        public final boolean deep;
        public final int kind;
        public final long seed;
        /** True when the far end is a gate at the edge of a cube face (its last place is a rail, not a node). */
        public final boolean toGate;
        public final int minX, maxX, minZ, maxZ;

        Line(int[] xs, int[] zs, int[] ys, int[] ground, boolean[] corner, boolean deep, int kind, long seed, boolean toGate) {
            this.n = xs.length;
            this.xs = xs;
            this.zs = zs;
            this.ys = ys;
            this.ground = ground;
            this.corner = corner;
            this.deep = deep;
            this.kind = kind;
            this.seed = seed;
            this.toGate = toGate;
            this.powered = new boolean[this.n];
            this.gap = new boolean[this.n];
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
            for (int i = 0; i < this.n; i++) {
                x0 = Math.min(x0, xs[i]);
                x1 = Math.max(x1, xs[i]);
                z0 = Math.min(z0, zs[i]);
                z1 = Math.max(z1, zs[i]);
            }
            this.minX = x0;
            this.maxX = x1;
            this.minZ = z0;
            this.maxZ = z1;
        }

        /** True when the rail at a place slopes (it is the lower end of a step up to the next or the last place). */
        public boolean slopes(int i) {
            return (i + 1 < this.n && this.ys[i + 1] == this.ys[i] + 1) || (i > 0 && this.ys[i - 1] == this.ys[i] + 1);
        }

        /** How far above the ground the rail at a place is (0 on the ground, less in a cutting or tunnel). */
        public int above(int i) {
            return this.deep ? 0 : this.ys[i] - this.ground[i];
        }
    }

    /** The line from a cell's node to its east (or else south) neighbour, or null when they are not joined. */
    public static @Nullable Line line(Net net, int cx, int cz, boolean east) {
        if (!net.joined(cx, cz, east)) return null;
        return cached(net.key + "l" + cx + "," + cz + (east ? "e" : "s"), () -> {
            Node a = node(net, cx, cz), b = node(net, east ? cx + 1 : cx, east ? cz : cz + 1);
            if (a == null || b == null) return null;
            long seed = net.deep
                    ? RailNetwork.deepSegmentSeed(net.seed, cx, cz, east ? RailNetwork.DEEP_DIR_EAST : RailNetwork.DEEP_DIR_SOUTH)
                    : RailNetwork.segmentSeed(net.seed, cx, cz, east ? RailNetwork.DIR_EAST : RailNetwork.DIR_SOUTH);
            return build(net, a.x, a.z, a.y, a.flat(), b.x, b.z, b.y, b.flat(), east, seed, false);
        });
    }

    /** The line from a gate's node out to the gate, or null when the gate is shut. */
    public static @Nullable Line line(Net net, Gate gate) {
        if (!gate.open) return null;
        return cached(net.key + "l" + gate.side + "g" + gate.k, () -> {
            Node a = gate.centre ? centre(net) : node(net, gate.cx, gate.cz);
            if (a == null) return null;
            long seed = RailNetwork.segmentSeed(net.seed, gate.side, gate.k, 300);
            return build(net, a.x, a.z, a.y, a.flat(), gate.x, gate.z, MIN_RAIL, NODE_FLAT, gate.side == E || gate.side == W, seed, true);
        });
    }

    /** Out of one end along the main direction, a jog across halfway, and on into the other end. */
    private static int[][] path(int ax, int az, int bx, int bz, boolean alongX) {
        int a0 = alongX ? ax : az, a1 = alongX ? bx : bz;
        int c0 = alongX ? az : ax, c1 = alongX ? bz : bx;
        int mid = a0 + (a1 - a0) / 2;
        int sa = Integer.signum(a1 - a0), sc = Integer.signum(c1 - c0);
        int n = Math.abs(a1 - a0) + Math.abs(c1 - c0) + 1;
        int[][] pts = new int[n][2];
        int i = 0, a = a0, c = c0;
        pts[i++] = alongX ? new int[] {a, c} : new int[] {c, a};
        while (a != mid) {
            a += sa;
            pts[i++] = alongX ? new int[] {a, c} : new int[] {c, a};
        }
        while (c != c1) {
            c += sc;
            pts[i++] = alongX ? new int[] {a, c} : new int[] {c, a};
        }
        while (a != a1) {
            a += sa;
            pts[i++] = alongX ? new int[] {a, c} : new int[] {c, a};
        }
        return pts;
    }

    private static Line build(Net net, int ax, int az, int ay, int flatA, int bx, int bz, int by, int flatB,
                              boolean alongX, long seed, boolean toGate) {
        int[][] pts = path(ax, az, bx, bz, alongX);
        int n = pts.length;
        int[] xs = new int[n], zs = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = pts[i][0];
            zs[i] = pts[i][1];
        }
        boolean[] corner = new boolean[n];
        for (int i = 1; i < n - 1; i++) {
            corner[i] = (xs[i] - xs[i - 1] != xs[i + 1] - xs[i]) || (zs[i] - zs[i - 1] != zs[i + 1] - zs[i]);
        }

        // ---- What the line would like: a height at every place. ----
        double[] want = new double[n];
        int[] ground = new int[n];
        int kind = ROLLING;
        if (net.deep) {
            for (int i = 0; i < n; i++) want[i] = i < n / 2 ? ay : by;
        } else {
            int[] land = new int[n];
            for (int i = 0; i < n; i++) {
                ground[i] = net.heights.ground(xs[i], zs[i]);
                land[i] = Math.max(ground[i], MIN_RAIL);
            }
            double[] smooth = average(land, 16);
            int roll = (int) Math.floorMod(seed >>> 20, 100);
            kind = roll < 28 ? LOW : roll < 84 ? ROLLING : HIGH;
            if (kind == HIGH) {
                // A viaduct: level, a little above the highest ground on the way.
                double top = 0;
                for (double s : smooth) top = Math.max(top, s);
                double level = Math.max(top + 2, Math.max(ay, by) + 8);
                level = Math.min(level, Math.min(Math.min(ay, by) + 40, 126));
                if (level < Math.max(ay, by) + 5) kind = ROLLING;
                else for (int i = 0; i < n; i++) want[i] = level;
            }
            if (kind == LOW) {
                // Keeps to the valley floors, and goes through the hills between.
                for (int i = 0; i < n; i++) {
                    double low = smooth[i];
                    for (int j = Math.max(0, i - 24); j <= Math.min(n - 1, i + 24); j++) low = Math.min(low, smooth[j]);
                    want[i] = low;
                }
            } else if (kind == ROLLING) {
                System.arraycopy(smooth, 0, want, 0, n);
            }
        }

        // ---- Stretches that must be level: each end, and each curve with a block either side. ----
        // A long level stretch (a station's) gives way when the line has too little room to reach the far end.
        int room = n - Math.abs(ay - by) - 10;
        flatA = Math.max(NODE_FLAT, Math.min(flatA, room - Math.min(flatB, room / 2)));
        flatB = Math.max(NODE_FLAT, Math.min(flatB, room - flatA));
        flatA = Math.min(flatA, n / 2);
        flatB = Math.min(flatB, n - flatA);
        int[] level = new int[n];
        java.util.Arrays.fill(level, -1);
        int groups = 0;
        for (int i = 0; i < flatA; i++) level[i] = 0;
        groups = 1;
        for (int c = 1; c < n - 1; c++) {
            if (!corner[c]) continue;
            int id = level[c - 1] >= 0 ? level[c - 1] : groups++;
            for (int i = c - 1; i <= c + 1; i++) {
                if (level[i] >= 0 && level[i] != id) {
                    int old = level[i];
                    for (int j = 0; j < n; j++) if (level[j] == old) level[j] = id;
                }
                level[i] = id;
            }
        }
        int endGroup = level[n - flatB] >= 0 ? level[n - flatB] : groups++;
        for (int i = n - flatB; i < n; i++) {
            if (level[i] >= 0 && level[i] != endGroup) {
                int old = level[i];
                for (int j = 0; j < n; j++) if (level[j] == old) level[j] = endGroup;
            }
            level[i] = endGroup;
        }

        // ---- The line as steps: each level stretch one step, each other place one step. ----
        int[] stepOf = new int[n];
        int steps = 0;
        for (int i = 0; i < n; i++) {
            if (i > 0 && level[i] >= 0 && level[i] == level[i - 1]) stepOf[i] = steps - 1;
            else stepOf[i] = steps++;
        }
        double[] target = new double[steps];
        int[] size = new int[steps];
        for (int i = 0; i < n; i++) {
            target[stepOf[i]] += want[i];
            size[stepOf[i]]++;
        }
        int[] h = new int[steps];
        h[0] = ay;
        for (int k = 1; k < steps; k++) {
            double t = target[k] / size[k];
            h[k] = t > h[k - 1] + 0.6 ? h[k - 1] + 1 : t < h[k - 1] - 0.6 ? h[k - 1] - 1 : h[k - 1];
        }
        // The far end is fixed too: back from it, never more than 1 a step.
        h[steps - 1] = by;
        for (int k = steps - 2; k >= 0; k--) h[k] = MathHelper.clamp(h[k], h[k + 1] - 1, h[k + 1] + 1);
        h[0] = ay;

        int[] ys = new int[n];
        for (int i = 0; i < n; i++) ys[i] = h[stepOf[i]];
        // No pit one block long: a rail slopes one way only.
        for (int i = 1; i < n - 1; i++) {
            if (ys[i - 1] == ys[i] + 1 && ys[i + 1] == ys[i] + 1) ys[i]++;
        }

        Line line = new Line(xs, zs, ys, ground, corner, net.deep, kind, seed, toGate);
        dress(line, flatA, flatB);
        return line;
    }

    /** Boosters: powered rails up every slope and now and then on the level. And now and then a missing rail. */
    private static void dress(Line line, int flatA, int flatB) {
        int n = line.n;
        for (int i = 1; i < n - 1; i++) {
            if (line.corner[i]) continue;
            boolean slope = line.slopes(i);
            boolean level = line.ys[i - 1] == line.ys[i] && line.ys[i + 1] == line.ys[i];
            if (slope) {
                line.powered[i] = i % 3 == 0;
            } else if (level) {
                line.powered[i] = i % 24 == 12;
            }
            // A missing rail: only on level ground.
            if (level && !line.powered[i] && !line.corner[i - 1] && !line.corner[i + 1]
                    && i >= flatA + 2 && i < n - flatB - 2 && line.above(i) <= 0
                    && pointHash(line.seed, i, 1) < GAP_CHANCE && i % 24 != 11 && i % 24 != 13) {
                line.gap[i] = true;
            }
        }
    }

    private static double[] average(int[] v, int reach) {
        int n = v.length;
        long[] sum = new long[n + 1];
        for (int i = 0; i < n; i++) sum[i + 1] = sum[i] + v[i];
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - reach), b = Math.min(n - 1, i + reach);
            out[i] = (sum[b + 1] - sum[a]) / (double) (b - a + 1);
        }
        return out;
    }

    /** A hashed number from 0 to 99 for a place along a line and a purpose. */
    public static int pointHash(long segSeed, int index, int salt) {
        long h = segSeed * 6364136223846793005L
                + index * 1442695040888963407L
                + salt * 2654435761L;
        h ^= (h >>> 33); h *= 0xff51afd7ed558ccdL; h ^= (h >>> 33);
        return (int) Math.floorMod(h, 100);
    }
}
