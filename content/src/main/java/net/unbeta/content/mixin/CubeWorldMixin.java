package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeSeams;
import net.unbeta.content.cube.CubeStates;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: blocks across a seam (see CubeSeams). Reads outside a wedge give the turned block of the face that
 * owns the position, on the server and on players' games alike; writes there go to that face on the server, and
 * are refused on a player's game (the server's change comes back from the owner's chunk).
 */
@Mixin(World.class)
public abstract class CubeWorldMixin {

    @Inject(method = "getBlockState", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeAcrossSeam(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        if (!cir.getReturnValue().isAir()) return;
        BlockState across = CubeSeams.across((World) (Object) this, pos);
        if (across != null) cir.setReturnValue(across);
    }

    @Inject(method = "getFluidState", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeFluidAcrossSeam(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        if (!cir.getReturnValue().isEmpty()) return;
        BlockState across = CubeSeams.across((World) (Object) this, pos);
        if (across != null) cir.setReturnValue(across.getFluidState());
    }

    @Inject(method = "setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;II)Z", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeSetAcrossSeam(BlockPos pos, BlockState state, int flags, int maxUpdateDepth, CallbackInfoReturnable<Boolean> cir) {
        World world = (World) (Object) this;
        CubeLayout layout = Cube.of(world);
        if (layout == null || !layout.inRegion(pos.getX(), pos.getZ())) return;
        int face = layout.faceIndexAt(pos.getX());
        if (layout.pastWedge(face, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 0.0) return;
        if (layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) return;
        cir.setReturnValue(false);
        if (world.isClient()) return;
        BlockPos owner = CubeSeams.owner(world, layout, pos);
        if (owner == null || CubeSeams.loadedChunk(world, owner) == null) return;
        int to = layout.faceIndexAt(owner.getX());
        // Taking a block away always works; a change to a block only when it can be turned onto the other face.
        if (!state.isAir() && (CubeStates.unturnable(layout, world.getBlockState(owner), to, face) || CubeStates.unturnable(layout, state, face, to))) return;
        cir.setReturnValue(world.setBlockState(owner, CubeStates.turn(layout, state, face, to), flags, maxUpdateDepth));
    }
}
