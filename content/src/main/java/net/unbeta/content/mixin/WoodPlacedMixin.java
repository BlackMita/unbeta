package net.unbeta.content.mixin;

import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.unbeta.content.termite.Termites;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Remembers wood a player puts down: breaking it never lets out a termite (only wood that grew or was built by the world can). */
@Mixin(BlockItem.class)
public class WoodPlacedMixin {

    @Inject(method = "place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;", at = @At("RETURN"))
    private void unbeta_rememberWood(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> cir) {
        if (!cir.getReturnValue().isAccepted() || context.getPlayer() == null) return;
        if (!(context.getWorld() instanceof ServerWorld world)) return;
        var pos = context.getBlockPos();
        if (Termites.wood(world.getBlockState(pos))) Termites.remember(world, pos);
    }
}
