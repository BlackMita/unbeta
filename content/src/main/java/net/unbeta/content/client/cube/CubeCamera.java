package net.unbeta.content.client.cube;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.joml.Matrix3f;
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

    private static Quaternionf start;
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
        // The look turned by M = R S R^-1 (rigid turn R, body turn S about the edge, see CubeCrossing.bodyTurn):
        // drawing the world turned by M shows it as it was just before the crossing.
        double lx = before.x - layout.offsetX(from) - 0.5, lz = before.z - 0.5;
        Vec3d toward = Math.abs(lx) >= Math.abs(lz) ? new Vec3d(Math.signum(lx), 0, 0) : new Vec3d(0, 0, Math.signum(lz));
        Vec3d up = new Vec3d(0, 1, 0);
        Vec3d along = toward.crossProduct(up);
        // S as a matrix: up -> toward, toward -> -up, along -> along (columns are the images of x, y, z).
        Matrix3f s = new Matrix3f();
        Vec3d[] basis = {new Vec3d(1, 0, 0), new Vec3d(0, 1, 0), new Vec3d(0, 0, 1)};
        for (int i = 0; i < 3; i++) {
            Vec3d e = basis[i];
            double a = e.dotProduct(up), b = e.dotProduct(toward), c = e.dotProduct(along);
            Vec3d img = toward.multiply(a).subtract(up.multiply(b)).add(along.multiply(c));
            s.setColumn(i, (float) img.x, (float) img.y, (float) img.z);
        }
        int[] m = layout.motion(from, to);
        Matrix3f r = new Matrix3f(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]);
        Matrix3f mm = new Matrix3f(r).mul(s).mul(new Matrix3f(r).transpose());
        start = new Quaternionf().setFromNormalized(mm);
        double eye = client.player == null ? 1.62 : client.player.getEyeHeight(client.player.getPose());
        startOffset = layout.movePosition(from, to, before.add(0, eye, 0)).subtract(after.add(0, eye, 0));
        startTick = client.world.getTime();
    }

    /** The extra turn of the world for this frame, or null when there is none. */
    /** How far the camera is moved back toward where the eyes were before the crossing, or null. */
    public static Vec3d offset(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (start == null || startOffset == null || client.world == null) return null;
        float t = (client.world.getTime() - startTick + tickDelta) / TICKS;
        if (t >= 1.0F || t < 0.0F) return null;
        float k = 1.0F - (1.0F - t) * (1.0F - t);
        return startOffset.multiply(1.0F - k);
    }

    public static Quaternionf current(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (start == null || client.world == null) return null;
        float t = (client.world.getTime() - startTick + tickDelta) / TICKS;
        if (t >= 1.0F || t < 0.0F) {
            start = null;
            return null;
        }
        // Ease out: fast at first, settling at the end.
        float k = 1.0F - (1.0F - t) * (1.0F - t);
        return new Quaternionf(start).slerp(new Quaternionf(), k);
    }
}
