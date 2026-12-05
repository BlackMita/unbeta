package net.unbeta.content.mixin;

import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.unbeta.content.client.cube.CubeCamera;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: the quick turn of the view after crossing an edge (see CubeCamera). */
@Mixin(GameRenderer.class)
public abstract class CubeCameraMixin {

    @Inject(method = "renderWorld", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/util/math/MatrixStack$Entry;getNormalMatrix()Lorg/joml/Matrix3f;"))
    private void unbeta_cubeTurnView(float tickDelta, long limitTime, MatrixStack matrices, CallbackInfo ci) {
        Quaternionf turn = CubeCamera.current(tickDelta);
        if (turn != null) matrices.multiply(turn);
    }
}
