package net.unbeta.content.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicket;
import net.minecraft.server.world.ChunkTicketManager;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.thread.ThreadExecutor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * Safety net: the game's list of which chunks to keep loaded may only be changed by the server's own thread. A change
 * from any other thread can corrupt it and crash the game later (seen once on a cube world while paused). Such a
 * change is handed to the server's thread instead, and where it came from is written to the log, once per place.
 */
@Mixin(ChunkTicketManager.class)
public abstract class TicketThreadGuardMixin {

    @Shadow @Final Executor mainThreadExecutor;

    @Shadow abstract void addTicket(long position, ChunkTicket<?> ticket);
    @Shadow abstract void removeTicket(long position, ChunkTicket<?> ticket);
    @Shadow public abstract void handleChunkEnter(ChunkSectionPos pos, ServerPlayerEntity player);
    @Shadow public abstract void handleChunkLeave(ChunkSectionPos pos, ServerPlayerEntity player);
    @Shadow protected abstract void setChunkForced(ChunkPos pos, boolean forced);

    @Unique private static final Set<String> unbeta_reported = ConcurrentHashMap.newKeySet();

    @Unique
    private boolean unbeta_offThread(String what) {
        if (!(this.mainThreadExecutor instanceof ThreadExecutor<?> main) || main.isOnThread()) return false;
        StackTraceElement[] trace = new Throwable().getStackTrace();
        String where = trace.length > 3 ? trace[3].toString() : "?";
        if (unbeta_reported.add(where)) {
            org.slf4j.LoggerFactory.getLogger("Unbeta").warn("Chunk loading changed off the server thread ({} on {}), moved to the server thread. From:",
                    what, Thread.currentThread().getName(), new Throwable());
        }
        return true;
    }

    @Inject(method = "addTicket(JLnet/minecraft/server/world/ChunkTicket;)V", at = @At("HEAD"), cancellable = true)
    private void unbeta_guardAdd(long position, ChunkTicket<?> ticket, CallbackInfo ci) {
        if (!unbeta_offThread("add")) return;
        this.mainThreadExecutor.execute(() -> this.addTicket(position, ticket));
        ci.cancel();
    }

    @Inject(method = "removeTicket(JLnet/minecraft/server/world/ChunkTicket;)V", at = @At("HEAD"), cancellable = true)
    private void unbeta_guardRemove(long position, ChunkTicket<?> ticket, CallbackInfo ci) {
        if (!unbeta_offThread("remove")) return;
        this.mainThreadExecutor.execute(() -> this.removeTicket(position, ticket));
        ci.cancel();
    }

    @Inject(method = "handleChunkEnter", at = @At("HEAD"), cancellable = true)
    private void unbeta_guardEnter(ChunkSectionPos pos, ServerPlayerEntity player, CallbackInfo ci) {
        if (!unbeta_offThread("player enter")) return;
        this.mainThreadExecutor.execute(() -> this.handleChunkEnter(pos, player));
        ci.cancel();
    }

    @Inject(method = "handleChunkLeave", at = @At("HEAD"), cancellable = true)
    private void unbeta_guardLeave(ChunkSectionPos pos, ServerPlayerEntity player, CallbackInfo ci) {
        if (!unbeta_offThread("player leave")) return;
        this.mainThreadExecutor.execute(() -> this.handleChunkLeave(pos, player));
        ci.cancel();
    }

    @Inject(method = "setChunkForced", at = @At("HEAD"), cancellable = true)
    private void unbeta_guardForced(ChunkPos pos, boolean forced, CallbackInfo ci) {
        if (!unbeta_offThread("forced")) return;
        this.mainThreadExecutor.execute(() -> this.setChunkForced(pos, forced));
        ci.cancel();
    }
}
