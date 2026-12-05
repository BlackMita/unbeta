package net.unbeta.content.cube;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * Distances on the cube planet. Each face is stored far from the others, so the game's own "how far is that"
 * would make a mob on the next face thousands of blocks away from a player just across the edge: it stops
 * wandering, thinks no one is near and may vanish, and its sounds are never sent. Here a place on another face is
 * first moved to where it really is, seen from the face of the one asking.
 */
public final class CubeDistance {

    private CubeDistance() {}

    /** Where (x, y, z) really is, seen from {@code self}'s face; null when both are on the same face (or no cube). */
    public static @Nullable Vec3d seenFrom(Entity self, double x, double y, double z) {
        CubeLayout layout = Cube.of(self.getWorld());
        if (layout == null) return null;
        return seenFrom(layout, self.getX(), self.getZ(), x, y, z);
    }

    /** Where (x, y, z) really is, seen from the face holding storage column (fromX, fromZ); null when the same. */
    public static @Nullable Vec3d seenFrom(CubeLayout layout, double fromX, double fromZ, double x, double y, double z) {
        int ax = MathHelper.floor(fromX), bx = MathHelper.floor(x);
        if (!layout.inRegion(ax, MathHelper.floor(fromZ)) || !layout.inRegion(bx, MathHelper.floor(z))) return null;
        int own = layout.faceIndexAt(ax), other = layout.faceIndexAt(bx);
        if (own == other) return null;
        return layout.movePosition(other, own, new Vec3d(x, y, z));
    }
}
