package net.unbeta.content.cube;

import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.WorldChunk;
import net.unbeta.content.mixin.CubeChunkManagerAccess;
import org.jetbrains.annotations.Nullable;

/**
 * A chunk only if it is already loaded, without ever waiting for one. The game's own "get this chunk" makes the
 * server stop and generate it on the spot when it is not ready, which froze the game for many seconds when it
 * happened during play (found by the lag reporter).
 */
public final class LoadedChunks {

    private LoadedChunks() {}

    public static @Nullable WorldChunk get(World world, int chunkX, int chunkZ) {
        if (world instanceof ServerWorld server) {
            if (Thread.currentThread() == server.getServer().getThread()) {
                ChunkHolder holder = ((CubeChunkManagerAccess) server.getChunkManager()).unbeta$getChunkHolder(ChunkPos.toLong(chunkX, chunkZ));
                if (holder == null) return null;
                var done = holder.getAccessibleFuture().getNow(null);
                return done == null ? null : done.left().orElse(null);
            }
            return null;
        }
        WorldChunk chunk = world.getChunkManager().getWorldChunk(chunkX, chunkZ, false);
        return chunk instanceof EmptyChunk ? null : chunk;
    }

    public static boolean isLoaded(World world, int chunkX, int chunkZ) {
        return get(world, chunkX, chunkZ) != null;
    }
}
