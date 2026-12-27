package net.unbeta.content.mixin;

import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.client.haunted.HauntedSky;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** By a Haunted Village: its sky overhead, and clouds that melt into it. */
@Mixin(ClientWorld.class)
public abstract class HauntedSkyColorMixin {

    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void unbeta_hauntedSky(Vec3d camera, float tickDelta, CallbackInfoReturnable<Vec3d> cir) {
        float s = HauntedSky.strength(tickDelta);
        if (s > 0) cir.setReturnValue(cir.getReturnValue().lerp(HauntedSky.sky((ClientWorld) (Object) this, tickDelta, false), s));
    }

    @Inject(method = "getCloudsColor", at = @At("RETURN"), cancellable = true)
    private void unbeta_hauntedClouds(float tickDelta, CallbackInfoReturnable<Vec3d> cir) {
        float s = HauntedSky.strength(tickDelta);
        if (s > 0) cir.setReturnValue(cir.getReturnValue().lerp(HauntedSky.sky((ClientWorld) (Object) this, tickDelta, false), Math.min(1, s * 1.6F)));
    }
}
