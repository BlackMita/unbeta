package net.unbeta.content.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.math.ChunkPos;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeLight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/**
 * Cube planet: changed light near an edge is sent to every player who has the chunk. The game sends changed light
 * only to players at the far rim of their view and lets each player's game work out the rest itself; but light that
 * came over an edge started in a chunk a player's game may not light itself (the next face's), so it is sent.
 */
@Mixin(ChunkHolder.class)
public abstract class CubeLightSendMixin {

    @Redirect(method = "flushUpdates", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/server/world/ChunkHolder$PlayersWatchingChunkProvider;getPlayersWatchingChunk(Lnet/minecraft/util/math/ChunkPos;Z)Ljava/util/List;"))
    private List<ServerPlayerEntity> unbeta_cubeSendEdgeLight(ChunkHolder.PlayersWatchingChunkProvider players, ChunkPos pos, boolean onlyOnRim) {
        if (onlyOnRim && players instanceof ThreadedAnvilChunkStorage storage) {
            net.minecraft.server.world.ServerWorld world = ((CubeChunkStorageAccess) storage).unbeta$world();
            CubeLayout layout = Cube.of(world);
            if (layout != null && CubeLight.nearEdge(layout, pos, world.getBottomY(), world.getTopY())) {
                return players.getPlayersWatchingChunk(pos, false);
            }
        }
        return players.getPlayersWatchingChunk(pos, onlyOnRim);
    }
}
