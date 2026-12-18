package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PoweredRailBlock;
import net.minecraft.block.enums.RailShape;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.unbeta.content.rails.CrossingRails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Power along powered rails passes through a powered crossing: straight on, or round onto its other line. As with
 * plain powered rails, a rail is powered only if a line of powered rails reaches redstone within 8 rails, so power
 * never keeps itself going round a crossing once the redstone is gone.
 */
@Mixin(PoweredRailBlock.class)
public abstract class PoweredCrossingPowerMixin {

    @Shadow
    protected abstract boolean isPoweredByOtherRails(World world, BlockPos pos, BlockState state, boolean bl, int distance);

    @Inject(method = "isPoweredByOtherRails(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;ZILnet/minecraft/block/enums/RailShape;)Z",
            at = @At("HEAD"), cancellable = true)
    private void unbeta_throughCrossings(World world, BlockPos pos, boolean bl, int distance, RailShape shape, CallbackInfoReturnable<Boolean> cir) {
        Object self = this;
        if (self != Blocks.POWERED_RAIL && self != CrossingRails.POWERED_CROSSING) return;
        BlockState state = world.getBlockState(pos);
        if (state.isOf(Blocks.POWERED_RAIL)) {
            // A powered rail: as the game has it (the crossing's own search must find it too).
            if (self == Blocks.POWERED_RAIL) return;
            RailShape s = state.get(PoweredRailBlock.SHAPE);
            boolean across = (shape == RailShape.EAST_WEST && (s == RailShape.NORTH_SOUTH || s == RailShape.ASCENDING_NORTH || s == RailShape.ASCENDING_SOUTH))
                    || (shape == RailShape.NORTH_SOUTH && (s == RailShape.EAST_WEST || s == RailShape.ASCENDING_EAST || s == RailShape.ASCENDING_WEST));
            if (across || !state.get(PoweredRailBlock.POWERED)) {
                cir.setReturnValue(false);
                return;
            }
            cir.setReturnValue(world.isReceivingRedstonePower(pos) || this.isPoweredByOtherRails(world, pos, state, bl, distance + 1));
            return;
        }
        if (!state.isOf(CrossingRails.POWERED_CROSSING)) {
            if (self == CrossingRails.POWERED_CROSSING) cir.setReturnValue(false);
            return;
        }
        // A crossing on the way: on through it, straight ahead or off along its other line (never back).
        if (!state.get(PoweredRailBlock.POWERED)) {
            cir.setReturnValue(false);
            return;
        }
        if (world.isReceivingRedstonePower(pos)) {
            cir.setReturnValue(true);
            return;
        }
        RailShape line = shape == RailShape.EAST_WEST ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        RailShape other = line == RailShape.EAST_WEST ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST;
        cir.setReturnValue(this.isPoweredByOtherRails(world, pos, state.with(PoweredRailBlock.SHAPE, line), bl, distance + 1)
                || this.isPoweredByOtherRails(world, pos, state.with(PoweredRailBlock.SHAPE, other), true, distance + 1)
                || this.isPoweredByOtherRails(world, pos, state.with(PoweredRailBlock.SHAPE, other), false, distance + 1));
    }
}
