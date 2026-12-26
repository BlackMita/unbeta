package net.unbeta.content.cube;

import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Where each face of the cube planet is stored in the overworld. Ported from Cubism (MIT, by Coolpick):
 * every face is stored upright, as the pyramid wedge {@code max(|lx|, |z|) <= y - centerY}, in its own
 * region along +X. A storage position maps to the cube with {@code cube = A_face * (storage - offset - C) + C},
 * where {@code C = (0, centerY, 0)} and {@code A_face} is the rotation that turns the UP face onto the face.
 * Each face is therefore an ordinary upright beta world, and the seams (the diagonals between wedges) are
 * where the faces meet with a 90 degree turn.
 */
public final class CubeLayout {

    /** Faces in storage order. UP and EAST are next to each other so that their shared edge is one seam. */
    public static final Direction[] FACES = {Direction.UP, Direction.EAST, Direction.DOWN, Direction.WEST, Direction.SOUTH, Direction.NORTH};

    /** The beta sea level and the surface of every face, in storage Y. */
    public static final int SURFACE_Y = 64;
    /**
     * Open sky above the surface that a face region is wide enough to hold, near an edge: up to the top of the
     * world (y 320), so nothing built or flying on a face ever leaves the region of its face.
     */
    public static final int OPEN_HEIGHT = 256;
    /** Bottom of the cube dimension (see dimension_type/cube_overworld.json). */
    public static final int STORAGE_MIN_Y = -128;
    /** The bedrock core's shell is this thick. */
    public static final int CORE_SHELL = 5;
    /** The full-size depth of the bedrock core below the surface. Smaller cubes get a shallower core. */
    public static final int CORE_DEPTH = 128;

    /** Blocks down the next face that are always kept loaded along an edge near a player. */
    public static final int NEIGHBOR_BAND = 24;

    public final int diameterChunks;
    public final int radius;
    public final int centerY;
    /** Distance between region centers along X; region edges are chunk-aligned. */
    public final int spacing;
    /** Depth below the surface of the top of the bedrock core, and the core's half size. */
    public final int coreDepth;
    public final int coreRadius;

    private final int[][] rotations = new int[FACES.length][];
    private final int[][][] motions = new int[FACES.length][FACES.length][];

    public CubeLayout(int diameterChunks) {
        this.diameterChunks = Math.max(CubeSizes.MIN, diameterChunks);
        this.radius = this.diameterChunks * 8;
        this.centerY = SURFACE_Y - this.radius;
        this.spacing = (Math.floorDiv(this.radius + OPEN_HEIGHT, 16) + 1) * 32;
        // A small cube keeps a thinner crust, in proportion (Cubism does the same below Tiny).
        int depth = this.radius >= 192 ? CORE_DEPTH : Math.round(CORE_DEPTH * this.radius / 192.0F);
        // The core must stay inside the storage column.
        depth = Math.min(depth, SURFACE_Y - (STORAGE_MIN_Y + CORE_SHELL + 8));
        this.coreDepth = Math.max(8, depth);
        this.coreRadius = Math.max(1, this.radius - this.coreDepth);
        for (int i = 0; i < FACES.length; i++) this.rotations[i] = rotation(FACES[i]);
        for (int from = 0; from < FACES.length; from++) {
            for (int to = 0; to < FACES.length; to++) this.motions[from][to] = computeMotion(from, to);
        }
    }

    /** Row-major 3x3 matrix of the rotation that turns the UP face onto {@code face}. */
    private static int[] rotation(Direction face) {
        return switch (face) {
            case UP -> new int[] {1, 0, 0, 0, 1, 0, 0, 0, 1};
            case DOWN -> new int[] {-1, 0, 0, 0, -1, 0, 0, 0, 1};
            case SOUTH -> new int[] {1, 0, 0, 0, 0, -1, 0, 1, 0};
            case NORTH -> new int[] {1, 0, 0, 0, 0, 1, 0, -1, 0};
            case EAST -> new int[] {0, 1, 0, -1, 0, 0, 0, 0, 1};
            case WEST -> new int[] {0, -1, 0, 1, 0, 0, 0, 0, 1};
        };
    }

