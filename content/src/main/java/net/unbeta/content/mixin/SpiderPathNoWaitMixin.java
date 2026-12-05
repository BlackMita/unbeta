package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.unbeta.content.cube.LoadedChunks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Nyf's Spiders: a climbing spider planning its path looks at blocks without checking that their chunk is loaded,
 * and at the edge of the loaded area the game then stopped to generate the chunk on the spot (a 4.6 second freeze,
 * found by the lag reporter). A block in a chunk that is not loaded reads as air instead.
 */
@Pseudo
@Mixin(targets = "com.nyfaria.nyfsspiders.common.entity.movement.AdvancedClimberPathNavigator", remap = false)
public abstract class SpiderPathNoWaitMixin {

    @Redirect(method = "isPositionClear", remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/class_1937;method_8320(Lnet/minecraft/class_2338;)Lnet/minecraft/class_2680;", remap = false))
    private BlockState unbeta_noChunkWait(World world, BlockPos pos) {
        return LoadedChunks.isLoaded(world, pos.getX() >> 4, pos.getZ() >> 4) ? world.getBlockState(pos) : Blocks.AIR.getDefaultState();
    }
}
