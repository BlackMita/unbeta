package net.unbeta.content.cube;

/**
 * The Ocean World planet type: the beta terrain sunk under the sea everywhere but on scattered islands (and, on some
 * planets, one big land about one side). Worked out from the spot on the cube itself, so coasts carry on over the edges.
 */
public final class OceanWorld {

    private OceanWorld() {}

    /** What the terrain's density drops by out at sea: a floor some 25 blocks down, never a bottomless hole. */
    private static final double SINK = Double.parseDouble(System.getProperty("unbeta.ocean.sink", "95"));

    /** What Moderner Beta adds to its density at a storage column. */
    public static double densityOffset(double x, double z) {
        CubeLayout layout = CubePresets.layout();
        if (layout == null || !layout.inRegion((int) Math.floor(x), (int) Math.floor(z))) return 0;
        double[] p = CubePresets.direction(layout, (int) Math.floor(x), (int) Math.floor(z));
        double t = sea(p, layout.radius, CubePresets.seed());
        return -SINK * t;
    }

    /** 0 on an island, 1 out at sea. p: the way out from the planet's middle, length 1. */
    static double sea(double[] p, double radius, long seed) {
        double r = radius * 1.15;
        // Big stretches: where the islands lie thick and where there are none at all.
        double wide = noise(p, r / 420.0, seed ^ 0x51L), near = noise(p, r / 130.0, seed ^ 0x52L), fine = noise(p, r / 45.0, seed ^ 0x53L);
        double land = near * 0.62 + wide * 0.28 + fine * 0.10;
        // Two planets in five have one great land as well, somewhere.
        if (hash(3, 1, 4, seed) < 0.4) {
            double a = hash(1, 5, 9, seed) * Math.PI * 2, y = hash(2, 6, 5, seed) * 2 - 1, f = Math.sqrt(1 - y * y);
            double dot = p[0] * Math.cos(a) * f + p[1] * y + p[2] * Math.sin(a) * f;
            land += 0.30 * smooth(clamp((dot - 0.72) / 0.16));
        }
        return 1 - smooth(clamp((land - 0.60) / 0.05));
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double hash(int x, int y, int z, long seed) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise from 0 to 1 over the planet, features about 1/freq of its radius across. */
    private static double noise(double[] p, double freq, long seed) {
        double fx = p[0] * freq + 100, fy = p[1] * freq + 100, fz = p[2] * freq + 100;
        int x = (int) Math.floor(fx), y = (int) Math.floor(fy), z = (int) Math.floor(fz);
        double tx = smooth(fx - x), ty = smooth(fy - y), tz = smooth(fz - z), out = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2 & 1;
            out += hash(x + dx, y + dy, z + dz, seed) * (dx == 1 ? tx : 1 - tx) * (dy == 1 ? ty : 1 - ty) * (dz == 1 ? tz : 1 - tz);
        }
        return out;
    }
}
