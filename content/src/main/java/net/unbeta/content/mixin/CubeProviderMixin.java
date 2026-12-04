package net.unbeta.content.mixin;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeSettingsFlag;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/** Cube planet: a Moderner Beta terrain maker knows when it makes a cube world (its settings are unbeta-content:cube). */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.api.world.chunk.ChunkProvider", remap = false)
public abstract class CubeProviderMixin implements CubeSettingsFlag {

    @Shadow(remap = false) @Final protected RegistryEntry<ChunkGeneratorSettings> generatorSettings;

    @Override
    public boolean unbeta$cubeSettings() {
        return this.generatorSettings.matchesKey(Cube.SETTINGS);
    }
}
