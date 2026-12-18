package net.unbeta.content.mixin;

import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.item.ItemStack;
import net.unbeta.content.cart.Carts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every minecart: one that runs into an animal or monster knocks it off the track (Carts.knock). And an old-style
 * minecart, broken, gives back the parts of an Unbeta one: a chassis, an iron body, and its chest, furnace,
 * hopper or TNT.
 */
@Mixin(AbstractMinecartEntity.class)
public abstract class CartKnockMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void unbeta_knock(CallbackInfo ci) {
        Carts.knock((AbstractMinecartEntity) (Object) this);
    }

    @Redirect(method = "dropItems", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/vehicle/AbstractMinecartEntity;dropStack(Lnet/minecraft/item/ItemStack;)Lnet/minecraft/entity/ItemEntity;"))
    private ItemEntity unbeta_oldCartParts(AbstractMinecartEntity cart, ItemStack stack) {
        ItemStack[] parts = Carts.oldCartParts(stack);
        if (parts == null) return cart.dropStack(stack);
        ItemEntity first = null;
        for (ItemStack part : parts) {
            if (part.isEmpty()) continue;
            if (stack.hasCustomName() && part.isOf(Carts.CHASSIS_ITEM)) part.setCustomName(stack.getName());
            ItemEntity dropped = cart.dropStack(part);
            if (first == null) first = dropped;
        }
        return first;
    }
}
