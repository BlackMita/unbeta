package net.unbeta.content.client.cube;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;

/**
 * Cube planet: a sound on a face next to the listener's is stored far away, in that face's own region. It is heard
 * where it is on the cube instead: moved, like the ground across an edge, onto the listener's face. So a mob across
 * an edge can be heard, and a sound playing as the listener crosses keeps playing from the same spot.
 */
public final class CubeSounds {

    private CubeSounds() {}

    /** Where a sound is heard from, seen from the face of the camera; null where it is heard as it is. */
    public static Vec3d heardAt(net.minecraft.client.sound.SoundInstance sound) {
        if (sound.isRelative() || sound.getAttenuationType() == net.minecraft.client.sound.SoundInstance.AttenuationType.NONE) return null;
        return heardAt(sound.getX(), sound.getY(), sound.getZ());
    }

    /** Where a sound at (x, y, z) is heard from, seen from the face of the camera. */
    public static Vec3d heardAt(double x, double y, double z) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return null;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return null;
        Vec3d camera = client.gameRenderer.getCamera().getPos();
        int cx = MathHelper.floor(camera.x), cz = MathHelper.floor(camera.z);
        int sx = MathHelper.floor(x), sz = MathHelper.floor(z);
        if (!layout.inRegion(cx, cz) || !layout.inRegion(sx, sz)) return null;
        int listener = layout.faceIndexAt(cx), source = layout.faceIndexAt(sx);
        if (listener == source || !layout.sharesSeam(source, listener)) return null;
        return layout.movePosition(source, listener, new Vec3d(x, y, z));
    }

    /** The camera's face last time sounds were placed (-1 off the cube): when it changes, playing sounds are moved. */
    public static int lastFace = -1;

    public static int cameraFace() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return -1;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return -1;
        Vec3d camera = client.gameRenderer.getCamera().getPos();
        int cx = MathHelper.floor(camera.x), cz = MathHelper.floor(camera.z);
        return layout.inRegion(cx, cz) ? layout.faceIndexAt(cx) : -1;
    }
}
