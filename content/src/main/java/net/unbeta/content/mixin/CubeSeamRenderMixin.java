package net.unbeta.content.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.unbeta.content.client.cube.SeamRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: the ground across an edge is drawn with the terrain (see SeamRenderer). */
@Mixin(WorldRenderer.class)
public abstract class CubeSeamRenderMixin {

    @Shadow @Final private MinecraftClient client;
    @Shadow private ClientWorld world;
    @Shadow private ChunkBuilder chunkBuilder;
    @Shadow private Frustum frustum;
    @Shadow private net.minecraft.client.render.BuiltChunkStorage chunks;
    @Shadow @Final private it.unimi.dsi.fastutil.objects.ObjectArrayList<?> chunkInfos;

    @Inject(method = "render", at = @At("HEAD"))
    private void unbeta_cubeSeamUpdate(MatrixStack matrices, float tickDelta, long limitTime, boolean renderBlockOutline, Camera camera,
                                       GameRenderer gameRenderer, LightmapTextureManager lightmap, Matrix4f projection, CallbackInfo ci) {
        if (this.world != null) {
            net.minecraft.client.render.BuiltChunkStorage storage = this.chunks;
            SeamRenderer.vanilla = storage == null ? null : pos -> ((net.unbeta.content.mixin.CubeBuiltStorageAccess) storage).unbeta$getRenderedChunk(pos);
            it.unimi.dsi.fastutil.objects.ObjectArrayList<?> infos = this.chunkInfos;
            SeamRenderer.vanillaDrawn = () -> {
                java.util.Set<ChunkBuilder.BuiltChunk> drawn = new it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet<>(infos.size());
                for (Object info : infos) drawn.add(((CubeChunkInfoAccess) info).unbeta$chunk());
                return drawn;
            };
            SeamRenderer.update(this.client, this.world, this.chunkBuilder, this.frustum, camera.getPos());
        }
    }

    @Inject(method = "renderLayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gl/ShaderProgram;unbind()V"))
    private void unbeta_cubeSeamDraw(RenderLayer layer, MatrixStack matrices, double x, double y, double z, Matrix4f projection, CallbackInfo ci) {
        SeamRenderer.drawLayer(layer, RenderSystem.getShader(), matrices.peek().getPositionMatrix(), x, y, z);
    }

    @Inject(method = "scheduleChunkRender", at = @At("HEAD"))
    private void unbeta_cubeSeamDirty(int x, int y, int z, boolean important, CallbackInfo ci) {
        SeamRenderer.markDirty(x, y, z);
    }

    @Inject(method = "setWorld", at = @At("HEAD"))
    private void unbeta_cubeSeamWorld(ClientWorld world, CallbackInfo ci) {
        SeamRenderer.clear();
    }

    @Inject(method = "reload()V", at = @At("HEAD"))
    private void unbeta_cubeSeamReload(CallbackInfo ci) {
        SeamRenderer.clear();
    }
}
