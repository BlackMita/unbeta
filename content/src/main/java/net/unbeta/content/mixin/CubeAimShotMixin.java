package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.CubeLean;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: arrows, snowballs, pearls and the like leave a leaning player along the crosshair (see CubeLean). */
@Mixin(ProjectileEntity.class)
public abstract class CubeAimShotMixin {

    @Inject(method = "setVelocity(Lnet/minecraft/entity/Entity;FFFFF)V", at = @At("RETURN"))
    private void unbeta_cubeAimShot(Entity shooter, float pitch, float yaw, float roll, float speed, float divergence, CallbackInfo ci) {
        ProjectileEntity self = (ProjectileEntity) (Object) this;
        Vec3d v = self.getVelocity();
        Vec3d leaned = CubeLean.crosshair(shooter, v);
        if (leaned != v) self.setVelocity(leaned);
    }
}
