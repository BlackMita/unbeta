package net.unbeta.content.mixin;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import net.unbeta.content.client.haunted.HauntedSky;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** By a Haunted Village: grass and leaves yellow, as if dead (whichever way the game, or the beta terrain, coloured it). */
@Mixin(BlockColors.class)
public class HauntedColorsMixin {

    @Inject(method = "getColor(Lnet/minecraft/block/BlockState;Lnet/minecraft/world/BlockRenderView;Lnet/minecraft/util/math/BlockPos;I)I",
            at = @At("RETURN"), cancellable = true)
    private void unbeta_deadGrass(BlockState state, BlockRenderView world, BlockPos pos, int tintIndex, CallbackInfoReturnable<Integer> cir) {
        if (pos == null || world == null) return;
        Block b = state.getBlock();
        if (b != Blocks.GRASS_BLOCK && b != Blocks.GRASS && b != Blocks.FERN && b != Blocks.TALL_GRASS && b != Blocks.LARGE_FERN
                && !(b instanceof net.minecraft.block.LeavesBlock)) return;
        int c = cir.getReturnValueI(), t = c == -1 ? c : HauntedSky.tint(c, pos, false);
        if (t != c) cir.setReturnValue(t);
    }
}
