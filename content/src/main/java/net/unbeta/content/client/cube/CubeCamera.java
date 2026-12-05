package net.unbeta.content.client.cube;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.joml.Quaternionf;

/**
 * Turns the view quickly but smoothly when the player crosses an edge. The crossing turns the player's look with
 * their feet, so they carry on along the new face; for a moment after it, the world is drawn turned back toward how
 * it looked before the crossing, and that turn runs out over {@link #TICKS} ticks (a quarter of a second): a tight,
 * quick turn over the edge instead of a jump.
 */
public final class CubeCamera {

    private CubeCamera() {}

    public static final float TICKS = 5.0F;

    /** Where the eyes were just before the crossing, from where they are after it (the body turns about the feet). */
    private static Vec3d startOffset;
    private static long startTick;

    /** Called after the game applied a teleport: was it a crossing onto a neighbor face? */
    public static void afterTeleport(Vec3d before, Vec3d after) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return;
        int bx = MathHelper.floor(before.x), ax = MathHelper.floor(after.x);
        if (!layout.inRegion(bx, MathHelper.floor(before.z)) || !layout.inRegion(ax, MathHelper.floor(after.z))) return;
        int from = layout.faceIndexAt(bx), to = layout.faceIndexAt(ax);
        if (from == to || !layout.sharesSeam(from, to)) return;
        // Only a crossing, where the new place is the old one seen from the next face; not a /tp elsewhere.
        if (layout.movePosition(from, to, before).squaredDistanceTo(after) > 64.0) return;
        // The view needs no turning here: it leans around the edge with the ground (see current), so it is the same
        // just before and just after. Only the eyes move a little, as the body turns about the feet.
        double eye = client.player == null ? 1.62 : client.player.getEyeHeight(client.player.getPose());
        startOffset = layout.movePosition(from, to, before.add(0, eye, 0)).subtract(after.add(0, eye, 0));
        startTick = client.world.getTime();
    }

    /** How far the camera is moved back toward where the eyes were before the crossing, or null. */
    public static Vec3d offset(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (startOffset == null || client.world == null) return null;
        float t = (client.world.getTime() - startTick + tickDelta) / TICKS;
        if (t >= 1.0F || t < 0.0F) {
            startOffset = null;
            return null;
        }
        float k = 1.0F - (1.0F - t) * (1.0F - t);
        return startOffset.multiply(1.0F - k);
    }

    /**
     * The turn of the view for this frame: the gradual lean around an edge. Each face meets the next along a slanted
     * line running out from their shared edge at 45 degrees (on the ground it is the edge itself). Within
     * {@link #BAND} blocks of that line "up" leans over it: upright {@link #BAND} blocks before it, 45 degrees on it,
     * where the next face takes over, and upright on the next face {@link #BAND} blocks past it; the same at any
     * height or depth. Null when there is no lean.
     */
    public static Quaternionf current(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        Entity focus = client.getCameraEntity();
        if (client.world == null || focus == null) return null;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return null;
        Vec3d up = up(layout, focus.getLerpedPos(tickDelta));
        if (up == null || up.y > 0.99999) return null;
        // The view turns the other way round: the world is drawn leaned back, so the viewer's up is the lean.
        return new Quaternionf().rotationTo((float) up.x, (float) up.y, (float) up.z, 0.0F, 1.0F, 0.0F);
    }

    /** Blocks before and after an edge over which "down" leans around it. */
    public static final double BAND = 2.0;

    /** "Up" at a place, in the storage frame of the face it is on, or null outside the planet's regions. */
    public static Vec3d up(CubeLayout layout, Vec3d pos) {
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
        return new Vec3d(ex.dotProduct(u), ey.dotProduct(u), ez.dotProduct(u));
    }
}
