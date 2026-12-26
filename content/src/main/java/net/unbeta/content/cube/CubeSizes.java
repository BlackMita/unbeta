package net.unbeta.content.cube;

import java.util.List;

/** The sizes offered for a cube planet, as the width of a face in chunks (Cubism's names). */
public final class CubeSizes {

    private CubeSizes() {}

    public record Size(String key, int chunks) {}

    public static final int MIN = 7;
    public static final int DEFAULT = 32;

    public static final List<Size> ALL = List.of(
            new Size("pocket_edition", 7),
            new Size("dwarf_planet", 12),
            new Size("tiny", 24),
            new Size("small", 32),
            new Size("medium", 48),
            new Size("large", 80),
            new Size("huge", 128),
            new Size("giant", 256),
            new Size("colossal", 512));

    public static String keyOf(int chunks) {
        for (Size s : ALL) if (s.chunks() == chunks) return s.key();
        return null;
    }
}
