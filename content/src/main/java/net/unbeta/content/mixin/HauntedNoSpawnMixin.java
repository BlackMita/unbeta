package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.unbeta.content.haunted.HauntedVillages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No mob spawns by itself in a Haunted Village (its Stalkers aside). */
@Mixin(ServerWorld.class)
public abstract class HauntedNoSpawnMixin {

    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void unbeta_hauntedNoSpawn(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (HauntedVillages.refuses((ServerWorld) (Object) this, entity)) cir.setReturnValue(false);
    }
}
