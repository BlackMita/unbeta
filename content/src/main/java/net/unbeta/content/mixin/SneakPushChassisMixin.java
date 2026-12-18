package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.unbeta.content.cart.MinecartChassisEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sneaking into a Minecart Chassis pushes it along the track, as with any minecart, instead of stepping up onto its
 * deck. (Someone already standing on the deck stays on it while sneaking.)
 */
@Mixin(Entity.class)
public class SneakPushChassisMixin {

    @Inject(method = "collidesWith", at = @At("HEAD"), cancellable = true)
    private void unbeta_sneakPushesChassis(Entity other, CallbackInfoReturnable<Boolean> cir) {
        if (other instanceof MinecartChassisEntity && (Object) this instanceof PlayerEntity player && player.isSneaking()
                && player.getY() < other.getBoundingBox().maxY - 0.05) {
            cir.setReturnValue(false);
        }
    }
}
