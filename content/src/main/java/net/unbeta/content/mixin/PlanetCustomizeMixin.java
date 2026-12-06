package net.unbeta.content.mixin;

import net.minecraft.client.gui.screen.world.LevelScreenProvider;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.world.dimension.DimensionOptions;
import net.unbeta.content.client.planet.PlanetScreen;
import net.unbeta.content.cube.Cube;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Customize button of Create New World, for the Cube Planet world type, opens Customize Planet. */
@Mixin(WorldCreator.class)
public abstract class PlanetCustomizeMixin {

    @Inject(method = "getLevelScreenProvider", at = @At("RETURN"), cancellable = true)
    private void unbeta_planetCustomize(CallbackInfoReturnable<LevelScreenProvider> cir) {
        WorldCreator creator = (WorldCreator) (Object) this;
        boolean cube = creator.getGeneratorOptionsHolder().selectedDimensions().getOrEmpty(DimensionOptions.OVERWORLD)
                .map(o -> o.dimensionTypeEntry().matchesKey(Cube.DIMENSION_TYPE)).orElse(false);
        if (!cube) return;
        cir.setReturnValue((parent, holder) -> new PlanetScreen(parent,
                holder.selectedDimensions().getChunkGenerator(), holder.getCombinedRegistryManager()));
    }
}
