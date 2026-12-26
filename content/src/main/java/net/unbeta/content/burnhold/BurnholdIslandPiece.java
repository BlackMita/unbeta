package net.unbeta.content.burnhold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;

/**
 * A floating island in the burnhold's cavern, holding a shallow lava lake. A hole or two in the lake's floor
 * pour lava down to whatever is below. The shape comes from the numbers kept here, so each chunk builds its own slice
 * of the same island.
 *
 * Ground: the island's dry rim, one block above the lava. A lake of 0 makes a plain (dry) island.
 */
public final class BurnholdIslandPiece extends StructurePiece {

    private static final BlockState LAVA = Blocks.LAVA.getDefaultState();
    private static final BlockState AIR = Blocks.CAVE_AIR.getDefaultState();
    private static final BlockState STONE = Blocks.STONE.getDefaultState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.getDefaultState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.getDefaultState();
    private static final BlockState BLACKSTONE = Blocks.BLACKSTONE.getDefaultState();
    private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.getDefaultState();

    final int cx, cz, ground, radius, depth, lakeDepth;
    final double lakeX, lakeZ, lakeR;
    final int[] holes;   // x, z pairs
    final long seed;

    BurnholdIslandPiece(int cx, int cz, int ground, int radius, int depth, double lakeX, double lakeZ, double lakeR, int lakeDepth,
                        int[] holes, long seed) {
        super(Burnholds.ISLAND, 0, new BlockBox(cx - reach(radius), ground - Math.max(depth + 2, lakeDepth + 5), cz - reach(radius),
                cx + reach(radius), ground + 1, cz + reach(radius)));
        this.cx = cx;
        this.cz = cz;
        this.ground = ground;
        this.radius = radius;
        this.depth = depth;
        this.lakeX = lakeX;
        this.lakeZ = lakeZ;
        this.lakeR = lakeR;
        this.lakeDepth = lakeDepth;
        this.holes = holes;
        this.seed = seed;
    }

