package net.unbeta.content.mixin;

import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Let go of jump and the jump eases off: the rest of the rise fades out over a few ticks instead of carrying on to
 * full height. Holding jump gives the full jump, as before. It works for any launch the jump key starts (a jump, a
 * Cloud Boots jump), not for being thrown up by something else.
 */
@Mixin(ClientPlayerEntity.class)
public abstract class JumpReleaseMixin {

    @Shadow public Input input;

    /** Rising from a launch the jump key started. */
    @Unique private boolean unbeta$rising;
    @Unique private double unbeta$lastVy;

    @Inject(method = "tickMovement", at = @At("TAIL"))
    private void unbeta_easeJump(CallbackInfo ci) {
        ClientPlayerEntity self = (ClientPlayerEntity) (Object) this;
        Vec3d v = self.getVelocity();
        if (this.input.jumping && v.y > 0.2 && v.y > this.unbeta$lastVy + 0.2) this.unbeta$rising = true;
        if (self.isOnGround() || v.y <= 0.0 || self.getAbilities().flying || self.isTouchingWater() || self.isInLava()
                || self.isClimbing() || self.hasVehicle() || self.isFallFlying()) {
            this.unbeta$rising = false;
        } else if (this.unbeta$rising && !this.input.jumping) {
            self.setVelocity(v.x, v.y * 0.55, v.z);
        }
        if (Boolean.getBoolean("unbeta.jumpdebug") && !self.isOnGround()) org.slf4j.LoggerFactory.getLogger("Unbeta").info("jump vy {} last {} jumping {} rising {}", v.y, this.unbeta$lastVy, this.input.jumping, this.unbeta$rising);
        this.unbeta$lastVy = self.getVelocity().y;
    }
}
