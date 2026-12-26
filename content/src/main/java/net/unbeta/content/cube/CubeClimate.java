package net.unbeta.content.cube;

import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * The beta climate of a cube planet. Each face has the climate of its own storage region, and within
 * {@link CubeTerrain#BLEND} blocks of an edge the climates of the faces that meet there are mixed, read at the same
 * point of the cube's surface, so biomes and snow carry on over the edge. The climate value is Moderner Beta's
 * {@code Clime} record, handled here by reflection, as Unbeta is not compiled against Moderner Beta.
 */
public final class CubeClimate {

    private CubeClimate() {}

    private static final ThreadLocal<Boolean> RAW = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile boolean ready;
    private static MethodHandle make, temp, rain, weird;
    private static Method sampleNoise;

    private static boolean init(Object sampler) {
        if (ready) return true;
        synchronized (CubeClimate.class) {
            if (ready) return true;
            try {
                Class<?> clime = Class.forName("mod.bluestaggo.modernerbeta.api.world.biome.climate.Clime");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                make = lookup.findConstructor(clime, MethodType.methodType(void.class, double.class, double.class, double.class));
                temp = lookup.findVirtual(clime, "temp", MethodType.methodType(double.class));
                rain = lookup.findVirtual(clime, "rain", MethodType.methodType(double.class));
                weird = lookup.findVirtual(clime, "weird", MethodType.methodType(double.class));
                Method m = sampler.getClass().getDeclaredMethod("sampleNoise", int.class, int.class);
                m.setAccessible(true);
                sampleNoise = m;
                ready = true;
            } catch (Throwable t) {
                org.slf4j.LoggerFactory.getLogger("Unbeta Cube").error("Can't mix the beta climate across cube edges", t);
                return false;
            }
        }
        return true;
    }

    /**
     * A face's own climate at a storage column, pulled toward the realm of its planet type (CubePresets); the
     * same climate when the face has none.
     */
    public static Object realm(Object sampler, Object clime, int x, int z) {
        if (CubePresets.current() == CubePresets.Preset.BANDS && init(sampler)) {
            try {
                return make.invoke(CubePresets.bandTemp((double) temp.invoke(clime), x, z), (double) rain.invoke(clime), (double) weird.invoke(clime));
            } catch (Throwable e) {
                return clime;
            }
        }
        CubePresets.Realm realm = CubePresets.realmAt(x, z);
        if (realm == CubePresets.Realm.NORMAL || !init(sampler)) return clime;
        try {
            return make.invoke(realm.temp((double) temp.invoke(clime)), realm.rain((double) rain.invoke(clime)), (double) weird.invoke(clime));
        } catch (Throwable e) {
            return clime;
        }
    }

    /**
     * The mixed climate at a storage column, or null when the column is far from every edge (then the face's own
     * climate stands).
     */
    public static @Nullable Object blended(Object sampler, int x, int z) {
        CubeLayout layout = Cube.layout();
        if (layout == null || RAW.get() || !layout.inRegion(x, z)) return null;
        int face = layout.faceIndexAt(x);
        int side = Math.max(Math.abs(x - layout.offsetX(face)), Math.abs(z));
        // The climate is read on the surface of the cube.
        int up = layout.radius;
        if (up - side >= CubeTerrain.BLEND) return null;
        if (!init(sampler)) return null;
        int[] cube = new int[3];
        layout.toCube(face, x, CubeLayout.SURFACE_Y, z, cube);
        int[] rel = {cube[0], cube[1] - layout.centerY, cube[2]};
        int largest = Math.max(Math.abs(rel[0]), Math.max(Math.abs(rel[1]), Math.abs(rel[2])));
        int[] storage = new int[3];
        double t = 0, r = 0, w = 0;
        int weights = 0;
        RAW.set(Boolean.TRUE);
        try {
            for (int axis = 0; axis < 3; axis++) {
                int weight = CubeTerrain.BLEND - (largest - Math.abs(rel[axis]));
                if (weight <= 0) continue;
                Direction dir = Direction.from(Direction.Axis.VALUES[axis],
                        rel[axis] >= 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
                int g = CubeLayout.indexOf(dir);
                layout.toStorage(g, cube[0], cube[1], cube[2], storage);
                Object c = sampleNoise.invoke(sampler, storage[0], storage[2]);
                t += weight * (double) temp.invoke(c);
                r += weight * (double) rain.invoke(c);
                w += weight * (double) weird.invoke(c);
                weights += weight;
            }
            if (weights == 0) return null;
            return make.invoke(t / weights, r / weights, w / weights);
        } catch (Throwable e) {
            return null;
        } finally {
            RAW.set(Boolean.FALSE);
        }
    }
}
