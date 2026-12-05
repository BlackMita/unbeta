package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.CubeDistance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: distances between entities and places are measured over the cube (see CubeDistance). */
@Mixin(Entity.class)
public abstract class CubeEntityDistanceMixin {

    @Inject(method = "squaredDistanceTo(DDD)D", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeDistPoint(double x, double y, double z, CallbackInfoReturnable<Double> cir) {
        Entity self = (Entity) (Object) this;
        Vec3d at = CubeDistance.seenFrom(self, x, y, z);
        if (at != null) cir.setReturnValue(self.getPos().squaredDistanceTo(at));
    }

    @Inject(method = "squaredDistanceTo(Lnet/minecraft/util/math/Vec3d;)D", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeDistVec(Vec3d v, CallbackInfoReturnable<Double> cir) {
        Entity self = (Entity) (Object) this;
        Vec3d at = CubeDistance.seenFrom(self, v.x, v.y, v.z);
        if (at != null) cir.setReturnValue(self.getPos().squaredDistanceTo(at));
    }

    @Inject(method = "squaredDistanceTo(Lnet/minecraft/entity/Entity;)D", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeDistEntity(Entity other, CallbackInfoReturnable<Double> cir) {
        Entity self = (Entity) (Object) this;
        Vec3d at = CubeDistance.seenFrom(self, other.getX(), other.getY(), other.getZ());
        if (at != null) cir.setReturnValue(self.getPos().squaredDistanceTo(at));
    }

    @Inject(method = "distanceTo(Lnet/minecraft/entity/Entity;)F", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeDistEntityF(Entity other, CallbackInfoReturnable<Float> cir) {
        Entity self = (Entity) (Object) this;
        Vec3d at = CubeDistance.seenFrom(self, other.getX(), other.getY(), other.getZ());
        if (at != null) cir.setReturnValue((float) self.getPos().distanceTo(at));
    }
}
