package net.unbeta.content.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.Packet;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.World;
import net.unbeta.content.cube.Cube;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Cube planet: sounds and other happenings are sent to the players near them, measured over the cube, so a cow
 * mooing just across an edge is heard (the game measured the far-apart storage places and sent it to no one).
 */
@Mixin(PlayerManager.class)
public abstract class CubeSendAroundMixin {

    @Shadow @Final private List<ServerPlayerEntity> players;

    @Inject(method = "sendToAround", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeSendAround(PlayerEntity except, double x, double y, double z, double distance, RegistryKey<World> worldKey,
                                       Packet<?> packet, CallbackInfo ci) {
        if (worldKey != World.OVERWORLD || !Cube.active()) return;
        for (int i = 0; i < this.players.size(); i++) {
            ServerPlayerEntity player = this.players.get(i);
            if (player == except || player.getWorld().getRegistryKey() != worldKey) continue;
            // Measured from the player's face (see CubeDistance).
            if (player.squaredDistanceTo(x, y, z) < distance * distance) player.networkHandler.sendPacket(packet);
        }
        ci.cancel();
    }
}
