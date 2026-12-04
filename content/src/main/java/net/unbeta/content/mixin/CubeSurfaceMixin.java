package net.unbeta.content.mixin;

import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cube planet: after the beta surface (which also lays the beta bedrock floor everywhere), the chunk is cut to the
 * wedge of its face again, and the bedrock core is made.
 */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.world.chunk.ModernBetaChunkGenerator", remap = false)
public abstract class CubeSurfaceMixin {

    // method_12110 is ChunkGenerator.buildSurface (Moderner Beta overrides it).
    @Inject(method = "method_12110", at = @At("RETURN"), remap = false)
    private void unbeta_cubeCore(ChunkRegion region, StructureAccessor structures, NoiseConfig noise, Chunk chunk, CallbackInfo ci) {
        if (Cube.of(region.toServerWorld()) != null) CubeTerrain.shapeChunk(chunk, true);
    }
}
