package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockCollisionSpliterator;
import net.minecraft.world.BlockView;
import net.minecraft.world.CollisionView;
import net.minecraft.world.World;
import net.unbeta.content.cube.CubeSeams;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Cube planet: entities collide with the ground across a seam (collisions read chunks directly, not the world). */
@Mixin(BlockCollisionSpliterator.class)
public abstract class CubeCollisionMixin {

    @Shadow @Final private CollisionView world;

    @Redirect(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/BlockView;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState unbeta_cubeCollideAcross(BlockView chunk, BlockPos pos) {
        BlockState state = chunk.getBlockState(pos);
        if (state.isAir() && this.world instanceof World w) {
            BlockState across = CubeSeams.across(w, pos);
            if (across != null) return across;
        }
        return state;
    }
}
