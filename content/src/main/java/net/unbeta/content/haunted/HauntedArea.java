package net.unbeta.content.haunted;

import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The ground a Haunted Village holds: a line drawn tight around its buildings and paths (edge: x, z of each corner, in
 * turn, bulging nowhere inward), and how strongly it is felt at a place. Shared by server and client.
 */
public record HauntedArea(int minY, int maxY, int[] edge) {

    /** Blocks past its edge over which it fades away. */
    public static final int FADE = 14;
    /** Underground it is felt this far below the lowest ground, and is gone this much deeper; likewise far overhead. */
    private static final int BELOW = 12, BELOW_FADE = 12, ABOVE = 80, ABOVE_FADE = 40;

    private static final Map<StructureStart, HauntedArea> KNOWN = Collections.synchronizedMap(new WeakHashMap<>());

    public static HauntedArea of(StructureStart start) {
        return KNOWN.computeIfAbsent(start, s -> {
            List<int[]> corners = new ArrayList<>();
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (StructurePiece p : s.getChildren()) {
                BlockBox b = p.getBoundingBox();
                low = Math.min(low, b.getMinY());
                high = Math.max(high, b.getMaxY());
                for (int x : new int[] {b.getMinX(), b.getMaxX() + 1}) for (int z : new int[] {b.getMinZ(), b.getMaxZ() + 1}) corners.add(new int[] {x, z});
            }
            return new HauntedArea(low, high, hull(corners));
        });
    }

    /** A plain square of ground (for a Stalker with no village). */
    static HauntedArea square(int x, int z, int r) {
        return new HauntedArea(-64, 320, new int[] {x - r, z - r, x + r, z - r, x + r, z + r, x - r, z + r});
    }

    /** The outline around all these corners, counterclockwise. */
    private static int[] hull(List<int[]> points) {
        points.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        List<int[]> out = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            int from = out.size();
            for (int[] p : points) {
                while (out.size() >= from + 2 && cross(out.get(out.size() - 2), out.get(out.size() - 1), p) <= 0) out.remove(out.size() - 1);
                out.add(p);
            }
            out.remove(out.size() - 1);
            Collections.reverse(points);
        }
        int[] flat = new int[out.size() * 2];
        for (int i = 0; i < out.size(); i++) {
            flat[i * 2] = out.get(i)[0];
            flat[i * 2 + 1] = out.get(i)[1];
        }
        return flat;
    }

    private static long cross(int[] o, int[] a, int[] b) {
        return (long) (a[0] - o[0]) * (b[1] - o[1]) - (long) (a[1] - o[1]) * (b[0] - o[0]);
    }

    /** Blocks in from its edge, seen from above; past the edge, blocks out from it, as less than 0. */
    public double depth(double x, double z) {
        int n = this.edge.length / 2;
        double in = Double.MAX_VALUE, out = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double ax = this.edge[i * 2], az = this.edge[i * 2 + 1], dx = this.edge[j * 2] - ax, dz = this.edge[j * 2 + 1] - az;
            double len = dx * dx + dz * dz;
            in = Math.min(in, (dx * (z - az) - dz * (x - ax)) / Math.sqrt(len));
            double t = MathHelper.clamp(((x - ax) * dx + (z - az) * dz) / len, 0, 1), ex = ax + dx * t - x, ez = az + dz * t - z;
            out = Math.min(out, ex * ex + ez * ez);
        }
        return in >= 0 ? in : -Math.sqrt(out);
    }

    /** Blocks past its edge; 0 inside. */
    public double outside(double x, double z) {
        return Math.max(0, -this.depth(x, z));
    }

    /** 1 at its own height, down to 0 deep below or far above. */
    public float height(double y) {
        if (y < this.minY - BELOW) return (float) MathHelper.clamp(1 - (this.minY - BELOW - y) / BELOW_FADE, 0, 1);
        if (y > this.maxY + ABOVE) return (float) MathHelper.clamp(1 - (y - this.maxY - ABOVE) / ABOVE_FADE, 0, 1);
        return 1;
    }

    /** True inside its edge, neither deep underground nor far overhead. */
    public boolean contains(double x, double y, double z) {
        return this.outside(x, z) <= 0 && this.height(y) >= 0.5F;
    }

    /** How strongly it is felt here: 1 inside, 0 at {@link #FADE} blocks away. */
    public float strength(double x, double y, double z) {
        return (float) MathHelper.clamp(1 - this.outside(x, z) / FADE, 0, 1) * this.height(y);
    }

    /** {least x, least z, most x, most z} of it. */
    public int[] bounds() {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int i = 0; i < this.edge.length; i += 2) {
            b[0] = Math.min(b[0], this.edge[i]);
            b[1] = Math.min(b[1], this.edge[i + 1]);
            b[2] = Math.max(b[2], this.edge[i]);
            b[3] = Math.max(b[3], this.edge[i + 1]);
        }
        return b;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof HauntedArea a && a.minY == this.minY && a.maxY == this.maxY && Arrays.equals(a.edge, this.edge);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(this.edge);
    }
}
