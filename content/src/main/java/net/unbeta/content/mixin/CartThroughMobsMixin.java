package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A minecart is not stopped dead by an animal or monster standing on the track. (As the game has it, a creature in
 * the way is a wall to a cart: on a railway through open country a cow halts every train, and on a slope sends it
 * rolling back.) The cart still shoves the creature aside as it passes, and is slowed a little by it.
 */
@Mixin(AbstractMinecartEntity.class)
public class CartThroughMobsMixin {

    @Inject(method = "collidesWith", at = @At("HEAD"), cancellable = true)
    private void unbeta_notStoppedByCreatures(Entity other, CallbackInfoReturnable<Boolean> cir) {
        if (other instanceof LivingEntity) cir.setReturnValue(false);
    }
}
