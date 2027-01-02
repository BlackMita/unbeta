package net.unbeta.content.mixin;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Redstone torches take as long to break as Unbeta's own torches (hardness 0.3, not 0). */
@Mixin(AbstractBlock.class)
public abstract class RedstoneTorchHardnessMixin {

    @Inject(method = "calcBlockBreakingDelta", at = @At("HEAD"), cancellable = true)
    private void unbeta_redstoneTorch(BlockState state, PlayerEntity player, BlockView world, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (!state.isOf(Blocks.REDSTONE_TORCH) && !state.isOf(Blocks.REDSTONE_WALL_TORCH)) return;
        cir.setReturnValue(player.getBlockBreakingSpeed(state) / 0.3F / 30.0F);
    }
}
