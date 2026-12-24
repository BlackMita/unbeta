package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PistonBlock;
import net.minecraft.block.piston.PistonHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.unbeta.content.honey.Honey;
import net.unbeta.content.honey.SlimySlide;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Slimy Piston is a plain piston to the game's piston code (it may be pushed when not extended, and its head is
 * its own), and what it pushes goes on sliding afterwards.
 */
@Mixin(PistonBlock.class)
public abstract class SlimyPistonMixin {

    @WrapOperation(method = {"isMovable", "onSyncedBlockEvent"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;isOf(Lnet/minecraft/block/Block;)Z"))
    private static boolean unbeta_slimyIsPiston(BlockState state, Block block, Operation<Boolean> original) {
        return original.call(state, block) || (block == Blocks.PISTON && Honey.isSlimy(state));
    }

    /** The blocks this push is moving (where they are now), caught as the piston code asks for them. */
    private static final ThreadLocal<List<BlockPos>> unbeta$moved = new ThreadLocal<>();

    @WrapOperation(method = "move", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/piston/PistonHandler;getMovedBlocks()Ljava/util/List;"))
    private List<BlockPos> unbeta_catchMoved(PistonHandler handler, Operation<List<BlockPos>> original) {
        List<BlockPos> moved = original.call(handler);
        unbeta$moved.set(new ArrayList<>(moved));
        return moved;
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void unbeta_slimySlide(World world, BlockPos pos, Direction dir, boolean extend, CallbackInfoReturnable<Boolean> cir) {
        List<BlockPos> moved = unbeta$moved.get();
        unbeta$moved.remove();
        if (!extend || !cir.getReturnValueZ() || moved == null || !(world instanceof ServerWorld server)) return;
        if (!Honey.isSlimy(world.getBlockState(pos))) return;
        SlimySlide.pushed(server, dir, moved);
    }
}
