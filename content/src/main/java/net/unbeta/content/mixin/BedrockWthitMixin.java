package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.unbeta.content.gravity.BedrockCores;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * WTHIT (if present) calls any block of hardness below 0 unbreakable and marks it with a red cross. Bedrock gives
 * Heavy Cores to a diamond pickaxe (BedrockCores), so to WTHIT it reads as a block for a diamond pickaxe.
 */
@Pseudo
@Mixin(targets = "mcp.mobius.waila.plugin.harvest.provider.HarvestProvider", remap = false)
public abstract class BedrockWthitMixin {

    @Redirect(method = "appendBody", require = 0,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/block/BlockState;getHardness(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)F"))
    private float unbeta_bedrockHardness(BlockState state, BlockView world, BlockPos pos) {
        return state.isOf(Blocks.BEDROCK) ? BedrockCores.HARDNESS : state.getHardness(world, pos);
    }
}
