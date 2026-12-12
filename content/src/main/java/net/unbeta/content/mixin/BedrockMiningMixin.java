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

/**
 * Bedrock can be mined with a diamond pickaxe, taking twice as long as obsidian does (hardness 100 instead of 50).
 * It never breaks: it stays, and gives up a Heavy Core (see BedrockCores). Anything else still can't touch it.
 */
@Mixin(AbstractBlock.class)
public abstract class BedrockMiningMixin {

    @Inject(method = "calcBlockBreakingDelta", at = @At("HEAD"), cancellable = true)
    private void unbeta_bedrockMining(BlockState state, PlayerEntity player, BlockView world, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (!state.isOf(Blocks.BEDROCK) || player.getAbilities().creativeMode) return;
        if (!net.unbeta.content.gravity.BedrockCores.canMine(player)) {
            cir.setReturnValue(0.0F);
            return;
        }
        cir.setReturnValue(player.getBlockBreakingSpeed(state) / net.unbeta.content.gravity.BedrockCores.HARDNESS / 30.0F);
    }
}
