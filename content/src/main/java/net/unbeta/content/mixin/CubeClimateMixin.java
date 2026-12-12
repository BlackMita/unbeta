package net.unbeta.content.mixin;

import net.unbeta.content.cube.CubeClimate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: the beta climate is mixed across the edges of the cube, and set by the planet's type (see CubeClimate). */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.world.biome.provider.BiomeProviderBeta$BetaClimateSampler", remap = false)
public abstract class CubeClimateMixin {

    @Inject(method = "sampleNoise", at = @At("HEAD"), cancellable = true, remap = false)
    private void unbeta_cubeClimate(int x, int z, CallbackInfoReturnable<Object> cir) {
        Object mixed = CubeClimate.blended(this, x, z);
        if (mixed != null) cir.setReturnValue(mixed);
    }

    /** A face's own climate, pulled toward its realm when the planet has a type (Six Realms, Ice Planet...). */
    @Inject(method = "sampleNoise", at = @At("RETURN"), cancellable = true, remap = false)
    private void unbeta_cubeRealm(int x, int z, CallbackInfoReturnable<Object> cir) {
        Object own = cir.getReturnValue();
        Object shifted = CubeClimate.realm(this, own, x, z);
        if (shifted != own) cir.setReturnValue(shifted);
    }
}
