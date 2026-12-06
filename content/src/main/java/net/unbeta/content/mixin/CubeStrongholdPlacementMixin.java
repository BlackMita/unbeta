package net.unbeta.content.mixin;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.gen.chunk.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeHolds;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Cube planet: strongholds stand spread over every face (CubeHolds), not on the rings of a flat world, where on a
 * cube most of them missed every face.
 */
@Mixin(ConcentricRingsStructurePlacement.class)
public abstract class CubeStrongholdPlacementMixin {

    @Inject(method = "isStartChunk", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeStronghold(StructurePlacementCalculator calculator, int chunkX, int chunkZ, CallbackInfoReturnable<Boolean> cir) {
        CubeLayout layout = Cube.layout();
        if (layout == null || ((ConcentricRingsStructurePlacement) (Object) this).getCount() < 8) return;
        cir.setReturnValue(CubeHolds.isStart(CubeHolds.Kind.STRONGHOLD, layout, calculator.getStructureSeed(), chunkX, chunkZ, CubeHolds.tester(CubeHolds.Kind.STRONGHOLD)));
    }
}
