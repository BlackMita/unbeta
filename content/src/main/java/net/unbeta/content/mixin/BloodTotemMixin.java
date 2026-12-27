package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.unbeta.content.haunted.BloodTotem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Blood Totem saves its holder just as a Totem of Undying does, but shows in red. */
@Mixin(LivingEntity.class)
public abstract class BloodTotemMixin {

    @Unique private boolean unbeta_blood;

    @Inject(method = "tryUseTotem", at = @At("HEAD"))
    private void unbeta_begin(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        this.unbeta_blood = false;
    }

    @WrapOperation(method = "tryUseTotem", at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;isOf(Lnet/minecraft/item/Item;)Z"))
    private boolean unbeta_bloodTotem(ItemStack held, Item totem, Operation<Boolean> original) {
        if (original.call(held, totem)) return true;
        this.unbeta_blood = held.isOf(BloodTotem.ITEM);
        return this.unbeta_blood;
    }

    @WrapOperation(method = "tryUseTotem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;sendEntityStatus(Lnet/minecraft/entity/Entity;B)V"))
    private void unbeta_red(World world, Entity entity, byte status, Operation<Void> original) {
        if (this.unbeta_blood) BloodTotem.show(entity);
        else original.call(world, entity, status);
    }
}
