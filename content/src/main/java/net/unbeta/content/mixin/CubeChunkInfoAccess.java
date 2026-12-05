package net.unbeta.content.mixin;

import net.minecraft.client.render.chunk.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Cube planet: which section an entry of the game's draw list is (see SeamRenderer stand-ins). */
@Mixin(targets = "net.minecraft.client.render.WorldRenderer$ChunkInfo")
public interface CubeChunkInfoAccess {

    @Accessor("chunk")
    ChunkBuilder.BuiltChunk unbeta$chunk();
}
