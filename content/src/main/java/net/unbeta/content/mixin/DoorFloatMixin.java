package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every door floats, as an Obsidian Door does: it needs no block under it, to be placed or to stay. (Its two halves still need each other.) */
@Mixin(DoorBlock.class)
public abstract class DoorFloatMixin {

    @Inject(method = "canPlaceAt", at = @At("HEAD"), cancellable = true)
    private void unbeta_floats(BlockState state, WorldView world, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) cir.setReturnValue(true);
    }
}
