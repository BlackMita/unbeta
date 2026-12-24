package net.unbeta.content.mixin;

import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The honey that bees bring a hive is only to look at: shears and bottles take nothing from it. */
@Mixin(BeehiveBlock.class)
public class BeehiveHarvestMixin {

    @Inject(method = "onUse", at = @At("HEAD"), cancellable = true)
    private void unbeta_noHarvest(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit,
                                  CallbackInfoReturnable<ActionResult> cir) {
        var held = player.getStackInHand(hand);
        if (held.isOf(Items.SHEARS) || held.isOf(Items.GLASS_BOTTLE)) cir.setReturnValue(ActionResult.PASS);
    }
}
