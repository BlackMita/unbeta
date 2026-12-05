package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.CubeLean;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: a leaning player's look (what they target and break) follows the crosshair (see CubeLean). */
@Mixin(Entity.class)
public abstract class CubeAimLookMixin {

    @Inject(method = "getRotationVec(F)Lnet/minecraft/util/math/Vec3d;", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeAimLook(float tickDelta, CallbackInfoReturnable<Vec3d> cir) {
        Vec3d look = cir.getReturnValue();
        Vec3d leaned = CubeLean.crosshair((Entity) (Object) this, look);
        if (leaned != look) cir.setReturnValue(leaned);
    }
}
