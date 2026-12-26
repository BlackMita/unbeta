package net.unbeta.content.cube;

import org.jetbrains.annotations.Nullable;

/**
 * Planet types: each face of a cube planet can have a climate of its own (frozen, desert, jungle...). The beta
 * climate of the face is pulled toward the realm's temperature and rainfall, keeping some of its own variety, so a
 * frozen face still has tundra, ice desert and taiga in places; and since faces are mixed near the edges
 * (CubeClimate), one realm runs into the next over a few blocks. Chosen in Customize Planet, kept as a game rule.
 */
public final class CubePresets {

    private CubePresets() {}

    /** A climate for a face: where its temperature and rainfall sit, and how much of the face's own variety is kept. */
    public enum Realm {
        // Beta picks a biome from temperature and (rainfall x temperature): plains and jungle need the very warmest
        // climates, swamps warm-but-not-hot wet ones, taiga cool wet ones. Each realm keeps a little of the face's own
        // variety, so its neighbours turn up here and there.
        NORMAL(-1, -1, 1, 1),
        FROZEN(0.14, 0.7, 0.3, 0.6),
        DESERT(0.97, 0.07, 0.14, 0.12),
        JUNGLE(0.995, 1.0, 0.02, 0.06),
        SWAMP(0.62, 0.97, 0.12, 0.08),
        TAIGA(0.36, 0.82, 0.18, 0.25),
        PLAINS(0.985, 0.36, 0.04, 0.14);

        final double temp, rain, keepTemp, keepRain;

        Realm(double temp, double rain, double keepTemp, double keepRain) {
            this.temp = temp;
            this.rain = rain;
            this.keepTemp = keepTemp;
            this.keepRain = keepRain;
        }

        double temp(double t) {
            return this == NORMAL ? t : clamp(this.temp + (t - 0.5) * this.keepTemp);
        }

        double rain(double r) {
            return this == NORMAL ? r : clamp(this.rain + (r - 0.5) * this.keepRain);
        }

        private static double clamp(double v) {
            return Math.max(0.0, Math.min(1.0, v));
        }
    }

    /** The planet types, in the order of the game rule's number (only ever add at the end). Faces: up, east, down, west, south, north. */
    public enum Preset {
        NORMAL("normal", Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL),
        SIX_REALMS("six_realms", Realm.PLAINS, Realm.JUNGLE, Realm.SWAMP, Realm.TAIGA, Realm.DESERT, Realm.FROZEN),
        ICE("ice", Realm.FROZEN, Realm.FROZEN, Realm.FROZEN, Realm.FROZEN, Realm.FROZEN, Realm.FROZEN),
        DESERT("desert", Realm.DESERT, Realm.DESERT, Realm.DESERT, Realm.DESERT, Realm.DESERT, Realm.DESERT),
        JUNGLE("jungle", Realm.JUNGLE, Realm.JUNGLE, Realm.JUNGLE, Realm.JUNGLE, Realm.JUNGLE, Realm.JUNGLE),
        POLAR("polar", Realm.FROZEN, Realm.NORMAL, Realm.FROZEN, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL),
        /** Hot round the middle, colder and colder toward the Top and Bottom faces. */
        BANDS("bands", Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL),
        /** Open sea with scattered islands (OceanWorld). */
        OCEAN("ocean", Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL);

        /** These need a planet this many chunks wide, for the climates and the open sea to have room. */
        public static final int LARGE = 80;

        public boolean fits(int chunks) {
            return chunks >= LARGE || this != BANDS && this != OCEAN;
        }

        public final String id;
        final Realm[] faces;

        Preset(String id, Realm... faces) {
            this.id = id;
            this.faces = faces;
        }

        public static Preset byIndex(int i) {
            Preset[] all = values();
            return i >= 0 && i < all.length ? all[i] : NORMAL;
        }

        public Realm realm(int face) {
            return this.faces[face];
        }
    }

    private static volatile Preset preset = Preset.NORMAL;

    /** For the preview (Customize Planet, before the world exists): the planet whose climate this thread works out. */
    private record Context(CubeLayout layout, Preset preset) {}

    private static final ThreadLocal<Context> PREVIEW = new ThreadLocal<>();

    public static void set(Preset p) {
        preset = p == null ? Preset.NORMAL : p;
    }

    private static volatile long seed;
    private static final ThreadLocal<Long> PREVIEW_SEED = new ThreadLocal<>();

    /** The world's seed (or, on a thread previewing a planet, that planet's). */
    public static long seed() {
        Long s = PREVIEW.get() != null ? PREVIEW_SEED.get() : null;
        return s != null ? s : seed;
    }

    public static void seed(long s) {
        if (PREVIEW.get() != null) PREVIEW_SEED.set(s);
        else seed = s;
    }

    public static @Nullable CubeLayout layout() {
        Context c = PREVIEW.get();
        return c != null ? c.layout : Cube.layout();
    }

    /** Which way a storage column lies from the planet's middle: x, y (up is the Top face), z, of length 1. */
    static double[] direction(CubeLayout layout, int x, int z) {
        int[] cube = new int[3];
        layout.toCube(layout.faceIndexAt(x), x, CubeLayout.SURFACE_Y, z, cube);
        double dx = cube[0], dy = cube[1] - layout.centerY, dz = cube[2], n = Math.max(1, Math.sqrt(dx * dx + dy * dy + dz * dz));
        return new double[] {dx / n, dy / n, dz / n};
    }

    private static final double[][] BAND = {{0, 1.0}, {0.3, 0.98}, {0.45, 0.84}, {0.6, 0.6}, {0.72, 0.38}, {0.85, 0.1}, {1.0, 0.0}};

    /** Pole to Pole: the temperature at a storage column, from how far it lies toward a pole. */
    static double bandTemp(double own, int x, int z) {
        CubeLayout layout = layout();
        if (layout == null || !layout.inRegion(x, z)) return own;
        double s = Math.abs(direction(layout, x, z)[1]);
        double t = 0;
        for (int i = 1; i < BAND.length; i++) {
            if (s > BAND[i][0] && i < BAND.length - 1) continue;
            t = BAND[i - 1][1] + (BAND[i][1] - BAND[i - 1][1]) * Math.min(1, (s - BAND[i - 1][0]) / (BAND[i][0] - BAND[i - 1][0]));
            break;
        }
        return Math.max(0, Math.min(1, t + (own - 0.65) * 0.22));
    }

    /** The planet type in force: the preview's on a thread making one, else the world's. */
    public static Preset current() {
        Context c = PREVIEW.get();
        return c != null ? c.preset : preset;
    }

    public static void preview(@Nullable CubeLayout layout, @Nullable Preset p) {
        if (layout == null || p == null) PREVIEW.remove();
        else PREVIEW.set(new Context(layout, p));
    }

    /** The realm of the face holding this storage column (NORMAL when there is no planet type or no face). */
    public static Realm realmAt(int x, int z) {
        Context c = PREVIEW.get();
        CubeLayout layout = c != null ? c.layout : Cube.layout();
        Preset p = c != null ? c.preset : preset;
        if (layout == null || p == Preset.NORMAL || !layout.inRegion(x, z)) return Realm.NORMAL;
        return p.realm(layout.faceIndexAt(x));
    }
}
