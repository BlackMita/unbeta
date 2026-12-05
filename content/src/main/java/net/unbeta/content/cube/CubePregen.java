package net.unbeta.content.cube;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.unbeta.content.mixin.CubeChunkManagerAccess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;

/**
 * Generates the ground of all six faces of a new cube world before the first player joins, nearest to the spawn
 * first (ported from Cubism's CubePregen; optional, off by default: the game rule unbetaCubePregenerate, set on the
 * World tab). Afterwards no new ground is ever made while playing, so crossing an edge never waits for it.
 * Stopped part way (the game was closed), it carries on the next time the world is opened.
 */
public final class CubePregen {

    private CubePregen() {}

    private static final Logger LOG = LoggerFactory.getLogger("Unbeta Cube");

    public static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("unbeta_pregen", Comparator.comparingLong(ChunkPos::toLong));
    /** The largest planet that is pre-generated: Medium, about 15 000 chunks. */
    public static final int MAX_CHUNKS = 48;
    /** Chunks held at once. More keeps the worker threads busier, but holds more chunks in memory. */
    private static final int IN_FLIGHT = 96;

    /** Progress, for the loading screen of the same game. */
    public static volatile int done, total;

    /** Runs while the server prepares the spawn, before anyone joins. */
    public static void run(MinecraftServer server, ServerWorld world, Runnable runTasks) {
        CubeLayout layout = Cube.of(world);
        if (layout == null || !world.getGameRules().getBoolean(Cube.PREGEN_RULE) || layout.diameterChunks > MAX_CHUNKS) return;
        Cube.Saved saved = Cube.saved(world);
        if (saved.pregenerated < 0) return;
        long[] order = columns(world, layout);
        int next = Math.min(saved.pregenerated, order.length);
        total = order.length;
        done = next;
        LOG.info("Generating the whole cube planet before anyone joins: {} chunks ({} done before)", order.length, next);
        long started = System.currentTimeMillis();
        ServerChunkManager chunks = world.getChunkManager();
        Deque<ChunkPos> inFlight = new ArrayDeque<>();
        int loops = 0;
        int logged = done * 10 / Math.max(1, total);
        while (server.isRunning() && (next < order.length || !inFlight.isEmpty())) {
            while (inFlight.size() < IN_FLIGHT && next < order.length) {
                ChunkPos pos = new ChunkPos(order[next++]);
                // Radius 1: the chunk reaches the ticking level, so its last step of generation (the shape updates of
                // water and plants) runs now, and not on a player's first visit.
                chunks.addTicket(TICKET, pos, 1, pos);
                inFlight.add(pos);
            }
            for (int i = inFlight.size(); i > 0; i--) {
                ChunkPos pos = inFlight.poll();
                ChunkHolder holder = ((CubeChunkManagerAccess) chunks).unbeta$getChunkHolder(pos.toLong());
                if (holder != null && holder.getWorldChunk() != null) {
                    chunks.removeTicket(TICKET, pos, 1, pos);
                    done++;
                } else {
                    inFlight.add(pos);
                }
            }
            runTasks.run();
            // Lets go of finished chunks (they are saved as they unload), so memory stays low.
            if (++loops % 20 == 0) {
                chunks.tick(() -> true, false);
                int safe = next - inFlight.size();
                if (safe > saved.pregenerated) {
                    saved.pregenerated = safe;
                    saved.markDirty();
                }
            }
            if (done * 10 / Math.max(1, total) != logged) {
                logged = done * 10 / Math.max(1, total);
                LOG.info("Generated {} of {} chunks of the cube planet", done, total);
            }
        }
        if (next >= order.length && inFlight.isEmpty()) {
            saved.pregenerated = -1;
            saved.markDirty();
            LOG.info("The whole cube planet is generated ({} chunks in {} s)", order.length, (System.currentTimeMillis() - started) / 1000);
        }
        chunks.tick(() -> true, false);
        total = 0;
    }

    /** Every chunk of the ground of every face (and one chunk around it), nearest to the spawn first. */
    private static long[] columns(ServerWorld world, CubeLayout layout) {
        BlockPos spawn = world.getSpawnPos();
        int[] from = new int[3];
        layout.toCube(layout.faceIndexAt(spawn.getX()), spawn.getX(), spawn.getY(), spawn.getZ(), from);
        LongArrayList list = new LongArrayList();
        it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap distance = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
        int reach = Math.floorDiv(layout.radius + 16, 16);
        int[] at = new int[3];
        for (int face = 0; face < CubeLayout.FACES.length; face++) {
            int center = layout.offsetX(face) >> 4;
            for (int cx = -reach; cx < reach; cx++) {
                for (int cz = -reach; cz < reach; cz++) {
                    int chunkX = center + cx, chunkZ = cz;
                    if (layout.skyChunk(chunkX, chunkZ)) continue;
                    long key = ChunkPos.toLong(chunkX, chunkZ);
                    int mx = chunkX * 16 + 8, mz = chunkZ * 16 + 8;
                    layout.toCube(face, mx, CubeLayout.SURFACE_Y, mz, at);
                    double dx = at[0] - from[0], dy = at[1] - from[1], dz = at[2] - from[2];
                    distance.put(key, dx * dx + dy * dy + dz * dz);
                    list.add(key);
                }
            }
        }
        list.sort((a, b) -> Double.compare(distance.get(a), distance.get(b)));
        return list.toLongArray();
    }
}
