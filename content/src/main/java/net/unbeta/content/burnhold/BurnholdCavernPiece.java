package net.unbeta.content.burnhold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluids;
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
 * The burnhold's cavern: a huge hollow dome from just above the bedrock up to a few blocks under the volcano, with
 * the biggest lava lake on its floor. Its walls are sealed (no water leaking in), and scorched near the lava.
 *
 * Everything below the cavern's ceiling, inside this piece's box, is "in the burnhold" (Heat Stroke, Superheated).
 */
public final class BurnholdCavernPiece extends StructurePiece {

    private static final BlockState AIR = Blocks.CAVE_AIR.getDefaultState();
    private static final BlockState LAVA = Blocks.LAVA.getDefaultState();
    private static final BlockState STONE = Blocks.STONE.getDefaultState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.getDefaultState();
    private static final BlockState OBSIDIAN = Blocks.OBSIDIAN.getDefaultState();
    private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.getDefaultState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.getDefaultState();

    final int cx, cz, radius, bottomY, topY;
    final long seed;

    BurnholdCavernPiece(int cx, int cz, int radius, int bottomY, int topY, long seed) {
        super(Burnholds.CAVERN, 0, new BlockBox(cx - radius - 3, bottomY - 3, cz - radius - 3, cx + radius + 3, topY + 3, cz + radius + 3));
        this.cx = cx;
        this.cz = cz;
        this.radius = radius;
        this.bottomY = bottomY;
        this.topY = topY;
        this.seed = seed;
    }

    public BurnholdCavernPiece(NbtCompound nbt) {
        super(Burnholds.CAVERN, nbt);
        this.cx = nbt.getInt("CX");
        this.cz = nbt.getInt("CZ");
        this.radius = nbt.getInt("R");
        this.bottomY = nbt.getInt("Bottom");
        this.topY = nbt.getInt("Top");
        this.seed = nbt.getLong("Seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putInt("CX", cx);
        nbt.putInt("CZ", cz);
        nbt.putInt("R", radius);
        nbt.putInt("Bottom", bottomY);
        nbt.putInt("Top", topY);
        nbt.putLong("Seed", seed);
    }

    /** Top of the bottom lava lake. */
    int lakeLevel() {
        return this.bottomY + 7;
    }

    /** The cavern's reach from its middle at this height (before the ragged wall). */
    double radiusAt(int y) {
        double t = (y - this.bottomY) / (double) (this.topY - this.bottomY);
        // Nearly as wide at the floor as in the middle, so the bottom lake is a small sea.
        double u = t < 0.42 ? (t - 0.42) / 1.3 : (t - 0.42) / 0.64;
        return this.radius * Math.sqrt(Math.max(0, 1 - u * u));
    }

    /** True where the cavern is open (or lava): inside its dome, above its floor. */
    boolean open(int x, int y, int z) {
        if (y < this.floorAt(x, z) || y > this.topY) return false;
        double dx = x - this.cx, dz = z - this.cz;
        double wall = this.radiusAt(y) * (0.84 + 0.32 * BurnNoise.noise3(x, y * 1.6, z, 18, this.seed));
        return dx * dx + dz * dz < wall * wall;
    }

    /** The cavern floor: a bowl under the bottom lake. */
    int floorAt(int x, int z) {
        double dx = x - this.cx, dz = z - this.cz;
        double t = Math.min(1, Math.sqrt(dx * dx + dz * dz) / this.radius);
        return this.bottomY + (int) Math.round(t * t * 6 + BurnNoise.noise(x, z, 9, this.seed + 1) * 2);
    }

    /** Inside the burnhold proper: below its ceiling, within its reach. */
    public boolean contains(BlockPos pos) {
        if (pos.getY() > this.topY || pos.getY() < this.bottomY - 3) return false;
        double dx = pos.getX() - this.cx, dz = pos.getZ() - this.cz;
        return dx * dx + dz * dz <= (this.radius + 2) * (double) (this.radius + 2);
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int minX = Math.max(boundingBox.getMinX(), chunkBox.getMinX()), maxX = Math.min(boundingBox.getMaxX(), chunkBox.getMaxX());
        int minZ = Math.max(boundingBox.getMinZ(), chunkBox.getMinZ()), maxZ = Math.min(boundingBox.getMaxZ(), chunkBox.getMaxZ());
        int minY = Math.max(boundingBox.getMinY(), world.getBottomY() + 1), maxY = Math.min(boundingBox.getMaxY(), world.getTopY() - 1);
        int lake = this.lakeLevel();
        BlockPos.Mutable p = new BlockPos.Mutable();
        double reach = this.radius * 1.17 + 3;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double dx = x - this.cx, dz = z - this.cz;
                if (dx * dx + dz * dz > reach * reach) continue;   // nowhere near the wall
                for (int y = minY; y <= maxY; y++) {
                    p.set(x, y, z);
                    if (this.open(x, y, z)) {
                        world.setBlockState(p, y <= lake ? LAVA : AIR, 2);
                        continue;
                    }
                    // The shell: sealed against water, scorched near the lava.
                    if (!this.nearOpen(x, y, z)) continue;
                    BlockState old = world.getBlockState(p);
                    if (old.isOf(Blocks.BEDROCK)) continue;
                    boolean wet = !old.getFluidState().isEmpty();
                    boolean air = old.isAir();
                    double h = BurnNoise.hash(x, y, z, this.seed + 2);
                    if (y <= lake + 2) {
                        world.setBlockState(p, h < 0.4 ? OBSIDIAN : h < 0.65 ? MAGMA : STONE, 2);
                    } else if (wet || air) {
                        world.setBlockState(p, h < 0.2 ? COBBLE : STONE, 2);
                    } else if (h < 0.05 && y < lake + 14) {
                        world.setBlockState(p, MAGMA, 2);
                    } else if (h < 0.11 && y > lake + 14) {
                        world.setBlockState(p, h < 0.1 ? GRAVEL : COBBLE, 2);
                    }
                }
            }
        }
        // One or two Bone Serpents in the bottom lake, from the start.
        BlockPos home = this.serpentHome();
        if (chunkBox.contains(home) && world.getFluidState(home).isIn(net.minecraft.registry.tag.FluidTags.LAVA)) {
            net.unbeta.content.serpent.BoneSerpents.stock(world, home, 1 + (int) (BurnNoise.hash(0, 1, 0, this.seed) * 2));
        }
    }

    /** Where the bottom lake's serpents start: well out in the lake, a few blocks under its top. */
    BlockPos serpentHome() {
        double a = BurnNoise.hash(0, 0, 0, this.seed + 9) * Math.PI * 2, d = this.radius * 0.3;
        return new BlockPos(this.cx + (int) Math.round(Math.cos(a) * d), this.lakeLevel() - 3, this.cz + (int) Math.round(Math.sin(a) * d));
    }

    private boolean nearOpen(int x, int y, int z) {
        return this.open(x + 2, y, z) || this.open(x - 2, y, z) || this.open(x, y, z + 2) || this.open(x, y, z - 2)
                || this.open(x, y + 2, z) || this.open(x, y - 2, z);
    }

    static void flow(StructureWorldAccess world, BlockPos pos) {
        world.scheduleFluidTick(pos, Fluids.LAVA, 2);
    }
}
