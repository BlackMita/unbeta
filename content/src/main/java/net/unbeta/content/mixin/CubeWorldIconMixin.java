package net.unbeta.content.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.WorldRenderer;
import net.unbeta.content.cube.Cube;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The world's picture in the world list is taken once every chunk in view has been drawn. On a cube planet some
 * chunk is always still being drawn (the faces around the edges), so it never was, and the world kept the grey
 * default picture. There the picture is taken once the player has been in the world five seconds, with plenty drawn.
 */
@Mixin(GameRenderer.class)
public class CubeWorldIconMixin {

    @Shadow @Final MinecraftClient client;

    @Redirect(method = "updateWorldIcon(Ljava/nio/file/Path;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/WorldRenderer;isTerrainRenderComplete()Z"))
    private boolean unbeta_cubeIconReady(WorldRenderer renderer) {
        if (renderer.isTerrainRenderComplete()) return true;
        return this.client.world != null && Cube.of(this.client.world) != null
                && this.client.player != null && this.client.player.age > 100
                && renderer.getCompletedChunkCount() > 100;
    }
}
