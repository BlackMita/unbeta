package net.unbeta.content.mixin;

import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The bundled Dynamic Lights datapack works out once whether a dropped item gives light, and goes by that until it is
 * picked up. So whenever a dropped item's stack is swapped (a lit torch doused into an unlit one, a bucket freezing, two
 * stacks merging), it is told to look at the item again.
 */
@Mixin(ItemEntity.class)
public class DroppedItemLightMixin {

    @Inject(method = "setStack", at = @At("TAIL"))
    private void unbeta_relookLight(ItemStack stack, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.getWorld().isClient || self.getWorld().getServer() == null) return;
        var board = self.getWorld().getServer().getScoreboard();
        var parsed = board.getNullableObjective("ts.dl.i.type");
        if (parsed != null) board.resetPlayerScore(self.getEntityName(), parsed);
    }
}
