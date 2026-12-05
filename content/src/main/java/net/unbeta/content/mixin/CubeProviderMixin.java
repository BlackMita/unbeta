package net.unbeta.content.mixin;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeSettingsFlag;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: a Moderner Beta terrain maker knows when it makes a cube world (its settings are unbeta-content:cube). */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.api.world.chunk.ChunkProvider", remap = false)
public abstract class CubeProviderMixin implements CubeSettingsFlag {

    @Shadow(remap = false) @Final protected RegistryEntry<ChunkGeneratorSettings> generatorSettings;

    @Override
    public boolean unbeta$cubeSettings() {
        return this.generatorSettings.matchesKey(Cube.SETTINGS);
    }

    /** A chunk of nothing but sky gets no surface, caves, features or mobs (Moderner Beta asks before each). */
    @Inject(method = "skipChunk", at = @At("RETURN"), cancellable = true, remap = false)
    private void unbeta_cubeSkipSky(int chunkX, int chunkZ, @Coerce Object step, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || !Cube.active() || !this.unbeta$cubeSettings()) return;
        net.unbeta.content.cube.CubeLayout layout = Cube.layout();
        if (layout != null && layout.skyChunk(chunkX, chunkZ)) cir.setReturnValue(true);
    }
}
