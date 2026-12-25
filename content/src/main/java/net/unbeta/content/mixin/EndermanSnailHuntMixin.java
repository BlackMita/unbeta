package net.unbeta.content.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.world.World;
import net.unbeta.content.endersnail.EndersnailEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Endermen go after Endersnails as they went after endermites. */
@Mixin(EndermanEntity.class)
public abstract class EndermanSnailHuntMixin extends HostileEntity {

    protected EndermanSnailHuntMixin(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
    }

    @Inject(method = "initGoals", at = @At("TAIL"))
    private void unbeta_huntSnails(CallbackInfo ci) {
        this.targetSelector.add(4, new ActiveTargetGoal<>(this, EndersnailEntity.class, true, false));
    }
}
