package net.unbeta.content.client.cube;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.gravity.CubeGravity;

/**
 * A mob, item or other player that is locked to a Heavy Core's down crossed an edge on the server: it is put on the
 * next face here at once, with its gravity written in that face's frame, so it is drawn just as before (see
 * CubeGravity). Its usual position update, which follows, then finds it already there.
 */
public final class CubeGravityClient {

    private CubeGravityClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(CubeGravity.FOLD_PACKET, (client, handler, buf, sender) -> {
            int id = buf.readVarInt(), from = buf.readVarInt(), to = buf.readVarInt();
            double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
            float yaw = buf.readFloat(), pitch = buf.readFloat(), head = buf.readFloat(), body = buf.readFloat();
            Vec3d v = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            client.execute(() -> fold(client, id, from, to, x, y, z, yaw, pitch, head, body, v));
        });
    }

    private static void fold(MinecraftClient client, int id, int from, int to, double x, double y, double z,
                             float yaw, float pitch, float head, float body, Vec3d v) {
        if (client.world == null) return;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return;
        Entity e = client.world.getEntityById(id);
        if (e == null || e == client.player) return;
        Vec3d prev = layout.movePosition(from, to, new Vec3d(e.prevX, e.prevY, e.prevZ));
        Vec3d last = layout.movePosition(from, to, new Vec3d(e.lastRenderX, e.lastRenderY, e.lastRenderZ));
        CubeGravity.foldGravity(layout, e, from, to);
        e.updateTrackedPosition(x, y, z);
        e.refreshPositionAndAngles(x, y, z, yaw, pitch);
        e.updateTrackedPositionAndAngles(x, y, z, yaw, pitch, 0, true);
        e.prevX = prev.x;
        e.prevY = prev.y;
        e.prevZ = prev.z;
        e.lastRenderX = last.x;
        e.lastRenderY = last.y;
        e.lastRenderZ = last.z;
        if (e instanceof LivingEntity living) {
            living.bodyYaw = living.prevBodyYaw = body;
            living.headYaw = living.prevHeadYaw = head;
            living.updateTrackedHeadRotation(head, 0);
        }
        e.setVelocity(v);
    }
}
