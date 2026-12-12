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
        POLAR("polar", Realm.FROZEN, Realm.NORMAL, Realm.FROZEN, Realm.NORMAL, Realm.NORMAL, Realm.NORMAL);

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
