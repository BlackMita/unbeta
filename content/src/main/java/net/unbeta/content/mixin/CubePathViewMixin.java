package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkCache;
import net.minecraft.world.chunk.WorldChunk;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.LoadedChunks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: the snapshot of blocks a mob plans its walk on. Past the edge of its face the mob sees the next face
 * laid out flat (CubeLayout.unfold) instead of the drop where the cube bends away, so it plans walks over edges as
 * over any ground. Ground not loaded counts as a wall.
 */
@Mixin(ChunkCache.class)
public abstract class CubePathViewMixin {

    @Shadow @Final protected World world;

    @Unique
    private BlockPos unbeta_real(CubeLayout layout, BlockPos pos) {
        int g = layout.unfoldedFace(pos.getX(), pos.getY(), pos.getZ());
        if (g >= 0) {
            int f = layout.faceIndexAt(pos.getX());
            return BlockPos.ofFloored(layout.unfold(f, g, new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)));
        }
        // Over the face but on the far side of the slanted dividing line (the blocks along the edge): kept by the
        // next face, as the world itself reads them.
        if (!layout.inRegion(pos.getX(), pos.getZ()) || layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) return null;
        int[] out = new int[3];
        if (!layout.ownerStorage(pos.getX(), pos.getY(), pos.getZ(), out)) return null;
        return new BlockPos(out[0], out[1], out[2]);
    }

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubePathBlock(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        CubeLayout layout = Cube.of(this.world);
        if (layout == null) return;
        BlockPos real = this.unbeta_real(layout, pos);
        if (real == null) return;
        WorldChunk chunk = LoadedChunks.get(this.world, real.getX() >> 4, real.getZ() >> 4);
        BlockState state = chunk == null ? Blocks.STONE.getDefaultState() : chunk.getBlockState(real);
        // The column right on the edge: laid flat it is the next face's first column, but a mob walking over meets
        // what really stands there too (a hill reaching over the edge, say). Whatever is solid in either counts.
        if (state.isAir() && layout.unfoldedFace(pos.getX(), pos.getY(), pos.getZ(), false) < 0) {
            // Read where the block really is: this face's own column when it lies inside the face, else wherever
            // the next face keeps it.
            BlockPos there = null;
            if (layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) {
                there = pos;
            } else {
                int[] out = new int[3];
                if (layout.ownerStorage(pos.getX(), pos.getY(), pos.getZ(), out)) there = new BlockPos(out[0], out[1], out[2]);
            }
            if (there != null) {
                WorldChunk c2 = LoadedChunks.get(this.world, there.getX() >> 4, there.getZ() >> 4);
                if (c2 != null && !c2.getBlockState(there).isAir()) state = c2.getBlockState(there);
            }
        }
        cir.setReturnValue(state);
    }

    /**
     * Whether a mob's body fits at a spot is checked chunk by chunk, reading each chunk directly; on the cube it
     * reads through this snapshot instead, so past an edge it finds the same flat ground as above.
     */
    @Inject(method = "getChunkAsView", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubePathChunk(int chunkX, int chunkZ, CallbackInfoReturnable<net.minecraft.world.BlockView> cir) {
        if (Cube.of(this.world) != null) cir.setReturnValue((net.minecraft.world.BlockView) this);
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubePathFluid(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        CubeLayout layout = Cube.of(this.world);
        if (layout == null) return;
        BlockPos real = this.unbeta_real(layout, pos);
        if (real == null) return;
        WorldChunk chunk = LoadedChunks.get(this.world, real.getX() >> 4, real.getZ() >> 4);
        cir.setReturnValue(chunk == null ? Fluids.EMPTY.getDefaultState() : chunk.getFluidState(real));
    }
}
