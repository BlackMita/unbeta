package net.unbeta.content.mixin;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.chunk.light.ChunkSkyLightProvider;
import net.unbeta.content.cube.CubeLight;
import net.unbeta.content.cube.CubeLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: sky light spreads over the edges of the faces (see CubeLight). */
@Mixin(ChunkSkyLightProvider.class)
public abstract class CubeLightSkyMixin {

    @Unique private final CubeLight.Step unbeta$step = new CubeLight.Step();

    /** One step of light (getting brighter or darker): to where the next block really is. */
    @Redirect(method = {"method_51531", "method_51530"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/math/BlockPos;offset(JLnet/minecraft/util/math/Direction;)J"))
    private long unbeta_cubeLightStep(long pos, Direction direction) {
        return CubeLight.step(CubeLightEngine.layout(this), this.unbeta$step, pos, direction);
    }

    /** The way back from the block reached, as that block sees it (it does not spread light back that way). */
    @Redirect(method = {"method_51531", "method_51530"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/math/Direction;getOpposite()Lnet/minecraft/util/math/Direction;"))
    private Direction unbeta_cubeLightBack(Direction direction) {
        CubeLight.Step step = this.unbeta$step;
        return step.crossed ? step.turned.getOpposite() : direction.getOpposite();
    }

    @Inject(method = "propagateLight", at = @At("TAIL"))
    private void unbeta_cubeLightEdges(ChunkPos chunk, CallbackInfo ci) {
        CubeLightEngine.pushEdges(this, this.unbeta$step, chunk);
    }

    /** Filling the empty sections of a column below: only where the step stayed on its face. */
    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "method_51531", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/chunk/light/ChunkSkyLightProvider;method_51587(JLnet/minecraft/util/math/Direction;IZI)V"), index = 4)
    private int unbeta_cubeLightColumn(int sectionsBelow) {
        return this.unbeta$step.crossed ? 0 : sectionsBelow;
    }

    /** Marks each chunk's record of where the sky reaches with where the chunk is on the cube. */
    @Inject(method = "method_51589", at = @At("RETURN"))
    private void unbeta_cubeSkyTag(int chunkX, int chunkZ, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.world.chunk.light.ChunkSkyLight> cir) {
        net.minecraft.world.chunk.light.ChunkSkyLight sky = cir.getReturnValue();
        net.unbeta.content.cube.CubeLayout layout = CubeLightEngine.layout(this);
        if (sky != null && layout != null) ((net.unbeta.content.cube.CubeSkyHeight) sky).unbeta$tag(layout, chunkX << 4, chunkZ << 4);
    }
}
