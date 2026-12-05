package net.unbeta.content.mixin;

import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.util.math.BlockPos;
import net.unbeta.content.cube.CubePathing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Cube planet: how much a mob likes a spot to wander to (grass for animals, light, darkness for monsters) is judged
 * by the ground really there, past an edge too, so animals pick grass on the next face as readily as on their own.
 */
@Mixin(PathAwareEntity.class)
public abstract class CubeWanderFavorMixin {

    @ModifyVariable(method = "getPathfindingFavor(Lnet/minecraft/util/math/BlockPos;)F", at = @At("HEAD"), argsOnly = true)
    private BlockPos unbeta_cubeFavor(BlockPos pos) {
        return CubePathing.realOrSame(((PathAwareEntity) (Object) this).getWorld(), pos);
    }
}
