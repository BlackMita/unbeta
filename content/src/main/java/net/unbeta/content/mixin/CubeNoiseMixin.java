package net.unbeta.content.mixin;

import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.Blender;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeNoiseAccess;
import net.unbeta.content.cube.CubeSettingsFlag;
import net.unbeta.content.cube.CubeTerrain;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * Cube planet, inside Moderner Beta's noise terrain maker: plain columns for the reads across a diagonal, and,
 * once a chunk's terrain is made, everything outside the wedge of its face cleared (see CubeTerrain).
 */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.api.world.chunk.ChunkProviderNoise", remap = false)
public abstract class CubeNoiseMixin implements CubeNoiseAccess {

    @Shadow(remap = false) @Final protected int noiseResolutionVertical;
    @Shadow(remap = false) @Final protected int noiseResolutionHorizontal;
    @Shadow(remap = false) @Final protected int noiseSizeX;
    @Shadow(remap = false) @Final protected int noiseSizeZ;
    @Shadow(remap = false) @Final protected int noiseSizeY;
    @Shadow(remap = false) @Final protected int noiseMinY;

    @Shadow(remap = false)
    protected abstract void sampleNoiseColumn(double[] primaryBuffer, double[] heightmapBuffer, int startNoiseX, int startNoiseZ, int localNoiseX, int localNoiseZ);

    @Override
    public boolean unbeta$isCube() {
        return ((CubeSettingsFlag) this).unbeta$cubeSettings();
    }

    @Override
    public void unbeta$rawColumn(double[] primary, double[] heightmap, int noiseX, int noiseZ) {
        int startX = Math.floorDiv(noiseX, this.noiseSizeX) * this.noiseSizeX;
        int startZ = Math.floorDiv(noiseZ, this.noiseSizeZ) * this.noiseSizeZ;
        this.sampleNoiseColumn(primary, heightmap, startX, startZ, noiseX - startX, noiseZ - startZ);
    }

    @Override
    public int unbeta$noiseMinY() {
        return this.noiseMinY;
    }

    @Override
    public int unbeta$resolutionVertical() {
        return this.noiseResolutionVertical;
    }

    @Override
    public int unbeta$resolutionHorizontal() {
        return this.noiseResolutionHorizontal;
    }

    @Override
    public int unbeta$columnLength() {
        return this.noiseSizeY + 1;
    }

    /** A chunk of nothing but sky is left empty, without sampling any terrain. */
    @Inject(method = "provideChunk", at = @At("HEAD"), cancellable = true, remap = false)
    private void unbeta_cubeSky(Blender blender, StructureAccessor structures, Chunk chunk, NoiseConfig noise,
                                CallbackInfoReturnable<CompletableFuture<Chunk>> cir) {
        if (!Cube.active() || !this.unbeta$isCube()) return;
        CubeLayout layout = Cube.layout();
        if (layout != null && layout.skyChunk(chunk.getPos().x, chunk.getPos().z)) cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "provideChunk", at = @At("RETURN"), cancellable = true, remap = false)
    private void unbeta_cubeWedge(Blender blender, StructureAccessor structures, Chunk chunk, NoiseConfig noise,
                                  CallbackInfoReturnable<CompletableFuture<Chunk>> cir) {
        if (!Cube.active() || !this.unbeta$isCube() || cir.getReturnValue() == null) return;
        cir.setReturnValue(cir.getReturnValue().thenApply(c -> {
            CubeTerrain.shapeChunk(c, false);
            return c;
        }));
    }
}
