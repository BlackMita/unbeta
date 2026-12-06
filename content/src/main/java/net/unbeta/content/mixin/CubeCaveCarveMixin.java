package net.unbeta.content.mixin;

import net.minecraft.world.ChunkRegion;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeCaves;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: caves run on over an edge (see CubeCaves). In Moderner Beta's cave carving. */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.world.chunk.ModernBetaChunkGenerator", remap = false)
public abstract class CubeCaveCarveMixin {

    // method_12108 is ChunkGenerator.carve (Moderner Beta overrides it).
    @Inject(method = "method_12108", at = @At("TAIL"), remap = false)
    private void unbeta_cubeCavesAcross(ChunkRegion region, long seed, NoiseConfig noise, BiomeAccess biomes, StructureAccessor structures,
                                        Chunk chunk, GenerationStep.Carver step, CallbackInfo ci) {
        if (CubeCaves.standIn() != null || !Cube.active()) return;
        if (region.toServerWorld().getRegistryKey() != net.minecraft.world.World.OVERWORLD) return;
        CubeCaves.continueAcross((ChunkGenerator) (Object) this, region, seed, noise, biomes, structures, chunk, step);
    }

    /** While a stand-in chunk is carved, its neighbours (only asked for their biome's carvers) are the stand-in too. */
    @Redirect(method = "method_12108", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_3233;method_8392(II)Lnet/minecraft/class_2791;", remap = false))
    private Chunk unbeta_cubeStandInNeighbour(ChunkRegion region, int chunkX, int chunkZ) {
        ProtoChunk standIn = CubeCaves.standIn();
        return standIn != null ? standIn : region.getChunk(chunkX, chunkZ);
    }
}
