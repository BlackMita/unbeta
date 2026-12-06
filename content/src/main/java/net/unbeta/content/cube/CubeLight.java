package net.unbeta.content.cube;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkProvider;
import org.jetbrains.annotations.Nullable;

/**
 * Light on the cube planet. The game spreads light from block to block, one step at a time, in the storage frame
 * of a face. At the slanted line dividing two faces the next block over is not stored next door: the space past the
 * line belongs to the other face, kept in its own region, and the region here holds only empty air there. Unchanged,
 * light stopped at every edge (a torch lit one side only), and that empty air, open to the sky, shone into caves and
 * tunnels near the edges.
 *
 * <p>Here a step of light that leaves its face's own space goes to where that block really is, on the next face,
 * turned into that face's frame; so light runs over edges as it does anywhere else, both ways. Steps that start in the
 * empty space go nowhere, so it lights nothing. (The light engine is single-threaded per world, so the turned step is
 * kept in a small per-engine object.)
 */
public final class CubeLight {

    private CubeLight() {}

    /** A position the light engine never has a section for: a step sent here is dropped. */
    public static final long NOWHERE = BlockPos.asLong(0, 2000, 0);

    /** What one light engine needs between a step and the steps after it. */
    public static final class Step {
        /** The direction of the last step, as the block it reached sees it (its own face's frame). */
        public Direction turned;
        /** True when the last step went over an edge. */
        public boolean crossed;
        private final int[] a = new int[3];
        private final int[] b = new int[3];
    }

    public static @Nullable CubeLayout layoutOf(ChunkProvider provider) {
        BlockView view = provider.getWorld();
        return view instanceof World world ? Cube.of(world) : null;
    }

    /** The block one step from {@code pos} in direction {@code d}, wherever it is really stored. */
    public static long step(@Nullable CubeLayout layout, Step st, long pos, Direction d) {
        long next = BlockPos.offset(pos, d);
        st.turned = d;
        st.crossed = false;
        if (layout == null) return next;
        int px = BlockPos.unpackLongX(pos), py = BlockPos.unpackLongY(pos), pz = BlockPos.unpackLongZ(pos);
        int from = layout.wedgeSide(px, py, pz);
        if (from < 0) return next;
        // The empty space outside a face lights nothing.
        if (from == 0) return NOWHERE;
        int nx = px + d.getOffsetX(), ny = py + d.getOffsetY(), nz = pz + d.getOffsetZ();
        if (layout.wedgeSide(nx, ny, nz) != 0) return next;
        // Over the line: the block there is kept by the face that owns it.
        int face = layout.faceIndexAt(px);
        if (!layout.ownerStorage(nx, ny, nz, st.a)) return NOWHERE;
        int owner = layout.faceIndexAt(st.a[0]);
        if (owner == face) return NOWHERE;
        // Which way the step goes as that face sees it: from where this block sits in its frame to the block.
        layout.toCube(face, px, py, pz, st.b);
        layout.toStorage(owner, st.b[0], st.b[1], st.b[2], st.b);
        Direction turned = Direction.fromVector(st.a[0] - st.b[0], st.a[1] - st.b[1], st.a[2] - st.b[2]);
        if (turned == null) return NOWHERE;
        st.turned = turned;
        st.crossed = true;
        return BlockPos.asLong(st.a[0], st.a[1], st.a[2]);
    }

    /** What a light engine offers for {@link #pushEdges}. */
    public interface Engine {
        boolean hasSection(long sectionPos);

        int level(long pos);

        /** Spreads the light of {@code pos} (at {@code level}) to all sides again. */
        void spread(long pos, int level);
    }

    /**
     * After a chunk is lit: light already on the far side of an edge is spread into it, and its own light near the
     * edges spread over them. (The game spreads light into a chunk from the chunks stored beside it; the blocks over
     * an edge are stored elsewhere, so they are asked here.)
     */
    public static void pushEdges(CubeLayout layout, Step st, ChunkPos chunk, int bottomY, int topY, Engine engine) {
        int x0 = chunk.getStartX(), z0 = chunk.getStartZ();
        if (layout.wedgeSide(x0 + 8, 0, z0 + 8) < 0) return;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                if (!layout.inRegion(x, z)) continue;
                int floor = layout.wedgeFloor(x, z);
                // The edge of the face's space runs along its floor: the lowest blocks of each column inside it.
                for (int y = Math.max(bottomY, floor - 1); y <= Math.min(topY - 1, floor + 1); y++) {
                    if (layout.wedgeSide(x, y, z) != 1) continue;
                    long pos = BlockPos.asLong(x, y, z);
                    boolean edge = false;
                    for (Direction d : Direction.values()) {
                        long other = step(layout, st, pos, d);
                        if (!st.crossed) continue;
                        edge = true;
                        if (!engine.hasSection(net.minecraft.util.math.ChunkSectionPos.fromBlockPos(other))) continue;
                        int level = engine.level(other);
                        if (level > 1) engine.spread(other, level);
                    }
                    if (edge && engine.hasSection(net.minecraft.util.math.ChunkSectionPos.fromBlockPos(pos))) {
                        int level = engine.level(pos);
                        if (level > 1) engine.spread(pos, level);
                    }
                }
            }
        }
    }

    /**
     * True when light over an edge can reach into a chunk: the slanted line where its face's space ends passes
     * within 16 blocks of the chunk's height range.
     */
    public static boolean nearEdge(CubeLayout layout, ChunkPos chunk, int bottomY, int topY) {
        int x0 = chunk.getStartX(), z0 = chunk.getStartZ();
        if (!layout.inRegion(x0 + 8, z0 + 8)) return false;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int i = 0; i < 4; i++) {
            int f = layout.wedgeFloor(x0 + (i & 1) * 15, z0 + (i >> 1) * 15);
            lo = Math.min(lo, f);
            hi = Math.max(hi, f);
        }
        // The lowest floor may lie inside the chunk (where it holds the middle of the face).
        lo -= 16;
        return hi >= bottomY - 16 && lo <= topY + 16;
    }
}
