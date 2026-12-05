package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Cube planet: the last tidy-up of a newly loaded chunk (the shape updates of water, leaves and the like) leaves the
 * empty band past the edge of its face alone. That band is the next face's ground, kept elsewhere, and writing to it
 * goes to that face: the tidy-up turned real trees, ground and water tops of the next face into air.
 */
@Mixin(WorldChunk.class)
public abstract class CubePostProcessMixin {

    private static boolean unbeta$outside(World world, BlockPos pos) {
        CubeLayout layout = Cube.of(world);
        return layout != null && !layout.insideWedge(pos.getX(), pos.getY(), pos.getZ());
    }

    @Redirect(method = "runPostProcessing", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;I)Z"))
    private boolean unbeta_cubeKeepOutside(World world, BlockPos pos, BlockState state, int flags) {
        if (unbeta$outside(world, pos)) return false;
        return world.setBlockState(pos, state, flags);
    }

    @Redirect(method = "runPostProcessing", at = @At(value = "INVOKE", target = "Lnet/minecraft/fluid/FluidState;onScheduledTick(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;)V"))
    private void unbeta_cubeKeepOutsideFluid(FluidState fluid, World world, BlockPos pos) {
        if (!unbeta$outside(world, pos)) fluid.onScheduledTick(world, pos);
    }
}
