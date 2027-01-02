package net.unbeta.content.mixin;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.unbeta.content.sawdust.Sawdust;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** A crop with sawdust worked in gives two or three times as much when broken, however it is broken (Sawdust). */
@Mixin(AbstractBlock.class)
public abstract class SawdustCropMixin {

    @Inject(method = "getDroppedStacks", at = @At("RETURN"), cancellable = true)
    private void unbeta_dustedYield(BlockState state, LootContextParameterSet.Builder builder, CallbackInfoReturnable<List<ItemStack>> cir) {
        if (!Sawdust.crop(state)) return;
        Vec3d at = builder.getOptional(LootContextParameters.ORIGIN);
        if (at == null) return;
        List<ItemStack> drops = new ArrayList<>(cir.getReturnValue());
        Sawdust.harvest(builder.getWorld(), BlockPos.ofFloored(at), state, drops);
        cir.setReturnValue(drops);
    }

    @Inject(method = "onBlockAdded", at = @At("HEAD"))
    private void unbeta_freshCrop(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify, CallbackInfo ci) {
        if (world instanceof ServerWorld sw && Sawdust.crop(state) && !oldState.isOf(state.getBlock())) Sawdust.planted(sw, pos);
    }
}
