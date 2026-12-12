package net.unbeta.content.cube;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The lean around an edge (the view of it is CubeCamera): each face meets the next along a slanted line running out
 * from their shared edge at 45 degrees. Within {@link #BAND} blocks of that line "up" leans over it: upright BAND
 * blocks before it, 45 degrees on it, upright on the next face BAND blocks past it; the same at any height. Worked
 * out from the place alone, so the server knows a player's lean exactly as the player's game does: what the player
 * aims at with the crosshair is where their shots go.
 */
public final class CubeLean {

    private CubeLean() {}

    public static final double BAND = 2.0;

    /** "Up" at a place, in the storage frame of the face it is on, or null where there is no lean. */
    public static @Nullable Vec3d up(CubeLayout layout, Vec3d pos) {
        int bx = MathHelper.floor(pos.x), bz = MathHelper.floor(pos.z);
        if (!layout.inRegion(bx, bz)) return null;
        int face = layout.faceIndexAt(bx);
        net.minecraft.util.math.Direction own = CubeLayout.FACES[face];
        double ux = own.getOffsetX(), uy = own.getOffsetY(), uz = own.getOffsetZ();
        boolean leans = false;
        for (int g = 0; g < CubeLayout.FACES.length; g++) {
            if (g == face || !layout.sharesSeam(face, g)) continue;
            double d = layout.aheadOfSeam(face, g, pos);
            if (d >= BAND) continue;
            double angle = Math.min(85.0, 90.0 * MathHelper.clamp((BAND - d) / (2.0 * BAND), 0.0, 1.0));
            double w = Math.tan(Math.toRadians(angle));
            net.minecraft.util.math.Direction n = CubeLayout.FACES[g];
            ux += w * n.getOffsetX();
            uy += w * n.getOffsetY();
            uz += w * n.getOffsetZ();
            leans = true;
        }
        if (!leans) return null;
        Vec3d u = new Vec3d(ux, uy, uz).normalize();
        // Into the storage frame: the cube frame's turn is linear, so its columns are the images of the unit steps.
        Vec3d c = layout.cubeOffset(face, pos.x, pos.y, pos.z);
        Vec3d ex = layout.cubeOffset(face, pos.x + 1, pos.y, pos.z).subtract(c);
        Vec3d ey = layout.cubeOffset(face, pos.x, pos.y + 1, pos.z).subtract(c);
        Vec3d ez = layout.cubeOffset(face, pos.x, pos.y, pos.z + 1).subtract(c);
        Vec3d s = new Vec3d(ex.dotProduct(u), ey.dotProduct(u), ez.dotProduct(u));
        return s.y > 0.99999 ? null : s;
    }

    /**
     * A player's look as their crosshair shows it: the look from their yaw and pitch, leaned with the view.
     * Unchanged away from an edge, for anyone else, and off the cube.
     */
    public static Vec3d crosshair(Entity entity, Vec3d look) {
        if (!(entity instanceof PlayerEntity)) return look;
        CubeLayout layout = Cube.of(entity.getWorld());
        if (layout == null) return look;
        if (net.unbeta.content.gravity.CubeGravity.locked(entity)) return look;
        Vec3d up = up(layout, entity.getPos());
        if (up == null) return look;
        // The view turns the world by the rotation taking "up" to straight up; the crosshair is the plain look
        // turned back by it.
        Quaternionf back = new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float) up.x, (float) up.y, (float) up.z);
        Vector3f v = back.transform(new Vector3f((float) look.x, (float) look.y, (float) look.z));
        return new Vec3d(v.x, v.y, v.z);
    }
}