    /**
     * How far a place is on the {@code face} side of the slanted line dividing {@code face} from {@code other}
     * (the line running out from their shared edge at 45 degrees): positive on {@code face}'s side, 0 on the line.
     */
    public double aheadOfSeam(int face, int other, Vec3d pos) {
        Vec3d c = this.cubeOffset(this.faceIndexAt(MathHelper.floor(pos.x)), pos.x, pos.y, pos.z);
        Direction a = FACES[face], b = FACES[other];
        return (c.x * a.getOffsetX() + c.y * a.getOffsetY() + c.z * a.getOffsetZ())
                - (c.x * b.getOffsetX() + c.y * b.getOffsetY() + c.z * b.getOffsetZ());
    }

    /** Names of the faces as players see them (lang keys unbeta.cube.face.*). */
    public static final String[] FACE_KEYS = {"top", "east", "bottom", "west", "south", "north"};

    /**
     * A storage position as a player reads it: the face, and x, y, z on that face, with 0, 0 at the middle of the
     * face and y the usual height (sea level 63). Null outside every face region.
     */
    public int[] faceCoords(double sx, double sy, double sz) {
        int x = MathHelper.floor(sx), z = MathHelper.floor(sz);
        if (!this.inRegion(x, z)) return null;
        int face = this.faceIndexAt(x);
        return new int[] {face, x - this.offsetX(face), MathHelper.floor(sy), z};
    }

    public static int indexOf(Direction face) {
        for (int i = 0; i < FACES.length; i++) if (FACES[i] == face) return i;
        throw new IllegalArgumentException(face.toString());
    }

    public int[] rotation(int face) {
        return this.rotations[face];
    }

    public int offsetX(int face) {
        return face * this.spacing;
    }

    /** Face region that contains storage X, clamped to a valid face. */
    public int faceIndexAt(int storageX) {
        return MathHelper.clamp(Math.floorDiv(storageX + this.spacing / 2, this.spacing), 0, FACES.length - 1);
    }

    /** True when the storage column lies in the region of some face. */
    public boolean inRegion(int storageX, int storageZ) {
        int index = Math.floorDiv(storageX + this.spacing / 2, this.spacing);
        return index >= 0 && index < FACES.length && Math.abs(storageZ) < this.spacing / 2;
    }

    /** True when the whole chunk lies outside every face region. */
    public boolean chunkOutside(int chunkX, int chunkZ) {
        int x0 = chunkX << 4, z0 = chunkZ << 4;
        return !inRegion(x0, z0) && !inRegion(x0 + 15, z0) && !inRegion(x0, z0 + 15) && !inRegion(x0 + 15, z0 + 15);
    }

    /**
     * Blocks past the edge of a face beyond which its region holds nothing but sky: the tallest Beta terrain and
     * trees stay below the wedge there (the ground past an edge belongs to the next face, stored elsewhere).
     */
    public static final int SKY_MARGIN = 80;

    /**
     * True when a chunk holds only air: outside every face region, or far enough past the edge of its face. Such a
     * chunk is generated empty at once, skipping all of the terrain, caves, features and structures.
     */
    public boolean skyChunk(int chunkX, int chunkZ) {
        if (this.chunkOutside(chunkX, chunkZ)) return true;
        int x0 = chunkX << 4, z0 = chunkZ << 4;
        int offset = this.offsetX(this.faceIndexAt(x0 + 8));
        int dx = Math.max(0, Math.max(x0 - offset, offset - (x0 + 15)));
        int dz = Math.max(0, Math.max(z0, -(z0 + 15)));
        return Math.max(dx, dz) > this.radius + SKY_MARGIN;
    }

    /** Writes the cube position of a storage position of the given face into {@code out}. */
    public void toCube(int face, int sx, int sy, int sz, int[] out) {
        int[] m = this.rotations[face];
        int x = sx - this.offsetX(face);
        int y = sy - this.centerY;
        out[0] = m[0] * x + m[1] * y + m[2] * sz;
        out[1] = m[3] * x + m[4] * y + m[5] * sz + this.centerY;
        out[2] = m[6] * x + m[7] * y + m[8] * sz;
    }

    /** Writes the storage position of a cube position, in the region of the given face, into {@code out}. */
    public void toStorage(int face, int cx, int cy, int cz, int[] out) {
        int[] m = this.rotations[face];
        int y = cy - this.centerY;
        int ox = m[0] * cx + m[3] * y + m[6] * cz + this.offsetX(face);
        int oy = m[1] * cx + m[4] * y + m[7] * cz + this.centerY;
        int oz = m[2] * cx + m[5] * y + m[8] * cz;
        out[0] = ox;
        out[1] = oy;
        out[2] = oz;
    }

