package net.unbeta.content.mixin;

import net.minecraft.world.chunk.light.ChunkSkyLight;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeSkyHeight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: how far down the sky reaches in a column, as the light engine sees it, stops at the bottom of the
 * face's own space. Below it a face region holds only empty air standing for another face's ground; counted open to
 * the sky, it lit caves near the edges. (See CubeLight.)
 */
@Mixin(ChunkSkyLight.class)
public abstract class CubeChunkSkyLightMixin implements CubeSkyHeight {

    @Unique private CubeLayout unbeta$layout;
    @Unique private int unbeta$x0;
    @Unique private int unbeta$z0;

    @Override
    public void unbeta$tag(CubeLayout layout, int x0, int z0) {
        this.unbeta$layout = layout;
        this.unbeta$x0 = x0;
        this.unbeta$z0 = z0;
    }

    @Inject(method = "get(II)I", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeSkyFloor(int x, int z, CallbackInfoReturnable<Integer> cir) {
        CubeLayout layout = this.unbeta$layout;
        if (layout == null) return;
        int sx = this.unbeta$x0 + x, sz = this.unbeta$z0 + z;
        if (!layout.inRegion(sx, sz)) return;
        int floor = layout.wedgeFloor(sx, sz);
        if (floor > cir.getReturnValueI()) cir.setReturnValue(floor);
    }
}
