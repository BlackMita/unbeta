package net.unbeta.content.mixin;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.DungeonFeature;
import net.minecraft.world.gen.feature.util.FeatureContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No dungeon is dug across a railway. (A dungeon of a chunk made after the rails were laid would hollow its room
 * out of the line and take the rails with it. One dug first is fine: the line then runs through it.)
 */
@Mixin(DungeonFeature.class)
public class DungeonRailMixin {

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true, require = 0)
    private void unbeta_notOnRails(FeatureContext<DefaultFeatureConfig> context, CallbackInfoReturnable<Boolean> cir) {
        StructureWorldAccess world = context.getWorld();
        BlockPos origin = context.getOrigin();
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dy = -1; dy <= 4; dy++) {
            for (int dx = -5; dx <= 5; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    m.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (world.getBlockState(m).getBlock() instanceof AbstractRailBlock) {
                        cir.setReturnValue(false);
                        return;
                    }
                }
            }
        }
    }
}
