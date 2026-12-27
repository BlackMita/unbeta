package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.world.ChunkRegion;
import net.unbeta.content.haunted.HauntedVillages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Haunted Village is made with no animals or villagers in it. */
@Mixin(ChunkRegion.class)
public abstract class HauntedNoAnimalsMixin {

    @Inject(method = "spawnEntity", at = @At("HEAD"), cancellable = true)
    private void unbeta_hauntedNoAnimals(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (HauntedVillages.refuses((ChunkRegion) (Object) this, entity)) cir.setReturnValue(false);
    }
}
