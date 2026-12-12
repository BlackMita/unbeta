package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.unbeta.content.gravity.BedrockCores;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only a diamond pickaxe "harvests" bedrock (it gives a Heavy Core, see BedrockCores), as tooltips should show. */
@Mixin(PlayerEntity.class)
public abstract class BedrockHarvestMixin {

    @Inject(method = "canHarvest", at = @At("HEAD"), cancellable = true)
    private void unbeta_bedrockHarvest(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (state.isOf(Blocks.BEDROCK)) cir.setReturnValue(BedrockCores.canMine((PlayerEntity) (Object) this));
    }
}