    public BurnholdIslandPiece(NbtCompound nbt) {
        super(Burnholds.ISLAND, nbt);
        this.cx = nbt.getInt("CX");
        this.cz = nbt.getInt("CZ");
        this.ground = nbt.getInt("Ground");
        this.radius = nbt.getInt("R");
        this.depth = nbt.getInt("Depth");
        this.lakeX = nbt.getDouble("LX");
        this.lakeZ = nbt.getDouble("LZ");
        this.lakeR = nbt.getDouble("LR");
        this.lakeDepth = nbt.getInt("LD");
        this.holes = nbt.getIntArray("Holes");
        this.seed = nbt.getLong("Seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putInt("CX", cx);
        nbt.putInt("CZ", cz);
        nbt.putInt("Ground", ground);
        nbt.putInt("R", radius);
        nbt.putInt("Depth", depth);
        nbt.putDouble("LX", lakeX);
        nbt.putDouble("LZ", lakeZ);
        nbt.putDouble("LR", lakeR);
        nbt.putInt("LD", lakeDepth);
        nbt.putIntArray("Holes", holes);
        nbt.putLong("Seed", seed);
    }

    static int reach(int radius) {
        return (int) Math.ceil(radius * 1.2) + 1;
    }

    /** The island's outline at (x, z): its edge distance from the centre. */
    private double edge(int x, int z) {
        return this.radius * (0.8 + 0.4 * BurnNoise.noise(x, z, 7, this.seed));
    }

    /** True on the island at (x, z). */
    boolean on(int x, int z) {
        double dx = x - this.cx, dz = z - this.cz;
        return dx * dx + dz * dz <= this.edge(x, z) * this.edge(x, z);
    }

    /** True in the lava lake at (x, z). */
    boolean inLake(int x, int z) {
        if (this.lakeDepth <= 0) return false;
        double dx = x - this.lakeX, dz = z - this.lakeZ;
        double r = this.lakeR * (0.85 + 0.3 * BurnNoise.noise(x, z, 5, this.seed + 7));
        return dx * dx + dz * dz <= r * r && this.on(x, z) && this.onWithin(x, z, 2);
    }

    /** True if (x, z) is on the island with a margin of land around it (the lake's rim). */
    private boolean onWithin(int x, int z, int margin) {
        return this.on(x + margin, z) && this.on(x - margin, z) && this.on(x, z + margin) && this.on(x, z - margin);
    }

    /** True where a building of this footprint can stand on dry ground. */
    boolean dry(int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (!this.onWithin(x, z, 1) || this.inLake(x, z) || this.inLake(x + 1, z) || this.inLake(x - 1, z)
                        || this.inLake(x, z + 1) || this.inLake(x, z - 1)) return false;
            }
        }
        return true;
    }

    /** The island's underside at (x, z): it tapers to a ragged point. */
    int bottomAt(int x, int z) {
        double dx = x - this.cx, dz = z - this.cz;
        double t = Math.min(1, Math.sqrt(dx * dx + dz * dz) / this.edge(x, z));
        double hang = this.depth * (1 - t * t) * (0.8 + 0.4 * BurnNoise.noise(x, z, 4, this.seed + 3));
        int bottom = this.ground - Math.max(2, (int) Math.round(hang));
        // Under and around the lake it's always thick enough to hold the lava.
        if (this.byLake(x, z)) bottom = Math.min(bottom, this.ground - 2 - this.lakeDepth - (int) Math.round(2.4 * Math.max(0, 1 - 2.2 * t * t)));
        return bottom;
    }

    private boolean byLake(int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (this.inLake(x + dx, z + dz)) return true;
        return false;
    }

    /** One of the holes the lava pours through (3 across, less the corners). */
    boolean hole(int x, int z) {
        for (int i = 0; i + 1 < this.holes.length; i += 2) {
            if (Math.abs(this.holes[i] - x) + Math.abs(this.holes[i + 1] - z) <= 1) return true;
        }
        return false;
    }

    /** True where a building of this footprint can stand on the island, in its lake or out (but not over a hole). */
    boolean holds(int x0, int z0, int x1, int z1) {
        for (int x = x0 - 1; x <= x1 + 1; x++) {
            for (int z = z0 - 1; z <= z1 + 1; z++) if (!this.onWithin(x, z, 1) || this.hole(x, z)) return false;
        }
        return true;
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int minX = Math.max(boundingBox.getMinX(), chunkBox.getMinX()), maxX = Math.min(boundingBox.getMaxX(), chunkBox.getMaxX());
        int minZ = Math.max(boundingBox.getMinZ(), chunkBox.getMinZ()), maxZ = Math.min(boundingBox.getMaxZ(), chunkBox.getMaxZ());
        BlockPos.Mutable p = new BlockPos.Mutable();
        int lavaTop = this.ground - 1, lakeFloor = this.ground - 1 - this.lakeDepth;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!this.on(x, z)) continue;
                int bottom = this.bottomAt(x, z);
                boolean lake = this.inLake(x, z);
                boolean hole = lake && this.hole(x, z);
                for (int y = bottom; y <= this.ground; y++) {
                    if (!chunkBox.contains(p.set(x, y, z))) continue;
                    BlockState state;
                    if (lake && y == this.ground) state = AIR;
                    else if (lake && y > lakeFloor) state = LAVA;
                    else if (hole) state = AIR;                    // the hole, under the lake: lava pours through
                    else {
                        double h = BurnNoise.hash(x, y, z, this.seed + 4);
                        boolean byLava = lake && y == lakeFloor || (!lake && y >= this.ground - 1 && this.nearLake(x, z));
                        if (byLava) state = h < 0.6 ? BLACKSTONE : MAGMA;
                        else if (y == this.ground) state = h < 0.25 ? GRAVEL : h < 0.55 ? COBBLE : STONE;
                        else if (y - bottom <= 1) state = h < 0.5 ? COBBLE : STONE;
                        else state = h < 0.04 ? MAGMA : STONE;
                    }
                    world.setBlockState(p, state, 2);
                }
                if (hole && chunkBox.contains(p.set(x, lakeFloor + 1, z))) BurnholdCavernPiece.flow(world, p.toImmutable());
            }
        }
    }

    private boolean nearLake(int x, int z) {
        return this.inLake(x + 1, z) || this.inLake(x - 1, z) || this.inLake(x, z + 1) || this.inLake(x, z - 1);
    }
}
