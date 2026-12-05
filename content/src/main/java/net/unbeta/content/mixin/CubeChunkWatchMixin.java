package net.unbeta.content.mixin;

import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.math.ChunkPos;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeServer;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Cube planet: a chunk across an edge from a player counts as watched by them, so it is sent when it becomes ready
 * and its block changes reach them; and the usual view-distance update does not take it away from them.
 */
@Mixin(ThreadedAnvilChunkStorage.class)
public abstract class CubeChunkWatchMixin {

    @Inject(method = "getPlayersWatchingChunk(Lnet/minecraft/util/math/ChunkPos;Z)Ljava/util/List;", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeWatchers(ChunkPos pos, boolean onlyOnWatchDistanceEdge, CallbackInfoReturnable<List<ServerPlayerEntity>> cir) {
        if (onlyOnWatchDistanceEdge || !Cube.active()) return;
        cir.setReturnValue(withExtra(cir.getReturnValue(), pos));
    }

    @Inject(method = "getPlayersWatchingChunk(Lnet/minecraft/util/math/ChunkPos;)Ljava/util/List;", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeWatchersAll(ChunkPos pos, CallbackInfoReturnable<List<ServerPlayerEntity>> cir) {
        if (!Cube.active()) return;
        cir.setReturnValue(withExtra(cir.getReturnValue(), pos));
    }

    private static List<ServerPlayerEntity> withExtra(List<ServerPlayerEntity> list, ChunkPos pos) {
        List<ServerPlayerEntity> extra = CubeServer.extraWatchers(pos);
        if (extra.isEmpty()) return list;
        List<ServerPlayerEntity> out = new ArrayList<>(list);
        for (ServerPlayerEntity p : extra) if (!out.contains(p)) out.add(p);
        return out;
    }

    @Inject(method = "sendWatchPackets", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeKeepExtra(ServerPlayerEntity player, ChunkPos pos, MutableObject<ChunkDataS2CPacket> packet, boolean oldWithin, boolean newWithin, CallbackInfo ci) {
        if (oldWithin && !newWithin && Cube.active() && CubeServer.isExtra(player, pos)) ci.cancel();
    }
}
