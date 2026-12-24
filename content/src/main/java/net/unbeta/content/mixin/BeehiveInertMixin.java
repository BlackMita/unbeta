package net.unbeta.content.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BeehiveBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * There are no bees in Unbeta, but hives and nests still grow on trees, and a new nest came with bees inside. The
 * hive kept trying to let them out (and the bees were never allowed into the world), so it went on working forever,
 * filling the air with its sound until it was broken. A hive here holds no bees inside: its bees are swarms that live
 * around it (BeeSwarms.hiveTick lets them out).
 */
@Mixin(BeehiveBlockEntity.class)
public abstract class BeehiveInertMixin {

    @Shadow @Final private List<?> bees;

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private static void unbeta_stillHive(World world, BlockPos pos, BlockState state, BeehiveBlockEntity hive, CallbackInfo ci) {
        List<?> bees = ((BeehiveInertMixin) (Object) hive).bees;
        if (!bees.isEmpty()) {
            bees.clear();
            hive.markDirty();
        }
        net.unbeta.content.bee.BeeSwarms.hiveTick(world, pos, state);
        ci.cancel();
    }

    @Inject(method = "readNbt", at = @At("TAIL"))
    private void unbeta_noBeesKept(NbtCompound nbt, CallbackInfo ci) {
        this.bees.clear();
    }

    @Inject(method = "tryEnterHive(Lnet/minecraft/entity/Entity;ZI)V", at = @At("HEAD"), cancellable = true)
    private void unbeta_noBeesIn(net.minecraft.entity.Entity entity, boolean hasNectar, int ticksInHive, CallbackInfo ci) {
        ci.cancel();
    }
}
