package net.unbeta.content.mixin;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.state.property.Property;
import net.unbeta.content.rails.CrossingRails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A minecart on a crossing rides the line it is going along; a powered crossing boosts (or brakes) like a powered rail. */
@Mixin(AbstractMinecartEntity.class)
public abstract class CrossingCartMixin {

    @Redirect(method = {"moveOnRail", "snapPositionToRail", "snapPositionToRailWithOffset"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;get(Lnet/minecraft/state/property/Property;)Ljava/lang/Comparable;"))
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Comparable unbeta_crossingLine(BlockState state, Property property) {
        if (CrossingRails.isCrossing(state) && property == ((AbstractRailBlock) state.getBlock()).getShapeProperty()) {
            return CrossingRails.axisFor(((AbstractMinecartEntity) (Object) this).getVelocity());
        }
        return state.get(property);
    }

    @Redirect(method = "moveOnRail", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;isOf(Lnet/minecraft/block/Block;)Z"))
    private boolean unbeta_poweredCrossing(BlockState state, Block block) {
        if (block == Blocks.POWERED_RAIL) return CrossingRails.isPoweredRail(state);
        return state.isOf(block);
    }
}
