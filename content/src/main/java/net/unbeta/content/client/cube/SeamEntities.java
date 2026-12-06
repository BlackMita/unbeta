package net.unbeta.content.client.cube;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * Cube planet: draws the mobs, items and arrows of the faces next to the camera's face, turned and placed onto their
 * face the way the ground across an edge is (SeamRenderer). The game itself draws only those in the camera's own
 * face's region.
 */
public final class SeamEntities {

    private SeamEntities() {}

    /** Blocks from the camera within which things across an edge are drawn. */
    private static final double RANGE = 96.0;

    public static void render(MatrixStack matrices, Camera camera, float tickDelta, VertexConsumerProvider consumers) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        if (world == null) return;
        CubeLayout layout = Cube.of(world);
        if (layout == null) return;
        Vec3d cam = camera.getPos();
        int cx = MathHelper.floor(cam.x);
        if (!layout.inRegion(cx, MathHelper.floor(cam.z))) return;
        int camFace = layout.faceIndexAt(cx);
        EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
        Entity focus = camera.getFocusedEntity();
        int seen = 0, drawn = 0;
        for (Entity e : world.getEntities()) {
            seen++;
            if (e == focus && !camera.isThirdPerson()) continue;
            int ex = MathHelper.floor(e.getX());
            if (!layout.inRegion(ex, MathHelper.floor(e.getZ()))) continue;
            int face = layout.faceIndexAt(ex);
            if (face == camFace || !layout.sharesSeam(face, camFace)) continue;
            double x = MathHelper.lerp(tickDelta, e.lastRenderX, e.getX());
            double y = MathHelper.lerp(tickDelta, e.lastRenderY, e.getY());
            double z = MathHelper.lerp(tickDelta, e.lastRenderZ, e.getZ());
            Vec3d here = new Vec3d(x, y, z);
            if (layout.movePosition(face, camFace, here).squaredDistanceTo(cam) > RANGE * RANGE) continue;
            Vec3d camThere = layout.movePosition(camFace, face, cam);
            keepAwake(e);
            int[] m = layout.motion(face, camFace);
            Matrix3f r = new Matrix3f(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]);
            matrices.push();
            matrices.multiply(new Quaternionf().setFromNormalized(r));
            float yaw = MathHelper.lerp(tickDelta, e.prevYaw, e.getYaw());
            dispatcher.render(e, x - camThere.x, y - camThere.y, z - camThere.z, yaw, tickDelta, matrices, consumers, dispatcher.getLight(e, tickDelta));
            matrices.pop();
            drawn++;
            if (DEBUG && frames % 200 == 0 && e instanceof net.minecraft.entity.LivingEntity) {
                org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("seam entity {} age {} at {} ticking {}", e.getName().getString(), e.age, e.getPos(),
                        world.getChunkManager().isChunkLoaded(e.getChunkPos().x, e.getChunkPos().z));
            }
        }
        if (DEBUG && ++frames % 200 == 0) org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("seam entities: {} in world, {} drawn across an edge (camera face {})", seen, drawn, camFace);
    }

    /**
     * The Entity Culling mod lets mobs it thinks are hidden skip most of their updates in the player's game: their
     * heads then jerk instead of turning smoothly. It judges by where they are stored, so to it every mob on another
     * face is far away and hidden. Those drawn here are marked as seen.
     */
    private static void keepAwake(Entity e) {
        if (CULLABLE == null || !CULLABLE.isInstance(e)) return;
        try {
            SET_TIMEOUT.invoke(e);
            SET_CULLED.invoke(e, false);
            SET_OUT_OF_CAMERA.invoke(e, false);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // A version of the mod without these: nothing to do.
        }
    }

    private static final Class<?> CULLABLE;
    private static final java.lang.reflect.Method SET_TIMEOUT, SET_CULLED, SET_OUT_OF_CAMERA;

    static {
        Class<?> c = null;
        java.lang.reflect.Method a = null, b = null, d = null;
        try {
            c = Class.forName("dev.tr7zw.entityculling.versionless.access.Cullable");
            a = c.getMethod("setTimeout");
            b = c.getMethod("setCulled", boolean.class);
            d = c.getMethod("setOutOfCamera", boolean.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            c = null;
        }
        CULLABLE = c;
        SET_TIMEOUT = a;
        SET_CULLED = b;
        SET_OUT_OF_CAMERA = d;
    }

    private static final boolean DEBUG = Boolean.getBoolean("unbeta.cube.debug");
    private static int frames;
}
