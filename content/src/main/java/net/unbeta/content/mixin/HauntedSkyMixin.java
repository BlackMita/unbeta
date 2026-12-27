package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.unbeta.content.client.haunted.HauntedSky;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** By a Haunted Village: the sun, the moon, the stars and the sunset fade away (as rain hides them), and the clouds go. */
@Mixin(WorldRenderer.class)
public abstract class HauntedSkyMixin {

    private static final String SKY = "renderSky(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/render/Camera;ZLjava/lang/Runnable;)V";

    @ModifyExpressionValue(method = SKY, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/world/ClientWorld;getRainGradient(F)F"))
    private float unbeta_hauntedNoSun(float rain) {
        return Math.max(rain, Math.min(1, HauntedSky.strength(1) * 1.3F));
    }

    @ModifyExpressionValue(method = SKY, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/DimensionEffects;getFogColorOverride(FF)[F"))
    private float[] unbeta_hauntedNoSunset(float[] glow) {
        float s = Math.min(1, HauntedSky.strength(1) * 1.3F);
        if (glow == null || s <= 0) return glow;
        return s >= 1 ? null : new float[] {glow[0], glow[1], glow[2], glow[3] * (1 - s)};
    }

    @Inject(method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V", at = @At("HEAD"), cancellable = true)
    private void unbeta_hauntedNoClouds(MatrixStack matrices, Matrix4f projection, float tickDelta, double x, double y, double z, CallbackInfo ci) {
        if (HauntedSky.strength(1) > 0.62F) ci.cancel();
    }
}
