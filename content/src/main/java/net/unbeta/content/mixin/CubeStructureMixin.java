package net.unbeta.content.mixin;

import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.StructureStart;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.structure.Structure;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

/**
 * Cube planet: a structure generates only when all of it fits inside the wedge of one face, clear of every edge.
 * (Cubism can fold some structures over an edge; that comes later. Until then, one that would cross an edge, or
 * that would start in the empty space between the faces, is not made.)
 */
@Mixin(Structure.class)
public abstract class CubeStructureMixin {

    @Inject(method = "createStructureStart", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeFits(DynamicRegistryManager registries, ChunkGenerator generator, BiomeSource biomes, NoiseConfig noise,
                                 StructureTemplateManager templates, long seed, ChunkPos pos, int references, HeightLimitView world,
                                 Predicate<RegistryEntry<Biome>> biomePredicate, CallbackInfoReturnable<StructureStart> cir) {
        CubeLayout layout = Cube.layout();
        StructureStart start = cir.getReturnValue();
        if (layout == null || start == null || !start.hasChildren()) return;
        if (world.getBottomY() != CubeLayout.STORAGE_MIN_Y || !generator.getClass().getName().contains("ModernBeta")) return;
        if (!layout.structureFits(start.getBoundingBox())) cir.setReturnValue(StructureStart.DEFAULT);
    }

}
