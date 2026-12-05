package net.unbeta.content.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.world.ClientChunkManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.s2c.play.ChunkData;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import net.unbeta.content.cube.Cube;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * Cube planet: chunks of the faces across an edge are stored far away from the player, outside the square of
 * chunks a player's game keeps around itself. They are kept here as well, so the ground across an edge is there
 * to stand on and to see.
 */
@Mixin(ClientChunkManager.class)
public abstract class CubeClientChunksMixin implements net.unbeta.content.client.cube.CubeFarChunks {

    @Override
    public boolean unbeta$keeps(WorldChunk chunk) {
        synchronized (this.unbeta_far) {
            return !this.unbeta_far.isEmpty() && this.unbeta_far.get(chunk.getPos().toLong()) == chunk;
        }
    }

    @Override
    public java.util.List<WorldChunk> unbeta$farChunks() {
        synchronized (this.unbeta_far) {
            return new java.util.ArrayList<>(this.unbeta_far.values());
        }
    }

    @Shadow @Final ClientWorld world;

    @Unique private final Long2ObjectOpenHashMap<WorldChunk> unbeta_far = new Long2ObjectOpenHashMap<>();
    /** The far chunk just loaded, handed from the radius test to the return of loadChunkFromPacket. */
    @Unique private WorldChunk unbeta_loadedFar;

    @Unique
    private boolean unbeta_cube() {
        return this.world.getRegistryKey() == World.OVERWORLD && Cube.of(this.world) != null;
    }

    /** A chunk outside the kept square, in a cube world: keep it in the far map instead of dropping it. */
    @ModifyExpressionValue(method = "loadChunkFromPacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/world/ClientChunkManager$ClientChunkMap;isInRadius(II)Z"))
    private boolean unbeta_cubeFarChunk(boolean inRadius, int x, int z, PacketByteBuf buf, NbtCompound nbt, Consumer<ChunkData.BlockEntityVisitor> consumer) {
        this.unbeta_loadedFar = null;
        if (inRadius || !this.unbeta_cube()) return inRadius;
        long key = ChunkPos.toLong(x, z);
        // Always a new chunk: other mods read chunks from their own threads (ambient sounds, for one), and filling
        // in an old chunk again while they read it could break them.
        WorldChunk chunk = new WorldChunk(this.world, new ChunkPos(x, z));
        chunk.loadFromPacket(buf, nbt, consumer);
        WorldChunk old;
        synchronized (this.unbeta_far) {
            old = this.unbeta_far.put(key, chunk);
        }
        if (old != null && old != chunk) this.world.unloadBlockEntities(old);
        this.world.resetChunkColor(new ChunkPos(x, z));
        this.unbeta_loadedFar = chunk;
        if (net.unbeta.content.cube.CubeServer.DEBUG) org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("far chunk {} {}", x, z);
        return false;
    }

    /** The game's own "not in view range" warning is skipped for these. */
    @Redirect(method = "loadChunkFromPacket", at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V", remap = false))
    private void unbeta_cubeQuietFar(org.slf4j.Logger logger, String message, Object a, Object b) {
        if (this.unbeta_loadedFar == null) logger.warn(message, a, b);
    }

    @Inject(method = "loadChunkFromPacket", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeReturnFar(int x, int z, PacketByteBuf buf, NbtCompound nbt, Consumer<ChunkData.BlockEntityVisitor> consumer,
                                      CallbackInfoReturnable<WorldChunk> cir) {
        if (cir.getReturnValue() == null && this.unbeta_loadedFar != null) cir.setReturnValue(this.unbeta_loadedFar);
        this.unbeta_loadedFar = null;
        // Every chunk of a cube world is also kept here until the server lets it go. The game's own square of
        // chunks moves with the player and quietly forgets chunks it no longer covers, but after crossing an edge
        // the face just left lies far away in storage while still being in sight, and the server will not send
        // it again.
        WorldChunk got = cir.getReturnValue();
        if (got != null && this.unbeta_cube()) {
            synchronized (this.unbeta_far) {
                this.unbeta_far.put(ChunkPos.toLong(x, z), got);
            }
        }
    }

    @Inject(method = "getChunk(IILnet/minecraft/world/chunk/ChunkStatus;Z)Lnet/minecraft/world/chunk/WorldChunk;", at = @At("RETURN"), cancellable = true)
    private void unbeta_cubeGetFar(int x, int z, ChunkStatus status, boolean create, CallbackInfoReturnable<WorldChunk> cir) {
        WorldChunk got = cir.getReturnValue();
        if (got != null && got.getPos().x == x && got.getPos().z == z) return;
        WorldChunk far;
        synchronized (this.unbeta_far) {
            if (this.unbeta_far.isEmpty()) return;
            far = this.unbeta_far.get(ChunkPos.toLong(x, z));
        }
        if (far != null) cir.setReturnValue(far);
    }

    @Inject(method = "unload", at = @At("HEAD"))
    private void unbeta_cubeUnloadFar(int x, int z, CallbackInfo ci) {
        WorldChunk far;
        synchronized (this.unbeta_far) {
            far = this.unbeta_far.remove(ChunkPos.toLong(x, z));
        }
        if (far != null) this.world.unloadBlockEntities(far);
    }
}
