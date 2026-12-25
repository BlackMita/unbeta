package net.unbeta.content.burnhold;

import net.minecraft.util.math.MathHelper;

/** Smooth value noise and position hashes for burnhold shapes: the same answer in every chunk. */
final class BurnNoise {

    private BurnNoise() {}

    static double hash(int x, int y, int z, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Smooth 2D noise in [0, 1], features about `scale` blocks across. */
    static double noise(double x, double z, double scale, long seed) {
        double fx = x / scale, fz = z / scale;
        int x0 = MathHelper.floor(fx), z0 = MathHelper.floor(fz);
        double tx = smooth(fx - x0), tz = smooth(fz - z0);
        double a = hash(x0, 0, z0, seed), b = hash(x0 + 1, 0, z0, seed);
        double c = hash(x0, 0, z0 + 1, seed), d = hash(x0 + 1, 0, z0 + 1, seed);
        return MathHelper.lerp(tz, MathHelper.lerp(tx, a, b), MathHelper.lerp(tx, c, d));
    }

    /** Smooth 3D noise in [0, 1]. */
    static double noise3(double x, double y, double z, double scale, long seed) {
        double fx = x / scale, fy = y / scale, fz = z / scale;
        int x0 = MathHelper.floor(fx), y0 = MathHelper.floor(fy), z0 = MathHelper.floor(fz);
        double tx = smooth(fx - x0), ty = smooth(fy - y0), tz = smooth(fz - z0);
        double c000 = hash(x0, y0, z0, seed), c100 = hash(x0 + 1, y0, z0, seed);
        double c010 = hash(x0, y0 + 1, z0, seed), c110 = hash(x0 + 1, y0 + 1, z0, seed);
        double c001 = hash(x0, y0, z0 + 1, seed), c101 = hash(x0 + 1, y0, z0 + 1, seed);
        double c011 = hash(x0, y0 + 1, z0 + 1, seed), c111 = hash(x0 + 1, y0 + 1, z0 + 1, seed);
        double a = MathHelper.lerp(tx, c000, c100), b = MathHelper.lerp(tx, c010, c110);
        double c = MathHelper.lerp(tx, c001, c101), d = MathHelper.lerp(tx, c011, c111);
        return MathHelper.lerp(tz, MathHelper.lerp(ty, a, b), MathHelper.lerp(ty, c, d));
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }
}
