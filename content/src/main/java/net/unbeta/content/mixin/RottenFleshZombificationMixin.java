package net.unbeta.content.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.world.World;
import net.unbeta.content.corruption.Zombification;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eating rotten flesh always infects the eater, every time, whatever Hunger's own roll does
 * (vanilla gives Hunger only 4 times in 5, and infection used to follow that roll, so one
 * mouthful in five got through clean). Gold armour does NOT protect: gold only stops bites
 * and freezes the countdown. Seared flesh is a different item and never infects.
 */
@Mixin(LivingEntity.class)
public abstract class RottenFleshZombificationMixin {

    @Inject(method = "applyFoodEffects", at = @At("HEAD"))
    private void unbeta_fleshZombifies(ItemStack stack, World world, LivingEntity target, CallbackInfo ci) {
        if (!world.isClient && target instanceof PlayerEntity && stack.isOf(Items.ROTTEN_FLESH)) {
            Zombification.inflict(target);
        }
    }
}
