package net.unbeta.content.mixin;

import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Cube planet light (CubeLight): what the light engine keeps, for spreading light over edges. */
@Mixin(ChunkLightProvider.class)
public interface CubeLightAccess {
    @Accessor("lightStorage")
    LightStorage<?> unbeta$lightStorage();

    /** Queues light at a block to be spread to its sides. */
    @Invoker("method_51566")
    void unbeta$queueSpread(long pos, long packed);
}
