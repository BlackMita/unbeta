package net.unbeta.content.cube;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

/**
 * A test aid (start the server with -Dunbeta.cube.loadlog=true): once a second, how long the server's ticks took and,
 * for each player, how many of the chunks across an edge they should have are generated, and how far the edge is.
 */
public final class CubeLoadProbe {

    private CubeLoadProbe() {}

    public static final boolean ON = Boolean.getBoolean("unbeta.cube.loadlog");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Unbeta Load");
    private static long start, worst, sum;
    private static int ticks, over50;

    public static void register() {
        if (!ON) return;
        ServerTickEvents.START_SERVER_TICK.register(s -> start = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            long took = System.nanoTime() - start;
            worst = Math.max(worst, took);
            sum += took;
            if (took > 50_000_000L) over50++;
            if (++ticks < 20) return;
            ServerWorld world = server.getOverworld();
            CubeLayout layout = Cube.of(world);
            StringBuilder sb = new StringBuilder(String.format("t%d tick avg %.1f worst %.1f slow %d loaded %d",
                    world.getTime(), sum / 1e6 / ticks, worst / 1e6, over50, world.getChunkManager().getLoadedChunkCount()));
            if (layout != null) {
                int view = Math.min(CubeServer.EXTRA_VIEW, server.getPlayerManager().getViewDistance());
                for (ServerPlayerEntity p : world.getPlayers()) {
                    LongSet want = new LongOpenHashSet();
                    layout.collectNeighborChunks(p.getBlockX(), p.getBlockY(), p.getBlockZ(), view, want);
                    int ready = 0;
                    for (LongIterator it = want.iterator(); it.hasNext(); ) {
                        long k = it.nextLong();
                        if (world.getChunkManager().getWorldChunk(ChunkPos.getPackedX(k), ChunkPos.getPackedZ(k)) != null) ready++;
                    }
                    // The player's own view, for comparison.
                    int own = 0, ownReady = 0, cx = p.getChunkPos().x, cz = p.getChunkPos().z;
                    for (int x = -view; x <= view; x++) for (int z = -view; z <= view; z++) {
                        if (!layout.inRegion((cx + x) * 16 + 8, (cz + z) * 16 + 8) || layout.skyChunk(cx + x, cz + z)) continue;
                        own++;
                        if (world.getChunkManager().getWorldChunk(cx + x, cz + z) != null) ownReady++;
                    }
                    int face = layout.faceIndexAt(p.getBlockX());
                    double lx = p.getX() - layout.offsetX(face), lz = p.getZ();
                    double toEdge = layout.radius - Math.max(Math.abs(lx), Math.abs(lz));
                    sb.append(String.format(" | %s edge %.0f across %d/%d own %d/%d ahead %d", p.getName().getString(), toEdge, ready, want.size(), ownReady, own, CubeServer.aheadHeld(p)));
                }
            }
            LOG.info(sb.toString());
            ticks = 0;
            worst = 0;
            sum = 0;
            over50 = 0;
        });
    }
}
