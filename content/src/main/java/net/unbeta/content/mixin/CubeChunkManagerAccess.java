package net.unbeta.content.mixin;

import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ServerChunkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Cube planet pre-generation: whether a chunk is done. */
@Mixin(ServerChunkManager.class)
public interface CubeChunkManagerAccess {

    @Invoker("getChunkHolder")
    ChunkHolder unbeta$getChunkHolder(long pos);
}
