package net.unbeta.content.mixin;

import net.minecraft.block.AbstractBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.unbeta.content.striker.RedstoneStriker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Redstone Striker's pulse: the spot in front of the struck side gives power as a pressed button there would. */
@Mixin(AbstractBlock.AbstractBlockState.class)
public abstract class StrikerPowerMixin {

    @Inject(method = "getWeakRedstonePower", at = @At("HEAD"), cancellable = true)
    private void unbeta_strikerWeak(BlockView world, BlockPos pos, Direction direction, CallbackInfoReturnable<Integer> cir) {
        int p = RedstoneStriker.weak(world, pos);
        if (p >= 0) cir.setReturnValue(p);
    }

    @Inject(method = "getStrongRedstonePower", at = @At("HEAD"), cancellable = true)
    private void unbeta_strikerStrong(BlockView world, BlockPos pos, Direction direction, CallbackInfoReturnable<Integer> cir) {
        int p = RedstoneStriker.strong(world, pos, direction);
        if (p >= 0) cir.setReturnValue(p);
    }
}
