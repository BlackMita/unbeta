package net.unbeta.content.mixin;

import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.unbeta.content.cube.CubePathing;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Cube planet: whether a mob could stand on a spot past an edge is judged by the ground really there. */
@Mixin(EntityNavigation.class)
public abstract class CubeValidSpotMixin {

    @Shadow @Final protected World world;

    @ModifyVariable(method = "isValidPosition", at = @At("HEAD"), argsOnly = true)
    private BlockPos unbeta_cubeValid(BlockPos pos) {
        return CubePathing.realOrSame(this.world, pos);
    }
}
