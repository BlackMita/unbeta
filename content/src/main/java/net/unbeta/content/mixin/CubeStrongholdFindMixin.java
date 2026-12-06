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

/** Cube planet: what finds strongholds (an Eye of Ender, /locate) looks where they stand on the faces. */
@Mixin(StructurePlacementCalculator.class)
public abstract class CubeStrongholdFindMixin {

    @Inject(method = "getPlacementPositions", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeStrongholdSpots(ConcentricRingsStructurePlacement placement, CallbackInfoReturnable<List<ChunkPos>> cir) {
        CubeLayout layout = Cube.layout();
        if (layout == null || placement.getCount() < 8) return;
        StructurePlacementCalculator self = (StructurePlacementCalculator) (Object) this;
        cir.setReturnValue(CubeHolds.plan(CubeHolds.Kind.STRONGHOLD, layout, self.getStructureSeed(), null));
    }
}
