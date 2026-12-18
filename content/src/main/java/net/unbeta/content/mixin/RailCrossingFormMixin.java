package net.unbeta.content.mixin;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.unbeta.content.rails.CrossingRails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After a rail is placed or something beside it changes: with a rail on all four sides, it becomes a crossing. */
@Mixin(AbstractRailBlock.class)
public abstract class RailCrossingFormMixin {

    @Inject(method = "onBlockAdded", at = @At("TAIL"))
    private void unbeta_formOnPlace(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify, CallbackInfo ci) {
        CrossingRails.check(world, pos);
    }

    @Inject(method = "neighborUpdate", at = @At("TAIL"))
    private void unbeta_formOnChange(BlockState state, World world, BlockPos pos, Block sourceBlock, BlockPos sourcePos, boolean notify, CallbackInfo ci) {
        CrossingRails.check(world, pos);
    }
}
