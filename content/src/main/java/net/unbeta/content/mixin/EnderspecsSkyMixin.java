package net.unbeta.content.mixin;

import net.minecraft.client.render.Camera;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.unbeta.content.client.specs.EnderspecsView;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enderspecs in third person: no sky and no clouds, only the white (EnderspecsFogMixin). */
@Mixin(WorldRenderer.class)
public class EnderspecsSkyMixin {

    @Inject(method = "renderSky(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/render/Camera;ZLjava/lang/Runnable;)V",
            at = @At("HEAD"), cancellable = true)
    private void unbeta_noSky(MatrixStack matrices, Matrix4f projection, float tickDelta, Camera camera, boolean thickFog, Runnable fogCallback, CallbackInfo ci) {
        if (EnderspecsView.thirdPerson()) ci.cancel();
    }

    @Inject(method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V", at = @At("HEAD"), cancellable = true)
    private void unbeta_noClouds(MatrixStack matrices, Matrix4f projection, float tickDelta, double x, double y, double z, CallbackInfo ci) {
        if (EnderspecsView.thirdPerson()) ci.cancel();
    }
}
