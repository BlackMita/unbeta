package net.unbeta.content.mixin;

import net.minecraft.client.world.ClientWorld;
import net.minecraft.world.chunk.WorldChunk;
import net.unbeta.content.client.cube.CubeFarChunks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cube planet: the game's own square of chunks around the player reuses its slots as the player moves, and when it
 * does it switches off the chunk that was in the slot: its mobs stop moving and its chests stop working. After
 * crossing an edge, the slots fill with the new face's chunks and so switched off the face just left, though it is
 * still right there across the edge. A chunk that is still kept for the faces around the player stays switched on.
 */
@Mixin(ClientWorld.class)
public abstract class CubeFarKeepMixin {

    @Inject(method = "unloadBlockEntities", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeKeepFar(WorldChunk chunk, CallbackInfo ci) {
        ClientWorld self = (ClientWorld) (Object) this;
        if (self.getChunkManager() instanceof CubeFarChunks far && far.unbeta$keeps(chunk)) ci.cancel();
    }
}
