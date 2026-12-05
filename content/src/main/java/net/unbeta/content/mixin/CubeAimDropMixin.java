package net.unbeta.content.mixin;

import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.CubeLean;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: an item a leaning player throws flies along the crosshair (see CubeLean). */
@Mixin(PlayerEntity.class)
public abstract class CubeAimDropMixin {

    @Inject(method = "dropItem(Lnet/minecraft/item/ItemStack;ZZ)Lnet/minecraft/entity/ItemEntity;", at = @At("RETURN"))
    private void unbeta_cubeAimDrop(ItemStack stack, boolean throwRandomly, boolean retainOwnership, CallbackInfoReturnable<ItemEntity> cir) {
        ItemEntity item = cir.getReturnValue();
        if (item == null) return;
        Vec3d v = item.getVelocity();
        Vec3d leaned = CubeLean.crosshair((PlayerEntity) (Object) this, v);
        if (leaned != v) item.setVelocity(leaned);
    }
}
