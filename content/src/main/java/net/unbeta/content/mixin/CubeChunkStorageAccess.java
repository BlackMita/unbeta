package net.unbeta.content.mixin;

import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.math.ChunkPos;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Cube planet: lets the edge code send chunks across an edge to a player, as the chunk storage does. */
@Mixin(ThreadedAnvilChunkStorage.class)
public interface CubeChunkStorageAccess {

    @Accessor("world")
    net.minecraft.server.world.ServerWorld unbeta$world();

    @Accessor("watchDistance")
    int unbeta$watchDistance();

    @Invoker("sendWatchPackets")
    void unbeta$sendWatchPackets(ServerPlayerEntity player, ChunkPos pos, MutableObject<ChunkDataS2CPacket> packet, boolean oldWithin, boolean newWithin);
}
