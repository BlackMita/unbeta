package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.chunk.ChunkRendererRegion;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.World;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: the light a block's side is drawn with, when that side faces over the line into the next face's
 * space, is the light of the block really there (on the next face), not of the empty air stored beside it. So the
 * sides and corners of blocks along an edge are shaded like any others.
 */
@Mixin(WorldRenderer.class)
public abstract class CubeSeamLightMixin {

    @Inject(method = "getLightmapCoordinates(Lnet/minecraft/world/BlockRenderView;Lnet/minecraft/block/BlockState;Lnet/minecraft/util/math/BlockPos;)I",
            at = @At("HEAD"), cancellable = true)
    private static void unbeta_cubeSeamLight(BlockRenderView view, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        World world = view instanceof ChunkRendererRegion region ? ((CubeRegionWorldAccess) region).unbeta$world()
                : view instanceof World w ? w : null;
        if (world == null) return;
        CubeLayout layout = Cube.of(world);
        if (layout == null || layout.wedgeSide(pos.getX(), pos.getY(), pos.getZ()) != 0) return;
        int[] out = new int[3];
        if (!layout.ownerStorage(pos.getX(), pos.getY(), pos.getZ(), out)) return;
        if (out[1] < world.getBottomY() || out[1] >= world.getTopY()) return;
        cir.setReturnValue(WorldRenderer.getLightmapCoordinates(view, state, new BlockPos(out[0], out[1], out[2])));
    }
}
