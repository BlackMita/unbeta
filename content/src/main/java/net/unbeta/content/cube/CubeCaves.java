package net.unbeta.content.cube;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.UpgradeData;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.carver.CarvingMask;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Caves that run on over an edge. Each face's caves are carved with the face's own ground, so a cave heading under an
 * edge used to end flat at the slanted line where the next face's rock begins. Now, while a chunk near an edge has
 * its caves carved, the caves of the face across that edge are worked out too, as they would run on past the line
 * (carved into a stand-in chunk of solid stone on that face's own map), and the part that falls into this chunk,
 * turned the way the cube turns, is carved here. Within {@link #BAND} blocks of the line: far enough for a cave that
 * crosses to open into this face's own caves, not so far that the two faces' caves pile up.
 */
public final class CubeCaves {

    private CubeCaves() {}

    /** For measuring: -Dunbeta.cube.noCavesAcross=true leaves caves ending at the line, as before. */
    private static final boolean OFF = Boolean.getBoolean("unbeta.cube.noCavesAcross");

    /** Blocks below the surface within which caves are found (Moderner Beta's lie well within it). */
    private static final int CAVE_DEPTH = 96;

    /** Blocks past the slanted line that caves from across the edge run on. */
    public static final int BAND = 32;

    /** Set while a stand-in chunk has its caves carved: the carving loop reads its neighbours from it too. */
    private static final ThreadLocal<ProtoChunk> STAND_IN = new ThreadLocal<>();

    public static @Nullable ProtoChunk standIn() {
        return STAND_IN.get();
    }

    /** Carved places of stand-in chunks past their face's line, as {packed position, block}: worked out once each. */
    private static final Map<Long, Carved> CACHE = new LinkedHashMap<>(256, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Carved> eldest) {
            return this.size() > 2048;
        }
    };

    private record Carved(LongArrayList positions, java.util.List<BlockState> states) {}

    /** After a chunk's own caves: carve into it the caves of the faces across its edges, as they run on. */
    public static void continueAcross(ChunkGenerator generator, ChunkRegion region, long seed, NoiseConfig noise, BiomeAccess biomes,
                                      StructureAccessor structures, Chunk chunk, GenerationStep.Carver step) {
        CubeLayout layout = Cube.layout();
        if (layout == null || !(chunk instanceof ProtoChunk) || OFF) return;
        ChunkPos pos = chunk.getPos();
        int x0 = pos.getStartX(), z0 = pos.getStartZ();
        if (!layout.inRegion(x0 + 8, z0 + 8) || layout.skyChunk(pos.x, pos.z)) return;
        int face = layout.faceIndexAt(x0 + 8);
        int minY = chunk.getBottomY(), maxY = chunk.getTopY() - 1;
        for (int g = 0; g < CubeLayout.FACES.length; g++) {
            if (!layout.sharesSeam(face, g)) continue;
            // The part of this chunk within the band past the line toward g, as a box on g's own map.
            double[] box = null;
            for (int y = Math.max(minY, CubeLayout.SURFACE_Y - CAVE_DEPTH); y <= maxY; y += 4) {
                for (int cx = 0; cx <= 16; cx += 16) {
                    for (int cz = 0; cz <= 16; cz += 16) {
                        Vec3d p = new Vec3d(x0 + cx, y, z0 + cz);
                        double ahead = layout.aheadOfSeam(face, g, p);
                        if (ahead < -2 || ahead > BAND + 24) continue;
                        Vec3d q = layout.movePosition(face, g, p);
                        if (box == null) box = new double[] {q.x, q.y, q.z, q.x, q.y, q.z};
                        box[0] = Math.min(box[0], q.x); box[1] = Math.min(box[1], q.y); box[2] = Math.min(box[2], q.z);
                        box[3] = Math.max(box[3], q.x); box[4] = Math.max(box[4], q.y); box[5] = Math.max(box[5], q.z);
                    }
                }
            }
            if (box == null) continue;
            int cminX = MathHelper.floor(box[0] - 2) >> 4, cmaxX = MathHelper.floor(box[3] + 2) >> 4;
            int cminZ = MathHelper.floor(box[2] - 2) >> 4, cmaxZ = MathHelper.floor(box[5] + 2) >> 4;
            for (int tx = cminX; tx <= cmaxX; tx++) {
                for (int tz = cminZ; tz <= cmaxZ; tz++) {
                    if (!layout.inRegion(tx * 16 + 8, tz * 16 + 8) || layout.faceIndexAt(tx * 16 + 8) != g || layout.skyChunk(tx, tz)) continue;
                    Carved carved = carvedPast(generator, region, seed, noise, biomes, structures, chunk, step, layout, g, new ChunkPos(tx, tz));
                    if (carved != null) {
                        int n = apply(layout, g, face, carved, chunk);
                        if (CubeServer.DEBUG && n > 0) {
                            CARVED_TOTAL.addAndGet(n);
                            if (CHUNKS_TOTAL.incrementAndGet() % 50 == 0) {
                                org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("caves across edges: {} blocks in {} chunks, {} worked out",
                                        CARVED_TOTAL.get(), CHUNKS_TOTAL.get(), CACHE.size());
                            }
                        }
                    }
                }
            }
        }
    }

    /** What the caves of face g carve in one of its chunks past its line, toward any edge (worked out once). */
    private static @Nullable Carved carvedPast(ChunkGenerator generator, ChunkRegion region, long seed, NoiseConfig noise, BiomeAccess biomes,
                                               StructureAccessor structures, Chunk like, GenerationStep.Carver step,
                                               CubeLayout layout, int g, ChunkPos at) {
        long key = at.toLong();
        synchronized (CACHE) {
            Carved known = CACHE.get(key);
            if (known != null) return known;
        }
        // A stand-in chunk of solid stone where the band past the line lies, carved by the face's own caves.
        ProtoChunk standIn = new ProtoChunk(at, UpgradeData.NO_UPGRADE_DATA, like.getHeightLimitView(),
                region.getRegistryManager().get(RegistryKeys.BIOME), null);
        int x0 = at.getStartX(), z0 = at.getStartZ();
        int off = layout.offsetX(g);
        int minY = like.getBottomY(), maxY = like.getTopY() - 1;
        BlockState stone = Blocks.STONE.getDefaultState();
        BlockPos.Mutable m = new BlockPos.Mutable();
        boolean any = false;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int d = Math.max(Math.abs(x0 + lx - off), Math.abs(z0 + lz));
                // Caves lie within CAVE_DEPTH of the surface: deeper down the line there are none to carry over.
                if (d < layout.radius - CAVE_DEPTH) continue;
                // The wedge's floor in this column (the slanted line): the band lies just below it.
                int floor = layout.centerY + d;
                int top = Math.min(maxY, floor + 2);
                int bottom = Math.max(minY, floor - BAND - 2);
                for (int y = bottom; y <= top; y++) {
                    ChunkSection section = standIn.getSection(standIn.getSectionIndex(y));
                    section.setBlockState(lx, y & 15, lz, stone, false);
                    any = true;
                }
            }
        }
        Carved result = new Carved(new LongArrayList(), new java.util.ArrayList<>());
        if (any) {
            STAND_IN.set(standIn);
            try {
                generator.carve(region, seed, noise, biomes, structures, standIn, step);
            } catch (RuntimeException ignored) {
                // A stand-in the carvers cannot handle: no caves carry over from it.
            } finally {
                STAND_IN.remove();
            }
            CarvingMask mask = standIn.getCarvingMask(step);
            if (mask != null) {
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int d = Math.max(Math.abs(x0 + lx - off), Math.abs(z0 + lz));
                        int floor = layout.centerY + d;
                        for (int y = Math.max(minY, floor - BAND); y < Math.min(maxY + 1, floor); y++) {
                            if (!mask.get(lx, y, lz)) continue;
                            m.set(x0 + lx, y, z0 + lz);
                            // Past the line: carved, and outside the face's own wedge.
                            if (layout.insideWedge(m.getX(), m.getY(), m.getZ())) continue;
                            result.positions.add(m.asLong());
                            result.states.add(standIn.getBlockState(m));
                        }
                    }
                }
            }
        }
        synchronized (CACHE) {
            CACHE.put(key, result);
        }
        return result;
    }

    /** Carves into the chunk (on face {@code to}) what face {@code from}'s caves carved past their line, turned over. */
    private static final java.util.concurrent.atomic.AtomicLong CARVED_TOTAL = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong CHUNKS_TOTAL = new java.util.concurrent.atomic.AtomicLong();

    private static int apply(CubeLayout layout, int from, int to, Carved carved, Chunk chunk) {
        int count = 0;
        ChunkPos pos = chunk.getPos();
        int x0 = pos.getStartX(), z0 = pos.getStartZ();
        BlockPos.Mutable m = new BlockPos.Mutable();
        BlockPos.Mutable n = new BlockPos.Mutable();
        for (int i = 0; i < carved.positions.size(); i++) {
            BlockPos p = BlockPos.fromLong(carved.positions.getLong(i));
            Vec3d q = layout.movePosition(from, to, Vec3d.ofCenter(p));
            m.set(MathHelper.floor(q.x), MathHelper.floor(q.y), MathHelper.floor(q.z));
            if (m.getX() < x0 || m.getX() > x0 + 15 || m.getZ() < z0 || m.getZ() > z0 + 15) continue;
            if (m.getY() <= chunk.getBottomY() + 1 || m.getY() >= chunk.getTopY()) continue;
            // Only into this face's own rock, within the band, and never into water or next to it.
            if (!layout.insideWedge(m.getX(), m.getY(), m.getZ())) continue;
            if (layout.aheadOfSeam(to, from, Vec3d.ofCenter(m)) > BAND) continue;
            BlockState here = chunk.getBlockState(m);
            if (here.isAir() || !here.getFluidState().isEmpty() || here.isOf(Blocks.BEDROCK) || !here.isOpaque()) continue;
            boolean wet = false;
            for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.values()) {
                n.set(m, d);
                if (n.getX() < x0 || n.getX() > x0 + 15 || n.getZ() < z0 || n.getZ() > z0 + 15) continue;
                if (!chunk.getBlockState(n).getFluidState().isEmpty()) {
                    wet = true;
                    break;
                }
            }
            if (wet) continue;
            BlockState state = carved.states.get(i);
            if (state.isOf(Blocks.STONE)) state = Blocks.CAVE_AIR.getDefaultState();
            chunk.setBlockState(m, state, false);
            count++;
        }
        return count;
    }
}