    /** Face that owns a cube position. Ties on a diagonal go to the first axis in the order Y, X, Z. */
    public int ownerFace(int cx, int cy, int cz) {
        return dominantFace(cx, cy - this.centerY, cz);
    }

    /** Face index of the axis with the largest magnitude, with ties broken in the order Y, X, Z. */
    public static int dominantFace(double x, double y, double z) {
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        Direction face;
        if (ay >= ax && ay >= az) {
            face = y >= 0 ? Direction.UP : Direction.DOWN;
        } else if (ax >= az) {
            face = x > 0 ? Direction.EAST : Direction.WEST;
        } else {
            face = z > 0 ? Direction.SOUTH : Direction.NORTH;
        }
        return indexOf(face);
    }

    /** True when the storage position is part of the wedge of the face whose region contains it. */
    public boolean insideWedge(int sx, int sy, int sz) {
        if (!this.inRegion(sx, sz)) return false;
        int face = this.faceIndexAt(sx);
        int[] cube = new int[3];
        this.toCube(face, sx, sy, sz, cube);
        return this.ownerFace(cube[0], cube[1], cube[2]) == face;
    }

    /**
     * True when a structure with this box fits inside the wedge of one face, clear of every edge (structures do not
     * cross edges yet: CubeStructureMixin).
     */
    public boolean structureFits(net.minecraft.structure.StructureStart start) {
        // By its pieces: the game's own box has 12 blocks of padding round anything that shapes the ground.
        return net.minecraft.util.math.BlockBox.encompass(start.getChildren().stream().map(net.minecraft.structure.StructurePiece::getBoundingBox)::iterator)
                .map(this::structureFits).orElse(false);
    }

    public boolean structureFits(net.minecraft.util.math.BlockBox box) {
        CubeLayout layout = this;
        int margin = 2;
        if (!layout.inRegion(box.getMinX(), box.getMinZ()) || !layout.inRegion(box.getMaxX(), box.getMaxZ())) return false;
        int face = layout.faceIndexAt(box.getMinX());
        if (layout.faceIndexAt(box.getMaxX()) != face) return false;
        int offset = layout.offsetX(face);
        int side = Math.max(Math.max(Math.abs(box.getMinX() - offset), Math.abs(box.getMaxX() - offset)),
                Math.max(Math.abs(box.getMinZ()), Math.abs(box.getMaxZ())));
        if (side > layout.radius - margin) return false;
        // Its bottom must lie inside the wedge: deep down, a wedge is narrower than its face.
        return side + margin <= box.getMinY() - layout.centerY;
    }

    /**
     * Quick form of {@link #insideWedge}, for light: 1 when the storage position is inside the wedge of its face, 0
     * when it lies in a face region but outside the wedge (space kept by another face, stored elsewhere), -1 when it
     * is in no face region. Exact; the slower test runs only for positions right on a dividing line.
     */
    public int wedgeSide(int sx, int sy, int sz) {
        int half = this.spacing / 2;
        int index = Math.floorDiv(sx + half, this.spacing);
        if (index < 0 || index >= FACES.length || Math.abs(sz) >= half) return -1;
        int a = Math.max(Math.abs(sx - index * this.spacing), Math.abs(sz));
        int h = sy - this.centerY;
        if (h > a) return 1;
        if (h < a) return 0;
        return this.insideWedge(sx, sy, sz) ? 1 : 0;
    }

    /**
     * The lowest storage Y of a column that can be inside its wedge, give or take the tie rule on the diagonal:
     * every position at least one block above it is inside, every position one block below it is outside.
     */
    public int wedgeFloor(int sx, int sz) {
        return this.centerY + Math.max(Math.abs(sx - this.offsetX(this.faceIndexAt(sx))), Math.abs(sz));
    }

    /**
     * Writes into {@code out} where the block that a storage position stands for is stored: the position in the
     * region of the face that owns its cube position. Returns false when the position is in no region.
     */
    public boolean ownerStorage(int sx, int sy, int sz, int[] out) {
        if (!this.inRegion(sx, sz)) return false;
        this.toCube(this.faceIndexAt(sx), sx, sy, sz, out);
        this.toStorage(this.ownerFace(out[0], out[1], out[2]), out[0], out[1], out[2], out);
        return true;
    }

