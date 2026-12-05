package net.unbeta.content.mixin;

import net.minecraft.entity.ai.control.LookControl;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.CubeDistance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: a mob looking at something on the next face turns its head to where that really is. */
@Mixin(LookControl.class)
public abstract class CubeLookMixin {

    @Shadow @Final protected MobEntity entity;
    @Shadow protected double x;
    @Shadow protected double y;
    @Shadow protected double z;

    @Inject(method = "lookAt(DDDFF)V", at = @At("TAIL"))
    private void unbeta_cubeLook(double x, double y, double z, float maxYaw, float maxPitch, CallbackInfo ci) {
        Vec3d at = CubeDistance.seenFrom(this.entity, x, y, z);
        if (at == null) return;
        this.x = at.x;
        this.y = at.y;
        this.z = at.z;
    }
}
