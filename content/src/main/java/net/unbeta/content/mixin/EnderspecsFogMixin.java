package net.unbeta.content.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.FogShape;
import net.minecraft.client.world.ClientWorld;
import net.unbeta.content.client.specs.EnderspecsView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Enderspecs in third person: what blindness looks like, but white. You see just round yourself, and past that all is
 * white (over real blindness too, while it lasts).
 */
@Mixin(BackgroundRenderer.class)
public class EnderspecsFogMixin {

    @Shadow private static float red;
    @Shadow private static float green;
    @Shadow private static float blue;

    @Inject(method = "render", at = @At("TAIL"))
    private static void unbeta_whiteFog(Camera camera, float tickDelta, ClientWorld world, int viewDistance, float skyDarkness, CallbackInfo ci) {
        if (!EnderspecsView.thirdPerson()) return;
        red = green = blue = 1.0F;
        RenderSystem.clearColor(1.0F, 1.0F, 1.0F, 0.0F);
    }

    @Inject(method = "applyFog", at = @At("TAIL"))
    private static void unbeta_closeFog(Camera camera, BackgroundRenderer.FogType fogType, float viewDistance, boolean thickFog, float tickDelta, CallbackInfo ci) {
        if (!EnderspecsView.thirdPerson()) return;
        // As blindness: everything gone by 5 blocks (the sky at once).
        RenderSystem.setShaderFogStart(fogType == BackgroundRenderer.FogType.FOG_SKY ? 0.0F : 1.25F);
        RenderSystem.setShaderFogEnd(5.0F);
        RenderSystem.setShaderFogShape(FogShape.SPHERE);
    }
}