    /**
     * How far a continuous storage position lies past the wedge of the given face, along the face, measured from the
     * diagonal: negative inside the wedge.
     */
    public double pastWedge(int face, double x, double y, double z) {
        return Math.max(Math.abs(x - this.offsetX(face) - 0.5), Math.abs(z - 0.5)) - (y - this.centerY - 0.5);
    }

    /** The cube position (relative to the cube center) of a continuous storage position of a face. */
    public Vec3d cubeOffset(int face, double x, double y, double z) {
        int[] m = this.rotations[face];
        double lx = x - this.offsetX(face) - 0.5;
        double ly = y - this.centerY - 0.5;
        double lz = z - 0.5;
        return new Vec3d(m[0] * lx + m[1] * ly + m[2] * lz, m[3] * lx + m[4] * ly + m[5] * lz, m[6] * lx + m[7] * ly + m[8] * lz);
    }

    /** Chebyshev distance of a cube position from the cube center. */
    public int cubeLevel(int cx, int cy, int cz) {
        return Math.max(Math.abs(cx), Math.max(Math.abs(cy - this.centerY), Math.abs(cz)));
    }

    /**
     * The rigid motion {@code s_to = R s_from + t} from the storage frame of one face to that of another, for
     * continuous positions: {R (row-major, 9 values), t (3 values)}. Shared, do not change.
     */
    public int[] motion(int fromFace, int toFace) {
        return this.motions[fromFace][toFace];
    }

    /** True when two faces meet at an edge: they differ and are not opposite. */
    public boolean sharesSeam(int face, int other) {
        return other != face && FACES[face].getOpposite() != FACES[other];
    }

    /**
     * The face that a continuous storage position crosses into, or -1 while it is still in its own wedge or less
     * than {@code margin} blocks past it. The margin keeps an entity on the diagonal from crossing back and forth.
     */
    public int crossingFace(double x, double y, double z, double margin) {
        int bx = MathHelper.floor(x), bz = MathHelper.floor(z);
        if (!this.inRegion(bx, bz)) return -1;
        int face = this.faceIndexAt(bx);
        if (this.pastWedge(face, x, y, z) <= margin) return -1;
        Vec3d c = this.cubeOffset(face, x, y, z);
        int owner = dominantFace(c.x, c.y, c.z);
        return owner == face ? -1 : owner;
    }

    /** Applies the rigid motion between two faces' storage frames to a continuous position. */
    public Vec3d movePosition(int fromFace, int toFace, Vec3d p) {
        int[] m = this.motion(fromFace, toFace);
        return new Vec3d(
                m[0] * p.x + m[1] * p.y + m[2] * p.z + m[9],
                m[3] * p.x + m[4] * p.y + m[5] * p.z + m[10],
                m[6] * p.x + m[7] * p.y + m[8] * p.z + m[11]);
    }

    /** The continuous storage position, in the region of the given face, of a cube position (see cubeOffset). */
    public Vec3d fromCubeOffset(int face, Vec3d c) {
        int[] m = this.rotations[face];
        double lx = m[0] * c.x + m[3] * c.y + m[6] * c.z;
        double ly = m[1] * c.x + m[4] * c.y + m[7] * c.z;
        double lz = m[2] * c.x + m[5] * c.y + m[8] * c.z;
        return new Vec3d(lx + this.offsetX(face) + 0.5, ly + this.centerY + 0.5, lz + 0.5);
    }

