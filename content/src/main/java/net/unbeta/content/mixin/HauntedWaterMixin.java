package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import net.unbeta.content.client.haunted.HauntedSky;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** By a Haunted Village: maroon water. (After the beta terrain's own colouring, which answers at the top of the method.) */
@Mixin(value = BiomeColors.class, priority = 1500)
public class HauntedWaterMixin {

    @ModifyReturnValue(method = "getWaterColor", at = @At("RETURN"))
    private static int unbeta_maroonWater(int colour, BlockRenderView world, BlockPos pos) {
        return HauntedSky.tint(colour, pos, true);
    }
}
