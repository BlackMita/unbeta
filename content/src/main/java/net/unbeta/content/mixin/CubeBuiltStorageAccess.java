package net.unbeta.content.mixin;

import net.minecraft.client.render.BuiltChunkStorage;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Cube planet: whether the game has its own compiled copy of a section yet (see SeamRenderer stand-ins). */
@Mixin(BuiltChunkStorage.class)
public interface CubeBuiltStorageAccess {

    @Invoker("getRenderedChunk")
    ChunkBuilder.BuiltChunk unbeta$getRenderedChunk(BlockPos pos);
}
