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
 * Stonecutter Damage Fix looks at the blocks around every living thing in the world, every tick, even one standing
 * at the edge of the loaded area, and the game then stops to generate the next chunk on the spot (up to many
 * seconds, found by the lag reporter). A block in a chunk that is not loaded reads as air instead.
 */
@Pseudo
@Mixin(targets = "net.jfdjgd.stonecutterdamagefix.StoneCutterDamageFix", remap = false)
public abstract class StoneCutterFixNoWaitMixin {

    @Redirect(method = {"checkFloor", "checkWall", "checkCeiling"}, remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_3218;method_8320(Lnet/minecraft/class_2338;)Lnet/minecraft/class_2680;", remap = false))
    private BlockState unbeta_noChunkWait(ServerWorld world, BlockPos pos) {
        return LoadedChunks.isLoaded(world, pos.getX() >> 4, pos.getZ() >> 4) ? world.getBlockState(pos) : Blocks.AIR.getDefaultState();
    }
}
