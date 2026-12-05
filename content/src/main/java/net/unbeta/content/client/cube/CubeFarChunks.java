package net.unbeta.content.client.cube;

import net.minecraft.world.chunk.WorldChunk;

import java.util.List;

/** Added to the player's chunk store (CubeClientChunksMixin): the chunks of other faces it keeps. */
public interface CubeFarChunks {
    List<WorldChunk> unbeta$farChunks();
}
