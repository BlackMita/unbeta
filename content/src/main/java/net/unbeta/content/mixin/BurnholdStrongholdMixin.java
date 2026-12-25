package net.unbeta.content.mixin;

import net.minecraft.world.gen.structure.StrongholdStructure;
import net.minecraft.world.gen.structure.Structure;
import net.unbeta.content.burnhold.Burnholds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** About half of all strongholds are burnholds: same place, same structure, a volcano and its cavern instead. */
@Mixin(StrongholdStructure.class)
public class BurnholdStrongholdMixin {

    @Inject(method = "getStructurePosition", at = @At("HEAD"), cancellable = true)
    private void unbeta_burnhold(Structure.Context context, CallbackInfoReturnable<Optional<Structure.StructurePosition>> cir) {
        if (Burnholds.isBurnhold(context.seed(), context.chunkPos())) cir.setReturnValue(Burnholds.position(context));
    }
}
