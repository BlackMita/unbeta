package net.unbeta.content.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.world.World;
import net.unbeta.content.magnet.MagnetPouch;
import net.unbeta.content.magnet.Magnets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/** A mob holding a Magnet pulls metal in and swallows it; it all comes out when the mob dies. */
@Mixin(MobEntity.class)
public abstract class MobMagnetMixin extends LivingEntity implements MagnetPouch {

    @Unique private final List<ItemStack> unbeta$pouch = new ArrayList<>();

    protected MobMagnetMixin(EntityType<? extends LivingEntity> type, World world) {
        super(type, world);
    }

    @Override
    public List<ItemStack> unbeta$pouch() {
        return this.unbeta$pouch;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void unbeta_magnet(CallbackInfo ci) {
        if (!this.getWorld().isClient) Magnets.held(this);
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void unbeta_savePouch(NbtCompound nbt, CallbackInfo ci) {
        if (this.unbeta$pouch.isEmpty()) return;
        NbtList list = new NbtList();
        for (ItemStack s : this.unbeta$pouch) list.add(s.writeNbt(new NbtCompound()));
        nbt.put("UnbetaMagnetPouch", list);
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void unbeta_loadPouch(NbtCompound nbt, CallbackInfo ci) {
        this.unbeta$pouch.clear();
        NbtList list = nbt.getList("UnbetaMagnetPouch", 10);
        for (int i = 0; i < list.size(); i++) this.unbeta$pouch.add(ItemStack.fromNbt(list.getCompound(i)));
    }

    /** Never despawns while it holds what it swallowed. */
    @Inject(method = "cannotDespawn", at = @At("RETURN"), cancellable = true)
    private void unbeta_keepWithPouch(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (!this.unbeta$pouch.isEmpty()) cir.setReturnValue(true);
    }
}
