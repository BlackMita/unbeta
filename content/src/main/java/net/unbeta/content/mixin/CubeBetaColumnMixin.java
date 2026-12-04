package net.unbeta.content.mixin;

import net.unbeta.content.cube.CubeNoiseAccess;
import net.unbeta.content.cube.CubeTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: each beta density column is mixed with the faces across a nearby diagonal. */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.world.chunk.provider.ChunkProviderBeta", remap = false)
public abstract class CubeBetaColumnMixin {

    @Inject(method = "sampleNoiseColumn", at = @At("TAIL"), remap = false)
    private void unbeta_cubeBlend(double[] primary, double[] heightmap, int startNoiseX, int startNoiseZ, int localNoiseX, int localNoiseZ, CallbackInfo ci) {
        CubeTerrain.blendColumn((CubeNoiseAccess) this, primary, heightmap, startNoiseX + localNoiseX, startNoiseZ + localNoiseZ);
    }
}
