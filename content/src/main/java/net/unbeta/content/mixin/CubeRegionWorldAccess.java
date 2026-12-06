package net.unbeta.content.mixin;

import net.minecraft.client.render.chunk.ChunkRendererRegion;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChunkRendererRegion.class)
public interface CubeRegionWorldAccess {
    @Accessor("world")
    World unbeta$world();
}
