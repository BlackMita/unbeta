package net.unbeta.content.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.unbeta.content.magnet.Magnets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player holding a Magnet: metal flies to them and is picked up. */
@Mixin(PlayerEntity.class)
public class PlayerMagnetMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void unbeta_magnet(CallbackInfo ci) {
        PlayerEntity self = (PlayerEntity) (Object) this;
        if (!self.getWorld().isClient) Magnets.held(self);
    }
}