    /**
     * The cube unfolded flat along the edge two faces share: a place stored on {@code from} is turned about that edge
     * into the storage frame of {@code to}, so that {@code from}'s ground carries on level past {@code to}'s edge,
     * as if the cube were opened out like a box. Used where the game needs a flat world: mobs planning a walk over
     * an edge. (The real fold is movePosition: there the next face's ground drops away from the edge.)
     */
    public Vec3d unfold(int from, int to, Vec3d p) {
        Vec3d c = this.cubeOffset(this.faceIndexAt(MathHelper.floor(p.x)), p.x, p.y, p.z);
        Direction a = FACES[from], b = FACES[to];
        double k = this.radius - 0.5;
        // Relative to a point of the shared edge (where both ground planes meet).
        double vx = c.x - k * (a.getOffsetX() + b.getOffsetX());
        double vy = c.y - k * (a.getOffsetY() + b.getOffsetY());
        double vz = c.z - k * (a.getOffsetZ() + b.getOffsetZ());
        double va = vx * a.getOffsetX() + vy * a.getOffsetY() + vz * a.getOffsetZ();
        double vb = vx * b.getOffsetX() + vy * b.getOffsetY() + vz * b.getOffsetZ();
        // A quarter turn about the edge that takes from's up to to's up: up becomes up, and "out over the edge"
        // (to's up, seen from from) becomes down.
        double ux = vx - va * a.getOffsetX() - vb * b.getOffsetX() + va * b.getOffsetX() - vb * a.getOffsetX();
        double uy = vy - va * a.getOffsetY() - vb * b.getOffsetY() + va * b.getOffsetY() - vb * a.getOffsetY();
        double uz = vz - va * a.getOffsetZ() - vb * b.getOffsetZ() + va * b.getOffsetZ() - vb * a.getOffsetZ();
        Vec3d turned = new Vec3d(ux + k * (a.getOffsetX() + b.getOffsetX()), uy + k * (a.getOffsetY() + b.getOffsetY()),
                uz + k * (a.getOffsetZ() + b.getOffsetZ()));
        return this.fromCubeOffset(to, turned);
    }

    /**
     * For a block stored on a face, the next face whose ground it stands for when that face is unfolded flat
     * beside it (see unfold): the block lies out past that face's edge. -1 when it lies over its own face.
     */
    public int unfoldedFace(int sx, int sy, int sz) {
        return this.unfoldedFace(sx, sy, sz, true);
    }

    /**
     * As {@link #unfoldedFace(int, int, int)}; with {@code corner} false, the column right on the edge (the cube's
     * corner, which the unfolding shows as the first column of the next face) does not count.
     */
    public int unfoldedFace(int sx, int sy, int sz, boolean corner) {
        if (!this.inRegion(sx, sz)) return -1;
        int face = this.faceIndexAt(sx);
        Vec3d c = this.cubeOffset(face, sx + 0.5, sy + 0.5, sz + 0.5);
        Direction own = FACES[face];
        int best = -1;
        double most = corner ? this.radius - 1.0 : this.radius;
        for (int g = 0; g < FACES.length; g++) {
            if (!this.sharesSeam(face, g)) continue;
            Direction o = FACES[g];
            double out = c.x * o.getOffsetX() + c.y * o.getOffsetY() + c.z * o.getOffsetZ();
            if (out > most) {
                most = out;
                best = g;
            }
        }
        return best;
    }

    /** Turns a direction (a velocity, a look) from one face's storage frame into another's. */
    public Vec3d turnVector(int fromFace, int toFace, Vec3d v) {
        int[] m = this.motion(fromFace, toFace);
        return new Vec3d(
                m[0] * v.x + m[1] * v.y + m[2] * v.z,
                m[3] * v.x + m[4] * v.y + m[5] * v.z,
                m[6] * v.x + m[7] * v.y + m[8] * v.z);
    }

    /** Turns a block direction from one face's storage frame into another's. */
    public Direction turnDirection(int fromFace, int toFace, Direction d) {
        int[] m = this.motion(fromFace, toFace);
        int x = d.getOffsetX(), y = d.getOffsetY(), z = d.getOffsetZ();
        Direction out = Direction.fromVector(m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z);
        return out == null ? d : out;
    }

    /** A direction in the storage frame of a face, as a direction of the cube (the frame of the top face). */
    public Direction cubeDirection(int face, Direction d) {
        int[] m = this.rotations[face];
        int x = d.getOffsetX(), y = d.getOffsetY(), z = d.getOffsetZ();
        Direction out = Direction.fromVector(m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z);
        return out == null ? d : out;
    }

    /** A direction of the cube, as a direction in the storage frame of a face (the reverse of cubeDirection). */
    public Direction storageDirection(int face, Direction c) {
        int[] m = this.rotations[face];
        int x = c.getOffsetX(), y = c.getOffsetY(), z = c.getOffsetZ();
        Direction out = Direction.fromVector(m[0] * x + m[3] * y + m[6] * z, m[1] * x + m[4] * y + m[7] * z, m[2] * x + m[5] * y + m[8] * z);
        return out == null ? c : out;
    }

