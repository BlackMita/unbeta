package net.unbeta.content.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Util;
import net.unbeta.content.cube.Cube;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;

/**
 * The world's picture in the world list is taken once enough chunks have been drawn and none are left to draw. A
 * cube planet's chunks are drawn differently (its faces around the edges), so that moment never came and the world
 * kept the grey "no picture" image. On a cube planet the picture is simply taken five seconds after joining.
 */
@Mixin(GameRenderer.class)
public class CubeWorldIconMixin {

    @Shadow @Final MinecraftClient client;

    @Inject(method = "updateWorldIcon(Ljava/nio/file/Path;)V", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeIcon(Path path, CallbackInfo ci) {
        if (this.client.world == null || Cube.of(this.client.world) == null) return;
        ci.cancel();
        if (this.client.player == null || this.client.player.age < 100) return;
        NativeImage shot = ScreenshotRecorder.takeScreenshot(this.client.getFramebuffer());
        Util.getIoWorkerExecutor().execute(() -> {
            int w = shot.getWidth(), h = shot.getHeight(), x = 0, y = 0;
            if (w > h) {
                x = (w - h) / 2;
                w = h;
            } else {
                y = (h - w) / 2;
                h = w;
            }
            try (NativeImage icon = new NativeImage(64, 64, false)) {
                shot.resizeSubRectTo(x, y, w, h, icon);
                icon.writeTo(path);
                org.slf4j.LoggerFactory.getLogger("Unbeta").info("Saved the cube planet's world list picture");
            } catch (Exception e) {
                org.slf4j.LoggerFactory.getLogger("Unbeta").warn("Couldn't save the cube planet's world list picture", e);
            } finally {
                shot.close();
            }
        });
    }
}
