package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.unbeta.content.cart.MinecartChassisEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A chassis and whoever stands on its deck don't push each other apart. (The deck sits a hair into your feet, so the
 * usual shove between touching things kept nudging you toward its edge until you slid off.)
 */
@Mixin({Entity.class, AbstractMinecartEntity.class})
public abstract class ChassisStandMixin {

    @Inject(method = "pushAwayFrom", at = @At("HEAD"), cancellable = true)
    private void unbeta_noShoveOnDeck(Entity other, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (self instanceof MinecartChassisEntity c && onDeck(other, c)) ci.cancel();
        else if (other instanceof MinecartChassisEntity c && onDeck(self, c)) ci.cancel();
    }

    private static boolean onDeck(Entity e, MinecartChassisEntity chassis) {
        return !(e instanceof AbstractMinecartEntity) && e.getBoundingBox().minY >= chassis.getBoundingBox().maxY - 0.3;
    }
}
