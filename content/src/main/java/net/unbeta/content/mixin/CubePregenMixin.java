package net.unbeta.content.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldGenerationProgressListener;
import net.minecraft.util.Util;
import net.unbeta.content.cube.CubePregen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: pre-generation runs at the end of preparing the spawn, while the loading screen is up. */
@Mixin(MinecraftServer.class)
public abstract class CubePregenMixin {

    @Shadow private long timeReference;

    @Shadow protected abstract void runTasksTillTickEnd();

    @Inject(method = "prepareStartRegion", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/WorldGenerationProgressListener;stop()V"))
    private void unbeta_cubePregen(WorldGenerationProgressListener listener, CallbackInfo ci) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        CubePregen.run(server, server.getOverworld(), () -> {
            this.timeReference = Util.getMeasuringTimeMs() + 10L;
            this.runTasksTillTickEnd();
        });
    }
}
