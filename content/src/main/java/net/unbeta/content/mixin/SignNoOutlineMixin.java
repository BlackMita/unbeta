package net.unbeta.content.mixin;

import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No black outline on a sign you're looking at: on a sign at an angle it runs right through the writing. */
@Mixin(WorldRenderer.class)
public class SignNoOutlineMixin {

    @Inject(method = "drawBlockOutline", at = @At("HEAD"), cancellable = true)
    private void unbeta_noSignOutline(MatrixStack matrices, VertexConsumer lines, Entity entity, double cx, double cy, double cz,
                                      BlockPos pos, BlockState state, CallbackInfo ci) {
        if (state.getBlock() instanceof AbstractSignBlock) ci.cancel();
    }
}
