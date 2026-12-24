package net.unbeta.content.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No pillaring: while you're off the ground (jumping or falling), you can't place a block in the column right under
 * your feet. Climbing without a ladder takes a staircase. Flying (creative), swimming, climbing a ladder and riding
 * are not "off the ground" here.
 */
@Mixin(BlockItem.class)
public abstract class NoPillarMixin {

    @Inject(method = "place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;", at = @At("HEAD"), cancellable = true)
    private void unbeta_noPillar(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> cir) {
        PlayerEntity player = context.getPlayer();
        if (player == null || player.isOnGround() || player.getAbilities().flying || player.isSpectator()
                || player.isTouchingWater() || player.isInLava() || player.isClimbing() || player.hasVehicle()) return;
        BlockPos pos = context.getBlockPos();
        Box feet = player.getBoundingBox();
        boolean under = pos.getX() + 1 > feet.minX && pos.getX() < feet.maxX && pos.getZ() + 1 > feet.minZ && pos.getZ() < feet.maxZ;
        if (under && pos.getY() + 1 <= feet.minY + 0.001 && pos.getY() + 1 > feet.minY - 3.0) {
            cir.setReturnValue(ActionResult.FAIL);
        }
    }
}
