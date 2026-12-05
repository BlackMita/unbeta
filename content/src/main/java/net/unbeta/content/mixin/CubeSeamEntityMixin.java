package net.unbeta.content.mixin;

import net.minecraft.client.render.BufferBuilderStorage;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.unbeta.content.client.cube.SeamEntities;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: draws things across an edge right after the game draws its own (see SeamEntities). */
@Mixin(WorldRenderer.class)
public abstract class CubeSeamEntityMixin {

    @Shadow @Final private BufferBuilderStorage bufferBuilders;

    @Inject(method = "render", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/render/WorldRenderer;checkEmpty(Lnet/minecraft/client/util/math/MatrixStack;)V"))
    private void unbeta_cubeSeamEntities(MatrixStack matrices, float tickDelta, long limitTime, boolean renderBlockOutline, Camera camera,
                                         GameRenderer gameRenderer, LightmapTextureManager lightmap, Matrix4f projection, CallbackInfo ci) {
        SeamEntities.render(matrices, camera, tickDelta, this.bufferBuilders.getEntityVertexConsumers());
        net.unbeta.content.client.cube.SeamRenderer.renderBlockEntities(matrices, camera.getPos(), tickDelta, this.bufferBuilders.getEntityVertexConsumers());
    }
}
