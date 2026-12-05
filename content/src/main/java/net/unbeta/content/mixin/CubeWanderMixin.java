package net.unbeta.content.mixin;

import net.minecraft.entity.ai.NavigationConditions;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.util.math.BlockPos;
import net.unbeta.content.cube.CubePathing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Cube planet: a mob picking a spot to wander to judges a spot past an edge by the ground really there. */
@Mixin(NavigationConditions.class)
public abstract class CubeWanderMixin {

    @ModifyVariable(method = "isWaterAt", at = @At("HEAD"), argsOnly = true)
    private static BlockPos unbeta_cubeWater(BlockPos pos, PathAwareEntity mob) {
        return CubePathing.realOrSame(mob.getWorld(), pos);
    }

    @ModifyVariable(method = "hasPathfindingPenalty", at = @At("HEAD"), argsOnly = true)
    private static BlockPos unbeta_cubePenalty(BlockPos pos, PathAwareEntity mob) {
        return CubePathing.realOrSame(mob.getWorld(), pos);
    }

    @ModifyVariable(method = "isSolidAt", at = @At("HEAD"), argsOnly = true)
    private static BlockPos unbeta_cubeSolid(BlockPos pos, PathAwareEntity mob) {
        return CubePathing.realOrSame(mob.getWorld(), pos);
    }
}