    /** Half the width of a face region, less a margin: an entity is kept inside it. */
    public double regionLimit() {
        return this.spacing / 2.0 - 4.0;
    }

    /**
     * The chunks of the other faces near a viewer at a storage position: a chunk counts when the viewer could walk to
     * it within {@code viewDistance} chunks, over the shared edge. (After Cubism's collectNeighborChunks.)
     */
    public void collectNeighborChunks(int sx, int sy, int sz, int viewDistance, it.unimi.dsi.fastutil.longs.LongSet out) {
        if (!this.inRegion(sx, sz)) return;
        int face = this.faceIndexAt(sx);
        int[] cube = new int[3];
        this.toCube(face, sx, sy, sz, cube);
        int[] viewer = new int[3];
        int reach = viewDistance * 16;
        int half = this.spacing / 2;
        // The cube's ground is one surface: the faces next to the viewer's are loaded as far as the viewer could walk
        // within the reach, over the shared edge (the distance on the cube unfolded flat), just as on the viewer's own
        // face. So everything near, on whichever face, is there and alive, not only what can be seen from here.
        Direction own = FACES[face];
        double px = cube[0], py = cube[1] - this.centerY, pz = cube[2];
        for (int g = 0; g < FACES.length; g++) {
            if (g == face || FACES[g] == own.getOpposite()) continue;
            Direction other = FACES[g];
            double toEdge = Math.max(0.0, this.radius - (px * other.getOffsetX() + py * other.getOffsetY() + pz * other.getOffsetZ()));
            if (toEdge > reach) continue;
            // Searched around the point of the edge nearest the viewer (the viewer brought down to their own
            // ground first: from high up, the next face is still as far to walk).
            double h = px * own.getOffsetX() + py * own.getOffsetY() + pz * own.getOffsetZ() - this.radius;
            this.toStorage(g, (int) Math.round(cube[0] - h * own.getOffsetX()), (int) Math.round(cube[1] - h * own.getOffsetY()),
                    (int) Math.round(cube[2] - h * own.getOffsetZ()), viewer);
            int offset = this.offsetX(g);
            int minChunkX = Math.floorDiv(Math.max(viewer[0] - reach - 16, offset - half), 16);
            int maxChunkX = Math.floorDiv(Math.min(viewer[0] + reach + 16, offset + half - 1), 16);
            int minChunkZ = Math.floorDiv(Math.max(viewer[2] - reach - 16, -half), 16);
            int maxChunkZ = Math.floorDiv(Math.min(viewer[2] + reach + 16, half - 1), 16);
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                    int midX = chunkX * 16 + 8, midZ = chunkZ * 16 + 8;
                    // Only the ground of the face and a chunk around it: the rest of a region is sky.
                    if (Math.max(Math.abs(midX - offset), Math.abs(midZ)) > this.radius + 16) continue;
                    if (this.walkDistance(sx, sy, sz, chunkX, chunkZ) <= reach) out.add(net.minecraft.util.math.ChunkPos.toLong(chunkX, chunkZ));
                }
            }
            // Where the viewer would land on crossing to this face, if that is near: those chunks must be there
            // before the crossing (it waits for them), wherever they are, even high above the face.
            double aheadOfSeam = (px * own.getOffsetX() + py * own.getOffsetY() + pz * own.getOffsetZ())
                    - (px * other.getOffsetX() + py * other.getOffsetY() + pz * other.getOffsetZ());
            if (aheadOfSeam < LANDING_REACH) {
                Vec3d land = this.movePosition(face, g, new Vec3d(sx + 0.5, sy, sz + 0.5));
                int lx = MathHelper.floor(land.x) >> 4, lz = MathHelper.floor(land.z) >> 4;
                for (int lx2 = -1; lx2 <= 1; lx2++) {
                    for (int lz2 = -1; lz2 <= 1; lz2++) {
                        if (this.inRegion((lx + lx2) * 16 + 8, (lz + lz2) * 16 + 8)) out.add(net.minecraft.util.math.ChunkPos.toLong(lx + lx2, lz + lz2));
                    }
                }
            }
        }
    }

    /**
     * About how far apart two storage columns are over the planet's surface: exact on one face; across faces, the
     * angle between them seen from the planet's middle, on a round planet of the same girth (a cube's way round, 8
     * radii, makes a circle of radius 4R/pi). For telling the nearest of several places, and showing how far.
     */
    public double surfaceDistance(int x1, int z1, int x2, int z2) {
        if (!this.inRegion(x1, z1) || !this.inRegion(x2, z2)) return Math.hypot(x1 - x2, z1 - z2);
        int f1 = this.faceIndexAt(x1), f2 = this.faceIndexAt(x2);
        if (f1 == f2) return Math.hypot(x1 - x2, z1 - z2);
        int[] a = new int[3], b = new int[3];
        this.toCube(f1, x1, SURFACE_Y, z1, a);
        this.toCube(f2, x2, SURFACE_Y, z2, b);
        double ax = a[0], ay = a[1] - this.centerY, az = a[2], bx = b[0], by = b[1] - this.centerY, bz = b[2];
        double cos = (ax * bx + ay * by + az * bz) / (Math.sqrt(ax * ax + ay * ay + az * az) * Math.sqrt(bx * bx + by * by + bz * bz));
        return Math.acos(Math.max(-1.0, Math.min(1.0, cos))) * 4.0 * this.radius / Math.PI;
    }

    /**
     * How far a viewer at a storage position would walk, over the shared edge, to the middle of a chunk on a face
     * next to theirs (the cube unfolded flat; a chunk's own half-width taken off). Infinite for any other chunk.
     */
    public double walkDistance(int sx, int sy, int sz, int chunkX, int chunkZ) {
        if (!this.inRegion(sx, sz)) return Double.POSITIVE_INFINITY;
        int midX = chunkX * 16 + 8, midZ = chunkZ * 16 + 8;
        if (!this.inRegion(midX, midZ)) return Double.POSITIVE_INFINITY;
        int face = this.faceIndexAt(sx), g = this.faceIndexAt(midX);
        Direction own = FACES[face], other = FACES[g];
        if (g == face || other == own.getOpposite()) return Double.POSITIVE_INFINITY;
        int[] cube = new int[3];
        this.toCube(face, sx, sy, sz, cube);
        double px = cube[0], py = cube[1] - this.centerY, pz = cube[2];
        int ax = own.getOffsetY() * other.getOffsetZ() - own.getOffsetZ() * other.getOffsetY();
        int ay = own.getOffsetZ() * other.getOffsetX() - own.getOffsetX() * other.getOffsetZ();
        int az = own.getOffsetX() * other.getOffsetY() - own.getOffsetY() * other.getOffsetX();
        double toEdge = Math.max(0.0, this.radius - (px * other.getOffsetX() + py * other.getOffsetY() + pz * other.getOffsetZ()));
        this.toCube(g, midX, SURFACE_Y, midZ, cube);
        double gx = cube[0], gy = cube[1] - this.centerY, gz = cube[2];
        double down = Math.max(0.0, this.radius - (gx * own.getOffsetX() + gy * own.getOffsetY() + gz * own.getOffsetZ()) - 8);
        double side = Math.max(0.0, Math.abs((gx - px) * ax + (gy - py) * ay + (gz - pz) * az) - 8);
        double walk = toEdge + down;
        return Math.sqrt(walk * walk + side * side);
    }

    /** Blocks before an edge from which the chunks where a crossing lands are loaded. */
    public static final int LANDING_REACH = 32;

    private int[] computeMotion(int fromFace, int toFace) {
        int[] a = this.rotations[toFace];
        int[] b = this.rotations[fromFace];
        int[] m = new int[12];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                int sum = 0;
                for (int k = 0; k < 3; k++) sum += a[k * 3 + i] * b[k * 3 + j];
                m[i * 3 + j] = sum;
            }
        }
        int[] from = {this.offsetX(fromFace), this.centerY, 0};
        int[] to = {this.offsetX(toFace), this.centerY, 0};
        for (int i = 0; i < 3; i++) {
            int t = to[i];
            int rowSum = 0;
            for (int j = 0; j < 3; j++) {
                t -= m[i * 3 + j] * from[j];
                rowSum += m[i * 3 + j];
            }
            m[9 + i] = rowSum < 0 ? t + 1 : t;
        }
        return m;
    }
}
