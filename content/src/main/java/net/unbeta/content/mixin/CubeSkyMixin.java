package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.unbeta.content.client.cube.CubeSky;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: the sky and clouds drawn about the viewer, with no sun or moon (see CubeSky). */
@Mixin(WorldRenderer.class)
public abstract class CubeSkyMixin {

    @Unique private boolean unbeta_skyPushed;
    @Unique private boolean unbeta_cloudsPushed;

    @Inject(method = "renderSky(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/render/Camera;ZLjava/lang/Runnable;)V", at = @At("HEAD"))
    private void unbeta_cubeSkyBegin(MatrixStack matrices, Matrix4f projection, float tickDelta, Camera camera, boolean thickFog, Runnable fog, CallbackInfo ci) {
        this.unbeta_skyPushed = CubeSky.active();
        if (!this.unbeta_skyPushed) return;
        CubeSky.update(camera.getPos());
        matrices.push();
        matrices.multiplyPositionMatrix(CubeSky.skyToView(tickDelta));
    }

    @Inject(method = "renderSky(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/render/Camera;ZLjava/lang/Runnable;)V", at = @At("RETURN"))
    private void unbeta_cubeSkyEnd(MatrixStack matrices, Matrix4f projection, float tickDelta, Camera camera, boolean thickFog, Runnable fog, CallbackInfo ci) {
        if (this.unbeta_skyPushed) matrices.pop();
        this.unbeta_skyPushed = false;
    }

    /** The sunrise glow, the sun and the moon (the three drawn this way in the sky) are left out. */
    @WrapOperation(method = "renderSky(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/render/Camera;ZLjava/lang/Runnable;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/BufferRenderer;drawWithGlobalProgram(Lnet/minecraft/client/render/BufferBuilder$BuiltBuffer;)V"))
    private void unbeta_cubeNoSun(BufferBuilder.BuiltBuffer buffer, Operation<Void> original) {
        if (CubeSky.active()) buffer.release();
        else original.call(buffer);
    }

    @Inject(method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V", at = @At("HEAD"))
    private void unbeta_cubeCloudsBegin(MatrixStack matrices, Matrix4f projection, float tickDelta, double x, double y, double z, CallbackInfo ci) {
        this.unbeta_cloudsPushed = CubeSky.active();
        if (!this.unbeta_cloudsPushed) return;
        matrices.push();
        matrices.multiplyPositionMatrix(CubeSky.skyToView(tickDelta));
    }

    @Inject(method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V", at = @At("RETURN"))
    private void unbeta_cubeCloudsEnd(MatrixStack matrices, Matrix4f projection, float tickDelta, double x, double y, double z, CallbackInfo ci) {
        if (this.unbeta_cloudsPushed) matrices.pop();
        this.unbeta_cloudsPushed = false;
    }

    @ModifyVariable(method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private double unbeta_cubeCloudsX(double x) {
        return CubeSky.active() ? CubeSky.skyX() : x;
    }

    @ModifyVariable(method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V", at = @At("HEAD"), ordinal = 2, argsOnly = true)
    private double unbeta_cubeCloudsZ(double z) {
        return CubeSky.active() ? CubeSky.skyZ() : z;
    }
}
