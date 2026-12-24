package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PistonHeadBlock;
import net.unbeta.content.honey.Honey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A plain piston head belongs to a Slimy Piston as well as a plain piston. */
@Mixin(PistonHeadBlock.class)
public abstract class SlimyPistonHeadMixin {

    @WrapOperation(method = "isAttached", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;isOf(Lnet/minecraft/block/Block;)Z"))
    private boolean unbeta_slimyHead(BlockState state, Block block, Operation<Boolean> original) {
        return original.call(state, block) || (block == Blocks.PISTON && Honey.isSlimy(state));
    }
}
