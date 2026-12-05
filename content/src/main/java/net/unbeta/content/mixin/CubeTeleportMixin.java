package net.unbeta.content.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.client.cube.CubeCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: notices when a teleport from the server was a crossing onto another face (see CubeCamera). */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class CubeTeleportMixin {

    @Unique private Vec3d unbeta_before;

    @Inject(method = "onPlayerPositionLook", at = @At("HEAD"))
    private void unbeta_cubeBefore(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        this.unbeta_before = client.isOnThread() && client.player != null ? client.player.getPos() : null;
    }

    @Inject(method = "onPlayerPositionLook", at = @At("TAIL"))
    private void unbeta_cubeAfter(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (this.unbeta_before != null && client.player != null) CubeCamera.afterTeleport(this.unbeta_before, client.player.getPos());
        this.unbeta_before = null;
    }
}
