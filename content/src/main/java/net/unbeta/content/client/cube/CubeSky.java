package net.unbeta.content.client.cube;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * The sky of the cube planet, drawn about the viewer rather than about the face: level with the view (it does not
 * lean at an edge), with no sun or moon, and with clouds and stars that carry on smoothly over an edge. Each face is
 * stored on its own, with its own directions; here the viewer keeps one set of directions and one place under the
 * clouds that only ever move as the viewer moves, so nothing in the sky jumps on crossing.
 */
public final class CubeSky {

    private CubeSky() {}

    /** Face directions from sky directions, x and z: face = turn * sky (a quarter turn or none, about up). */
    private static int t00 = 1, t01 = 0, t10 = 0, t11 = 1;
    /** Where the viewer is under the clouds. */
    private static double skyX, skyZ;
    private static Vec3d last;
    private static int lastFace = -1;

    public static boolean active() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client.world != null && Cube.of(client.world) != null;
    }

    /** Once a frame, with the camera's place: follows the viewer, and turns the sky's directions on crossing. */
    public static void update(Vec3d camera) {
        MinecraftClient client = MinecraftClient.getInstance();
        CubeLayout layout = client.world == null ? null : Cube.of(client.world);
        if (layout == null || !layout.inRegion(MathHelper.floor(camera.x), MathHelper.floor(camera.z))) {
            last = null;
            lastFace = -1;
            return;
        }
        int face = layout.faceIndexAt(MathHelper.floor(camera.x));
        if (last == null) {
            skyX = camera.x;
            skyZ = camera.z;
            last = camera;
            lastFace = face;
            return;
        }
        Vec3d before = last;
        if (face != lastFace && layout.sharesSeam(lastFace, face)) {
            // Crossed: the old face's directions, laid flat beside the new face, become the new face's.
            Vec3d o = layout.unfold(lastFace, face, before);
            Vec3d ex = layout.unfold(lastFace, face, before.add(1, 0, 0)).subtract(o);
            Vec3d ez = layout.unfold(lastFace, face, before.add(0, 0, 1)).subtract(o);
            int a00 = (int) Math.round(ex.x), a10 = (int) Math.round(ex.z), a01 = (int) Math.round(ez.x), a11 = (int) Math.round(ez.z);
            int n00 = a00 * t00 + a01 * t10, n01 = a00 * t01 + a01 * t11;
            int n10 = a10 * t00 + a11 * t10, n11 = a10 * t01 + a11 * t11;
            t00 = n00; t01 = n01; t10 = n10; t11 = n11;
            before = layout.movePosition(lastFace, face, before);
        } else if (face != lastFace) {
            before = camera;
        }
        double dx = camera.x - before.x, dz = camera.z - before.z;
        if (dx * dx + dz * dz < 64 * 64) {
            // Back from face directions to sky directions (the turn is a rotation: its transpose undoes it).
            skyX += t00 * dx + t10 * dz;
            skyZ += t01 * dx + t11 * dz;
        }
        last = camera;
        lastFace = face;
    }

    public static double skyX() {
        return skyX;
    }

    public static double skyZ() {
        return skyZ;
    }

    /** What turns the sky's directions into the view's: undoes the lean, then the face's turn. */
    public static Matrix4f skyToView(float tickDelta) {
        Matrix4f m = new Matrix4f();
        Quaternionf lean = CubeCamera.current(tickDelta);
        if (lean != null) m.rotate(new Quaternionf(lean).conjugate());
        // Column-major: face x = t00 sky x + t01 sky z, face z = t10 sky x + t11 sky z.
        Matrix4f turn = new Matrix4f(
                t00, 0, t10, 0,
                0, 1, 0, 0,
                t01, 0, t11, 0,
                0, 0, 0, 1);
        return m.mul(turn);
    }
}
