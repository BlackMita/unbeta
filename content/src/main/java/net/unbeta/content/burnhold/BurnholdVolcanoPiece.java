package net.unbeta.content.burnhold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.BlockTags;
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
 * One volcano cone over a burnhold, rising from the ground around it: rock and gravel slopes, an obsidian lip, and a
 * crater with lava in it. The main cone's crater floor has a hole down into the cavern, and its lava pours through.
 */
public final class BurnholdVolcanoPiece extends StructurePiece {

    private static final BlockState LAVA = Blocks.LAVA.getDefaultState();
    private static final BlockState AIR = Blocks.AIR.getDefaultState();
    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.getDefaultState();
    private static final BlockState STONE = Blocks.STONE.getDefaultState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.getDefaultState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.getDefaultState();
    private static final BlockState BLACKSTONE = Blocks.BLACKSTONE.getDefaultState();
    private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.getDefaultState();

    final int cx, cz, baseY, baseR, height, holeR, holeBottom;
    final long seed;

    /** holeR 0: no hole (a smaller cone of the cluster). */
    BurnholdVolcanoPiece(int cx, int cz, int baseY, int baseR, int height, int holeR, int holeBottom, long seed) {
        super(Burnholds.VOLCANO, 0, new BlockBox(cx - baseR - 3, Math.min(baseY - 12, holeR > 0 ? holeBottom : baseY - 12),
                cz - baseR - 3, cx + baseR + 3, baseY + height + 2, cz + baseR + 3));
        this.cx = cx;
        this.cz = cz;
        this.baseY = baseY;
        this.baseR = baseR;
        this.height = height;
        this.holeR = holeR;
        this.holeBottom = holeBottom;
        this.seed = seed;
    }

    public BurnholdVolcanoPiece(NbtCompound nbt) {
        super(Burnholds.VOLCANO, nbt);
        this.cx = nbt.getInt("CX");
        this.cz = nbt.getInt("CZ");
        this.baseY = nbt.getInt("BaseY");
        this.baseR = nbt.getInt("BaseR");
        this.height = nbt.getInt("H");
        this.holeR = nbt.getInt("HoleR");
        this.holeBottom = nbt.getInt("HoleBottom");
        this.seed = nbt.getLong("Seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putInt("CX", cx);
        nbt.putInt("CZ", cz);
        nbt.putInt("BaseY", baseY);
        nbt.putInt("BaseR", baseR);
        nbt.putInt("H", height);
        nbt.putInt("HoleR", holeR);
        nbt.putInt("HoleBottom", holeBottom);
        nbt.putLong("Seed", seed);
    }

    int craterR() {
        return Math.max(4, (int) Math.round(this.baseR * 0.38));
    }

    /** The cone's slope height at a distance from its centre (no crater). */
    private double slope(double d) {
        double u = Math.min(1, d / this.baseR);
        return this.baseY + this.height * Math.pow(1 - u, 1.35);
    }

    /** The crater's lava surface. */
    int craterLava() {
        return (int) Math.round(this.slope(this.craterR())) - 5;
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int minX = Math.max(boundingBox.getMinX(), chunkBox.getMinX()), maxX = Math.min(boundingBox.getMaxX(), chunkBox.getMaxX());
        int minZ = Math.max(boundingBox.getMinZ(), chunkBox.getMinZ()), maxZ = Math.min(boundingBox.getMaxZ(), chunkBox.getMaxZ());
        int crater = this.craterR();
        int lavaTop = this.craterLava();
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double dx = x - this.cx, dz = z - this.cz;
                double d = Math.sqrt(dx * dx + dz * dz) * (0.9 + 0.2 * BurnNoise.noise(x, z, 8, this.seed));
                if (d > this.baseR + 2) continue;
                int ground = this.groundAt(world, x, z);
                // Toward its foot the slope runs down into whatever ground is there (no cliff where that's lower).
                double foot = Math.max(0, Math.min(1, (d / this.baseR - 0.45) / 0.55));
                foot = foot * foot * (3 - 2 * foot);
                int top = (int) Math.round(this.slope(d) * (1 - foot) + ground * foot + (BurnNoise.noise(x, z, 4, this.seed + 1) - 0.5) * 2 * (1 - foot));
                boolean inCrater = d < crater;
                int fillTop = inCrater ? lavaTop - 2 : top;
                // Rock from the ground up to the slope (or the crater floor), clearing trees and plants above.
                for (int y = Math.min(ground, fillTop) - 1; y <= this.boundingBox.getMaxY(); y++) {
                    if (!chunkBox.contains(p.set(x, y, z))) continue;
                    BlockState state;
                    if (y <= fillTop) {
                        if (y <= ground - 3 && !inCrater) continue;   // the old ground stays as it is, deep down
                        double h = BurnNoise.hash(x, y, z, this.seed + 2);
                        boolean surface = y == fillTop;
                        if (inCrater || d < crater + 1.5) state = h < 0.65 ? BLACKSTONE : MAGMA;
                        else if (surface) state = h < 0.45 ? GRAVEL : h < 0.75 ? COBBLE : STONE;
                        else state = h < 0.12 ? COBBLE : STONE;
                    } else if (inCrater && y <= lavaTop) {
                        state = LAVA;
                    } else if (inCrater) {
                        state = AIR;   // the crater is open to the sky, whatever stood there before
                    } else {
                        BlockState old = world.getBlockState(p);
                        if (old.isAir()) continue;
                        if (y <= ground && !isTree(old)) continue;
                        state = AIR;
                    }
                    world.setBlockState(p, state, 2);
                }
                // The way down: from the crater floor to the cavern.
                if (this.holeR > 0 && Math.sqrt(dx * dx + dz * dz) <= this.holeR) {
                    for (int y = this.holeBottom; y <= lavaTop - 2; y++) {
                        if (chunkBox.contains(p.set(x, y, z))) world.setBlockState(p, CAVE_AIR, 2);
                    }
                    // Its lava pours in from the crater.
                    if (chunkBox.contains(p.set(x, lavaTop - 1, z))) {
                        world.setBlockState(p, LAVA, 2);
                        BurnholdCavernPiece.flow(world, p.toImmutable());
                    }
                }
            }
        }
    }

    /** The ground at (x, z): the top solid block, ignoring trees and plants. */
    private int groundAt(StructureWorldAccess world, int x, int z) {
        BlockPos.Mutable p = new BlockPos.Mutable(x, this.boundingBox.getMaxY(), z);
        int floor = Math.max(world.getBottomY(), this.baseY - 24);
        for (int y = this.boundingBox.getMaxY(); y > floor; y--) {
            BlockState s = world.getBlockState(p.setY(y));
            if (s.isAir() || isTree(s) || !s.blocksMovement() && s.getFluidState().isEmpty()) continue;
            return y;
        }
        return this.baseY;
    }

    private static boolean isTree(BlockState s) {
        return s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.LEAVES) || s.isOf(Blocks.SNOW) || s.isIn(BlockTags.REPLACEABLE_BY_TREES);
    }
}
