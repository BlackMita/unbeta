package net.unbeta.content.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.world.World;
import net.unbeta.content.bee.BeeSwarmEntity;
import net.unbeta.content.spider.Spiders;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spiders hunt bees before anything else, even while after something else, as endermen go for endermites (any time of
 * day). Big spiders also spit webs now and then at what they're after (Spiders.maybeSpit).
 */
@Mixin(SpiderEntity.class)
public abstract class SpiderBeeHuntMixin extends HostileEntity {

    protected SpiderBeeHuntMixin(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
    }

    @Inject(method = "initGoals", at = @At("TAIL"))
    private void unbeta_huntBees(CallbackInfo ci) {
        this.targetSelector.add(1, new ActiveTargetGoal<>(this, BeeSwarmEntity.class, false));
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void unbeta_spit(CallbackInfo ci) {
        Spiders.maybeSpit((SpiderEntity) (Object) this);
    }
}
