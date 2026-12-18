package net.unbeta.content.mixin;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.RailPlacementHelper;
import net.minecraft.block.enums.RailShape;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.unbeta.content.rails.CrossingRails;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * How rails join up, for crossings: a crossing joins all four ways, any rail beside it may lead onto it, and nothing
 * beside it ever reshapes it.
 */
@Mixin(RailPlacementHelper.class)
public abstract class RailPlacementHelperMixin {

    @Shadow @Final private AbstractRailBlock block;
    @Shadow @Final private BlockPos pos;
    @Shadow @Final private List<BlockPos> neighbors;

    private boolean unbeta_crossing() {
        return this.block == CrossingRails.CROSSING || this.block == CrossingRails.POWERED_CROSSING;
    }

    @Inject(method = "computeNeighbors", at = @At("TAIL"))
    private void unbeta_crossingNeighbors(RailShape shape, CallbackInfo ci) {
        if (!this.unbeta_crossing()) return;
        this.neighbors.clear();
        for (Direction d : Direction.Type.HORIZONTAL) this.neighbors.add(this.pos.offset(d));
    }

    @Inject(method = "canConnect(Lnet/minecraft/block/RailPlacementHelper;)Z", at = @At("HEAD"), cancellable = true)
    private void unbeta_crossingAccepts(RailPlacementHelper other, CallbackInfoReturnable<Boolean> cir) {
        if (this.unbeta_crossing()) cir.setReturnValue(true);
    }

    @Inject(method = "computeRailShape", at = @At("HEAD"), cancellable = true)
    private void unbeta_crossingKeepsShape(RailPlacementHelper other, CallbackInfo ci) {
        if (this.unbeta_crossing()) ci.cancel();
    }

    @Inject(method = "updateBlockState", at = @At("HEAD"), cancellable = true)
    private void unbeta_crossingNotReshaped(boolean powered, boolean forceUpdate, RailShape shape, CallbackInfoReturnable<RailPlacementHelper> cir) {
        if (this.unbeta_crossing()) cir.setReturnValue((RailPlacementHelper) (Object) this);
    }
}
