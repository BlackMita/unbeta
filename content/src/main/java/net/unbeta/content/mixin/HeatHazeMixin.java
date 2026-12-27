package net.unbeta.content.mixin;

import net.minecraft.client.render.GameRenderer;
import net.unbeta.content.client.burnhold.HeatHaze;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Heat Stroke's waves over the finished picture of the world, before the hotbar and menus are drawn (HeatHaze). */
@Mixin(GameRenderer.class)
public class HeatHazeMixin {

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/WorldRenderer;drawEntityOutlinesFramebuffer()V", shift = At.Shift.AFTER))
    private void unbeta_heatWaves(float tickDelta, long startTime, boolean tick, CallbackInfo ci) {
        HeatHaze.draw(tickDelta);
        net.unbeta.content.client.specs.EnderspecsView.draw(tickDelta);
    }
}
