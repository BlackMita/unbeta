package net.unbeta.content.mixin;

import net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeHolds;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: villages are spread over the six faces by the planet's size (CubeHolds), at least two. */
@Mixin(RandomSpreadStructurePlacement.class)
public abstract class CubeVillagePlacementMixin {

    @Inject(method = "isStartChunk", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeVillages(StructurePlacementCalculator calculator, int chunkX, int chunkZ, CallbackInfoReturnable<Boolean> cir) {
        CubeLayout layout = Cube.layout();
        if (layout == null || ((StructurePlacementSaltAccess) this).unbeta$salt() != CubeHolds.VILLAGE_SALT) return;
        cir.setReturnValue(CubeHolds.isStart(CubeHolds.Kind.VILLAGE, layout, calculator.getStructureSeed(), chunkX, chunkZ,
                CubeHolds.tester(CubeHolds.Kind.VILLAGE)));
    }
}
