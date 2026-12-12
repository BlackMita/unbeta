package net.unbeta.content.client.cube;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeCrossing;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.gravity.CubeGravity;

/**
 * Cube planet: the player crosses an edge on their own game, right after moving, and tells the server, which
 * checks it and follows. A busy server can no longer make a crossing late (or miss it, leaving the player to fall
 * past the edge).
 */
public final class CubeClientCrossing {

    private CubeClientCrossing() {}

    private static final boolean DEBUG = Boolean.getBoolean("unbeta.cube.debug");

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(CubeClientCrossing::tick);
    }

    private static void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) return;
        if (player.hasVehicle()) {
            vehicle(client, player);
            return;
        }
        if (client.world.getRegistryKey() != World.OVERWORLD || !ClientPlayNetworking.canSend(Cube.CROSS_PACKET)) return;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return;
        if (CubeGravity.locked(player)) {
            locked(client, layout, player);
            return;
        }
        CubeCrossing.Plan plan = CubeCrossing.plan(client.world, layout, player, CubeCrossing.FEET_MARGIN, true);
        if (plan == null) return;
        Vec3d before = player.getPos();
        Vec3d p = plan.pos();
        player.setPosition(p.x, p.y, p.z);
        player.prevX = player.lastRenderX = p.x;
        player.prevY = player.lastRenderY = p.y;
        player.prevZ = player.lastRenderZ = p.z;
        player.setVelocity(plan.velocity());
        player.setYaw(plan.yaw());
        player.setPitch(plan.pitch());
        player.prevYaw = plan.yaw();
        player.prevPitch = plan.pitch();
        player.setHeadYaw(plan.yaw());
        player.setBodyYaw(plan.yaw());
        player.fallDistance = 0.0F;
        CubeCamera.afterTeleport(before, p);
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        buf.writeVarInt(plan.from());
        buf.writeVarInt(plan.to());
        buf.writeDouble(before.x).writeDouble(before.y).writeDouble(before.z);
        buf.writeDouble(p.x).writeDouble(p.y).writeDouble(p.z);
        buf.writeFloat(plan.yaw()).writeFloat(plan.pitch());
        ClientPlayNetworking.send(Cube.CROSS_PACKET, buf);
    }

    /**
     * A player held by a Heavy Core (or whose gravity is not plain down) goes over an edge without turning: moved
     * stiffly onto the next face when the middle of their body is past the dividing line (see CubeGravity).
     */
    private static void locked(MinecraftClient client, CubeLayout layout, ClientPlayerEntity player) {
        int to = CubeGravity.crossing(client.world, layout, player);
        if (DEBUG && client.world.getTime() % 10 == 0) {
            Vec3d m = player.getBoundingBox().getCenter();
            int f = layout.faceIndexAt(net.minecraft.util.math.MathHelper.floor(m.x));
            org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("locked check mid {} past {} crossing {} -> {}", m, layout.pastWedge(f, m.x, m.y, m.z), layout.crossingFace(m.x, m.y, m.z, CubeGravity.MARGIN), to);
        }
        if (to < 0) return;
        int from = layout.faceIndexAt(net.minecraft.util.math.MathHelper.floor(player.getX()));
        Vec3d before = player.getPos();
        CubeGravity.moveBody(layout, player, from, to);
        CubeGravity.foldGravity(layout, player, from, to);
        Vec3d p = player.getPos();
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        buf.writeVarInt(from);
        buf.writeVarInt(to);
        buf.writeDouble(before.x).writeDouble(before.y).writeDouble(before.z);
        buf.writeDouble(p.x).writeDouble(p.y).writeDouble(p.z);
        buf.writeFloat(player.getYaw()).writeFloat(player.getPitch());
        ClientPlayNetworking.send(Cube.CROSS_PACKET, buf);
    }

    /** A boat or horse the player steers crosses the same way, with the player in it. */
    private static void vehicle(MinecraftClient client, ClientPlayerEntity player) {
        Entity vehicle = player.getRootVehicle();
        if (vehicle == player || !vehicle.isLogicalSideForUpdatingMovement()) return;
        if (client.world.getRegistryKey() != World.OVERWORLD || !ClientPlayNetworking.canSend(Cube.CROSS_VEHICLE_PACKET)) return;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return;
        CubeCrossing.Plan plan = CubeCrossing.plan(client.world, layout, vehicle, CubeCrossing.FEET_MARGIN, true);
        if (plan == null) return;
        Vec3d before = vehicle.getPos();
        CubeCrossing.Plan look = CubeCrossing.planTo(client.world, layout, player, plan.from(), plan.to(), before, player.getVelocity(), player.getYaw(), player.getPitch());
        Vec3d p = plan.pos();
        vehicle.setPosition(p.x, p.y, p.z);
        vehicle.prevX = vehicle.lastRenderX = p.x;
        vehicle.prevY = vehicle.lastRenderY = p.y;
        vehicle.prevZ = vehicle.lastRenderZ = p.z;
        vehicle.setVelocity(plan.velocity());
        vehicle.setYaw(plan.yaw());
        vehicle.prevYaw = plan.yaw();
        vehicle.updatePassengerPosition(player);
        player.prevX = player.lastRenderX = player.getX();
        player.prevY = player.lastRenderY = player.getY();
        player.prevZ = player.lastRenderZ = player.getZ();
        player.setYaw(look.yaw());
        player.setPitch(look.pitch());
        player.prevYaw = look.yaw();
        player.prevPitch = look.pitch();
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        buf.writeVarInt(plan.from());
        buf.writeVarInt(plan.to());
        buf.writeDouble(before.x).writeDouble(before.y).writeDouble(before.z);
        buf.writeDouble(p.x).writeDouble(p.y).writeDouble(p.z);
        buf.writeFloat(plan.yaw()).writeFloat(look.yaw()).writeFloat(look.pitch());
        ClientPlayNetworking.send(Cube.CROSS_VEHICLE_PACKET, buf);
    }
}
