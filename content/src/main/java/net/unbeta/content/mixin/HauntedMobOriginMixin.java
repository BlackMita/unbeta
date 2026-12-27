package net.unbeta.content.mixin;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.unbeta.content.haunted.HauntedVillages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Remembers how a new mob came about (HauntedVillages lets none spawn by themselves in a Haunted Village). */
@Mixin(MobEntity.class)
public abstract class HauntedMobOriginMixin implements HauntedVillages.Origin {

    @Unique private SpawnReason unbeta_reason;

    @Inject(method = "initialize", at = @At("HEAD"))
    private void unbeta_origin(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data, NbtCompound nbt,
                               CallbackInfoReturnable<EntityData> cir) {
        this.unbeta_reason = reason;
    }

    @Override
    public SpawnReason unbeta$reason() {
        return this.unbeta_reason;
    }
}
