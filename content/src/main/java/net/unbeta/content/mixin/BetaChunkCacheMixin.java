package net.unbeta.content.mixin;

import net.minecraft.util.math.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;

/**
 * Moderner Beta keeps the terrain noise, heights and climate of recent chunks in caches. Each cache worked out a
 * missing chunk while holding the one lock that every reader needs, so however many threads made terrain, only one
 * of them could be working out noise at any moment: the rest waited in line. Worse on a cube planet, where every
 * chunk near an edge also reads the heights of the face across it.
 *
 * <p>Here a missing chunk is worked out with no lock held, by whichever thread needs it, and then shared (now and
 * then two threads work out the same chunk at once: a little wasted work, never a wait). Each cache also holds four
 * times as many chunks, so the heights read across an edge are still there when that face's own chunks are made.
 */
@Pseudo
@Mixin(targets = "mod.bluestaggo.modernerbeta.util.chunk.ChunkCache", remap = false)
public abstract class BetaChunkCacheMixin {

    @Shadow(remap = false) @Final private int capacity;
    @Shadow(remap = false) @Final private boolean evictOldChunks;
    @Shadow(remap = false) @Final private BiFunction<Integer, Integer, Object> chunkFunc;

    /** For measuring: -Dunbeta.betaCache.off=true leaves Moderner Beta's own caches as they were. */
    @Unique private static final boolean unbeta$OFF = Boolean.getBoolean("unbeta.betaCache.off");
    @Unique private final ConcurrentHashMap<Long, Object> unbeta$chunks = new ConcurrentHashMap<>();
    /** The order the chunks came in: the oldest go first when the cache is full. */
    @Unique private final ConcurrentLinkedQueue<Long> unbeta$order = new ConcurrentLinkedQueue<>();
    @Unique private final AtomicInteger unbeta$size = new AtomicInteger();

    @Inject(method = "get(II)Ljava/lang/Object;", at = @At("HEAD"), cancellable = true, remap = false)
    private void unbeta$get(int chunkX, int chunkZ, CallbackInfoReturnable<Object> cir) {
        if (unbeta$OFF) return;
        long key = ChunkPos.toLong(chunkX, chunkZ);
        Object chunk = this.unbeta$chunks.get(key);
        if (chunk == null) {
            Object made = this.chunkFunc.apply(chunkX, chunkZ);
            chunk = this.unbeta$chunks.putIfAbsent(key, made);
            if (chunk == null) {
                chunk = made;
                this.unbeta$order.add(key);
                if (this.evictOldChunks && this.unbeta$size.incrementAndGet() > Math.max(this.capacity * 4, 2048)) {
                    Long oldest = this.unbeta$order.poll();
                    if (oldest != null && this.unbeta$chunks.remove(oldest) != null) this.unbeta$size.decrementAndGet();
                }
            }
        }
        cir.setReturnValue(chunk);
    }

    @Inject(method = "clear()V", at = @At("HEAD"), remap = false)
    private void unbeta$clear(CallbackInfo ci) {
        this.unbeta$chunks.clear();
        this.unbeta$order.clear();
        this.unbeta$size.set(0);
    }
}
