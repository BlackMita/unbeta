package net.unbeta.content.client.cube;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.ChunkPos;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeLoadProbe;

/** The player's side of the load probe (-Dunbeta.cube.loadlog=true): frame times, and the chunks across an edge it has. */
public final class CubeLoadProbeClient {

    private CubeLoadProbeClient() {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Unbeta Load");
    private static long lastFrame, worstFrame;
    private static int frames, ticks;

    public static void register() {
        if (!CubeLoadProbe.ON) return;
        WorldRenderEvents.END.register(ctx -> {
            long now = System.nanoTime();
            if (lastFrame != 0) worstFrame = Math.max(worstFrame, now - lastFrame);
            lastFrame = now;
            frames++;
        });
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (c.player == null || c.world == null || ++ticks < 20) return;
            ticks = 0;
            CubeLayout layout = Cube.of(c.world);
            String across = "";
            if (layout != null) {
                LongSet want = new LongOpenHashSet();
                layout.collectNeighborChunks(c.player.getBlockX(), c.player.getBlockY(), c.player.getBlockZ(), Integer.getInteger("unbeta.cube.loadview", 10), want);
                int have = 0;
                for (LongIterator it = want.iterator(); it.hasNext(); ) {
                    long k = it.nextLong();
                    if (c.world.getChunkManager().getWorldChunk(ChunkPos.getPackedX(k), ChunkPos.getPackedZ(k), false) != null) have++;
                }
                across = String.format(" across %d/%d far %d", have, want.size(), ((CubeFarChunks) c.world.getChunkManager()).unbeta$farChunks().size());
            }
            LOG.info(String.format("client t%d frames %d worst %.0f ms%s pos %.0f %.0f %.0f", c.world.getTime(), frames, worstFrame / 1e6, across,
                    c.player.getX(), c.player.getY(), c.player.getZ()));
            frames = 0;
            worstFrame = 0;
        });
    }
}
