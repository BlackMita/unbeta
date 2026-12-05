package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet, while features and structures generate: outside the wedge of its face, a region holds nothing,
 * but in the cube it is the terrain of other faces. Features see a simple version of that terrain (stone below the
 * cube's surface, air above) and cannot write there, so nothing grows out of the wedge wall or spills into another
 * face's space. (From Cubism.) The hollow inside the bedrock core reads as bedrock and takes no writes either.
 */
@Mixin(ChunkRegion.class)
public abstract class CubeRegionMixin {

    @Unique private CubeLayout unbeta_cube;
    @Unique private boolean unbeta_cubeChecked;

    @Unique
    private @Nullable CubeLayout unbeta_cube() {
        if (!this.unbeta_cubeChecked) {
            this.unbeta_cube = Cube.of(((ChunkRegion) (Object) this).toServerWorld());
            this.unbeta_cubeChecked = true;
        }
        return this.unbeta_cube;
    }

    @Unique
    private @Nullable BlockState unbeta_outside(BlockPos pos) {
        CubeLayout layout = this.unbeta_cube();
        if (layout == null) return null;
        if (layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) {
            // Inside the hollow of the bedrock core: nothing grows or is built there.
            int[] c = new int[3];
            layout.toCube(layout.faceIndexAt(pos.getX()), pos.getX(), pos.getY(), pos.getZ(), c);
            return layout.cubeLevel(c[0], c[1], c[2]) <= layout.coreRadius ? Blocks.BEDROCK.getDefaultState() : null;
        }
        if (!layout.inRegion(pos.getX(), pos.getZ())) return Blocks.AIR.getDefaultState();
        int[] cube = new int[3];
        layout.toCube(layout.faceIndexAt(pos.getX()), pos.getX(), pos.getY(), pos.getZ(), cube);
        return layout.cubeLevel(cube[0], cube[1], cube[2]) < layout.radius ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState();
    }

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeOutsideBlock(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        BlockState state = this.unbeta_outside(pos);
        if (state != null) cir.setReturnValue(state);
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeOutsideFluid(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        if (this.unbeta_outside(pos) != null) cir.setReturnValue(Fluids.EMPTY.getDefaultState());
    }

    @Inject(method = "setBlockState", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeNoWriteOutside(BlockPos pos, BlockState state, int flags, int maxUpdateDepth, CallbackInfoReturnable<Boolean> cir) {
        if (this.unbeta_outside(pos) != null) cir.setReturnValue(false);
    }
}
