package net.unbeta.content.mixin;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.EntityShapeContext;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecarts roll through leaves. A tree beside a railway can grow its leaves over the track (the tree of a chunk
 * made after the rails were laid); a branch must not stop a train.
 */
@Mixin(AbstractBlock.class)
public class LeavesCartMixin {

    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void unbeta_cartsThroughLeaves(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx,
                                           CallbackInfoReturnable<VoxelShape> cir) {
        if (!(state.getBlock() instanceof LeavesBlock)) return;
        if (ctx instanceof EntityShapeContext entity && entity.getEntity() instanceof AbstractMinecartEntity) {
            cir.setReturnValue(VoxelShapes.empty());
        }
    }
}
