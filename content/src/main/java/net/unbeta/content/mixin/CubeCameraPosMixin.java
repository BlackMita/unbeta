package net.unbeta.content.mixin;

import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.unbeta.content.client.cube.CubeCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cube planet: for a moment after crossing an edge, the camera starts where the eyes were just before the crossing
 * (the body turns about the feet, so the eyes jump a little) and glides to where they are now.
 */
@Mixin(Camera.class)
public abstract class CubeCameraPosMixin {

    @Shadow public abstract Vec3d getPos();

    @Shadow protected abstract void setPos(Vec3d pos);

    @Inject(method = "update", at = @At("TAIL"))
    private void unbeta_cubeGlide(BlockView area, Entity focusedEntity, boolean thirdPerson, boolean inverseView, float tickDelta, CallbackInfo ci) {
        if (thirdPerson) return;
        Vec3d offset = CubeCamera.offset(tickDelta);
        if (offset != null) this.setPos(this.getPos().add(offset));
    }
}
