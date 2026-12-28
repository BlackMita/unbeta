package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.sugar.Local;

/** A door broken by its top half with the wrong tool drops nothing, just as by its bottom half. */
@Mixin(DoorBlock.class)
public abstract class DoorTopHalfMixin {

    @ModifyExpressionValue(method = "onBreak", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/PlayerEntity;isCreative()Z"))
    private boolean unbeta_wrongTool(boolean creative, @Local(argsOnly = true) BlockState state, @Local(argsOnly = true) PlayerEntity player) {
        return creative || !player.canHarvest(state);
    }
}
