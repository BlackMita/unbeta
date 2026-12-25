package net.unbeta.content.mixin;

import net.minecraft.client.render.GameRenderer;
import net.unbeta.content.client.burnhold.HeatHaze;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Heat Stroke's shimmer over the world (HeatHaze). */
@Mixin(GameRenderer.class)
public class HeatHazeMixin {

    @ModifyArg(method = "renderWorld", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/GameRenderer;loadProjectionMatrix(Lorg/joml/Matrix4f;)V"))
    private Matrix4f unbeta_shimmer(Matrix4f projection) {
        return HeatHaze.shimmer(projection, 0.0F);
    }

}
