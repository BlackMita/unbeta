package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.unbeta.content.cube.LoadedChunks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Burnt's smoke-plume cleanup looks at a block for every plume in the world, every tick, even at the edge of the
 * loaded area, and the game then stops to generate that chunk on the spot (found by the lag reporter). A block in a
 * chunk that is not loaded reads as air instead.
 */
@Pseudo
@Mixin(targets = "net.pixelbank.burnt.procedures.PlumeAgeCleanupProcedure", remap = false)
public abstract class BurntPlumeNoWaitMixin {

    @Redirect(method = "execute", remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_3218;method_8320(Lnet/minecraft/class_2338;)Lnet/minecraft/class_2680;", remap = false))
    private static BlockState unbeta_noChunkWait(ServerWorld world, BlockPos pos) {
        return LoadedChunks.isLoaded(world, pos.getX() >> 4, pos.getZ() >> 4) ? world.getBlockState(pos) : Blocks.AIR.getDefaultState();
    }
}
