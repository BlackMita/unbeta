package net.unbeta.content.mixin;

import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.network.packet.s2c.play.EntityPositionS2CPacket;
import net.minecraft.util.math.MathHelper;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cube planet: a mob, item or arrow that crosses an edge jumps to the next face's region, far away in storage. The
 * game would glide it there over a few ticks, through empty space, so it flickers or vanishes; it is put there at once.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class CubeEntityJumpMixin {

    @Shadow private ClientWorld world;

    @Inject(method = "onEntityPosition", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/util/thread/ThreadExecutor;)V"))
    private void unbeta_cubeJump(EntityPositionS2CPacket packet, CallbackInfo ci) {
        if (this.world == null) return;
        CubeLayout layout = Cube.of(this.world);
        if (layout == null) return;
        Entity e = this.world.getEntityById(packet.getId());
        if (e == null || e.isLogicalSideForUpdatingMovement()) return;
        double x = packet.getX(), y = packet.getY(), z = packet.getZ();
        int ox = MathHelper.floor(e.getX()), oz = MathHelper.floor(e.getZ());
        int nx = MathHelper.floor(x), nz = MathHelper.floor(z);
        if (!layout.inRegion(ox, oz) || !layout.inRegion(nx, nz) || layout.faceIndexAt(ox) == layout.faceIndexAt(nx)) return;
        float yaw = packet.getYaw() * 360 / 256.0F;
        float pitch = packet.getPitch() * 360 / 256.0F;
        // Its motion is turned the same way, so an arrow flies on in the same direction until the server's own
        // update of its motion arrives.
        e.setVelocity(layout.turnVector(layout.faceIndexAt(ox), layout.faceIndexAt(nx), e.getVelocity()));
        e.updateTrackedPosition(x, y, z);
        e.refreshPositionAndAngles(x, y, z, yaw, pitch);
        // Ends any glide toward where it was before.
        e.updateTrackedPositionAndAngles(x, y, z, yaw, pitch, 0, true);
        e.resetPosition();
        if (e instanceof LivingEntity living) {
            living.bodyYaw = living.prevBodyYaw = yaw;
            living.headYaw = living.prevHeadYaw = yaw;
        }
        e.setOnGround(packet.isOnGround());
        for (Entity rider : e.getPassengerList()) {
            net.minecraft.util.math.Vec3d before = rider.getPos();
            e.updatePassengerPosition(rider);
            rider.resetPosition();
            // The player riding a minecart over an edge: the eyes glide as after crossing on foot.
            if (rider == net.minecraft.client.MinecraftClient.getInstance().player) {
                net.unbeta.content.client.cube.CubeCamera.afterTeleport(before, rider.getPos());
            }
        }
        ci.cancel();
    }
}
