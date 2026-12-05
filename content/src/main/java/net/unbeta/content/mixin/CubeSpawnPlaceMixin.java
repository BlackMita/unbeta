package net.unbeta.content.mixin;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.SpawnHelper;
import net.minecraft.world.chunk.Chunk;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: mobs spawn only inside a face's own wedge. Outside it, a face's storage is empty (that ground belongs
 * to the next face), and mobs spawning in that emptiness ended up inside the rock of the next face.
 */
@Mixin(SpawnHelper.class)
public abstract class CubeSpawnPlaceMixin {

    @Inject(method = "isAcceptableSpawnPosition", at = @At("HEAD"), cancellable = true)
    private static void unbeta_cubeInsideWedge(ServerWorld world, Chunk chunk, BlockPos.Mutable pos, double squaredDistance, CallbackInfoReturnable<Boolean> cir) {
        CubeLayout layout = Cube.of(world);
        if (layout != null && !layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) cir.setReturnValue(false);
    }
}
