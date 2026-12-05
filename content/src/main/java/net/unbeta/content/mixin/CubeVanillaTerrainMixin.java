package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.util.math.BlockPos;
import net.unbeta.content.client.cube.SeamRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: the game's own drawing of the ground is left out; SeamRenderer draws all of it, every face the same
 * way, so crossing an edge rebuilds nothing.
 */
@Mixin(WorldRenderer.class)
public abstract class CubeVanillaTerrainMixin {

    @WrapOperation(method = "renderLayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gl/VertexBuffer;draw()V"))
    private void unbeta_cubeNoVanillaDraw(VertexBuffer buffer, Operation<Void> original) {
        if (!SeamRenderer.active()) original.call(buffer);
    }

    /** Mobs are drawn once the ground under them is (the game's test read its own sections, no longer made). */
    @Inject(method = "isRenderingReady", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeReady(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (SeamRenderer.active()) cir.setReturnValue(true);
    }
}
