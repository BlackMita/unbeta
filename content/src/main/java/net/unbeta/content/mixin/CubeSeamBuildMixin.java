package net.unbeta.content.mixin;

import net.minecraft.client.render.chunk.ChunkBuilder;
import net.unbeta.content.client.cube.SeamRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: the sections of the faces across an edge are always compiled. The game compiles a section that is
 * far from the camera only once the chunks on all four sides of it are loaded, and a section at the edge of a face
 * never has all four.
 */
@Mixin(ChunkBuilder.BuiltChunk.class)
public abstract class CubeSeamBuildMixin {

    @Inject(method = "shouldBuild", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeSeamBuild(CallbackInfoReturnable<Boolean> cir) {
        if (SeamRenderer.owns((ChunkBuilder.BuiltChunk) (Object) this)) cir.setReturnValue(true);
    }
}
