package net.unbeta.content.mixin;

import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.client.render.chunk.ChunkRendererRegionBuilder;
import net.unbeta.content.client.cube.SeamRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: the game no longer compiles its own copy of the ground (SeamRenderer compiles and draws it all). */
@Mixin(ChunkBuilder.BuiltChunk.class)
public abstract class CubeVanillaBuildMixin {

    @Inject(method = "scheduleRebuild(Lnet/minecraft/client/render/chunk/ChunkBuilder;Lnet/minecraft/client/render/chunk/ChunkRendererRegionBuilder;)V",
            at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeNoVanillaSchedule(ChunkBuilder builder, ChunkRendererRegionBuilder regions, CallbackInfo ci) {
        if (SeamRenderer.active() && !SeamRenderer.owns((ChunkBuilder.BuiltChunk) (Object) this)) ci.cancel();
    }

    @Inject(method = "rebuild(Lnet/minecraft/client/render/chunk/ChunkRendererRegionBuilder;)V", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeNoVanillaRebuild(ChunkRendererRegionBuilder regions, CallbackInfo ci) {
        if (SeamRenderer.active() && !SeamRenderer.owns((ChunkBuilder.BuiltChunk) (Object) this)) ci.cancel();
    }
}
