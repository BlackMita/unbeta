package net.unbeta.content.mixin;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the world is being made, what a neighbouring chunk adds later never breaks a railway already laid: a tree
 * there puts no log over a rail, and a lake or spring there takes away no rail nor the ground under one. (A chunk's
 * trees and lakes may reach a little into the chunks around it, which can have been made already.)
 */
@Mixin(ChunkRegion.class)
public abstract class RailWorldgenGuardMixin {

    @Inject(method = "setBlockState", at = @At("HEAD"), cancellable = true)
    private void unbeta_spareRails(BlockPos pos, BlockState state, int flags, int maxUpdateDepth, CallbackInfoReturnable<Boolean> cir) {
        ChunkRegion self = (ChunkRegion) (Object) this;
        if (state.isIn(BlockTags.LOGS)) {
            if (rail(self, pos.down()) || rail(self, pos.down(2))) cir.setReturnValue(false);
            return;
        }
        if (!state.isAir() && state.getFluidState().isEmpty()) return;
        if (rail(self, pos) || rail(self, pos.up())) cir.setReturnValue(false);
    }

    private static boolean rail(ChunkRegion region, BlockPos pos) {
        return region.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4) && region.getBlockState(pos).getBlock() instanceof AbstractRailBlock;
    }
}
