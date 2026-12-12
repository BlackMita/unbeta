package net.unbeta.content.mixin;

import net.minecraft.server.command.LocateCommand;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: /locate says how far a place is over the planet's surface, not across the flat storage of its faces. */
@Mixin(LocateCommand.class)
public abstract class CubeLocateDistanceMixin {

    @Inject(method = "getDistance", at = @At("HEAD"), cancellable = true)
    private static void unbeta_cubeLocateDistance(int x1, int z1, int x2, int z2, CallbackInfoReturnable<Float> cir) {
        CubeLayout layout = Cube.layout();
        if (layout != null) cir.setReturnValue((float) layout.surfaceDistance(x1, z1, x2, z2));
    }
}
