package net.unbeta.content.burnhold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;

/**
 * A walkway between two burnhold rooms' doors, slanting through the open air of the cavern in half-block steps. Two or
 * three wide, under a roof (whole, or in stretches) exactly as wide as its floor: a hookshot into the roof's underside
 * always lands you on the floor beneath it. In ruins: blocks missing here and there, and now and then a gap to jump.
 */
public final class BurnholdBridgePiece extends StructurePiece {

    /** How many blocks are missing, everywhere in the ruins. */
    static final double RUIN = 0.09;

    final BlockPos from, to;
    final boolean wide, roofed;
    final long seed;

    BurnholdBridgePiece(BlockPos from, BlockPos to, boolean wide, boolean roofed, long seed) {
        super(Burnholds.BRIDGE, 0, new BlockBox(Math.min(from.getX(), to.getX()) - 2, Math.min(from.getY(), to.getY()) - 1, Math.min(from.getZ(), to.getZ()) - 2,
                Math.max(from.getX(), to.getX()) + 2, Math.max(from.getY(), to.getY()) + 6, Math.max(from.getZ(), to.getZ()) + 2));
        this.from = from;
        this.to = to;
        this.wide = wide;
        this.roofed = roofed;
        this.seed = seed;
    }

    public BurnholdBridgePiece(NbtCompound nbt) {
        super(Burnholds.BRIDGE, nbt);
        this.from = BlockPos.fromLong(nbt.getLong("From"));
        this.to = BlockPos.fromLong(nbt.getLong("To"));
        this.wide = nbt.getBoolean("Wide");
        this.roofed = nbt.getBoolean("Roofed");
        this.seed = nbt.getLong("Seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putLong("From", from.asLong());
        nbt.putLong("To", to.asLong());
        nbt.putBoolean("Wide", wide);
        nbt.putBoolean("Roofed", roofed);
        nbt.putLong("Seed", seed);
    }

    /** Stone brick, cracked and mossy, with some blackstone among it. */
    static BlockState masonry(int x, int y, int z, long seed) {
        double h = BurnNoise.hash(x, y, z, seed);
        return h < 0.18 ? Blocks.BLACKSTONE.getDefaultState() : h < 0.36 ? Blocks.CRACKED_STONE_BRICKS.getDefaultState()
                : h < 0.42 ? Blocks.MOSSY_STONE_BRICKS.getDefaultState() : Blocks.STONE_BRICKS.getDefaultState();
    }

    static BlockState slab(int x, int y, int z, long seed, SlabType type) {
        return (BurnNoise.hash(x, y, z, seed + 21) < 0.2 ? Blocks.BLACKSTONE_SLAB : Blocks.STONE_BRICK_SLAB).getDefaultState().with(SlabBlock.TYPE, type);
    }

    /** Open air, or one of the bars a room hangs by (a walkway goes through those). */
    private static boolean free(BlockState s) {
        return s.isAir() || s.isOf(Blocks.IRON_BARS);
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        double dx = this.to.getX() - this.from.getX(), dz = this.to.getZ() - this.from.getZ(), dy = this.to.getY() - this.from.getY();
        double len = Math.hypot(dx, dz);
        if (len < 1) return;
        double ux = dx / len, uz = dz / len;
        // A gap or two to jump in the longer ones.
        double[] gaps = len < 13 || BurnNoise.hash(1, 0, 0, this.seed) > 0.75 ? new double[0]
                : len < 28 ? new double[] {5 + BurnNoise.hash(2, 0, 0, this.seed) * (len - 10)}
                : new double[] {5 + BurnNoise.hash(2, 0, 0, this.seed) * (len / 2 - 8), len / 2 + 3 + BurnNoise.hash(3, 0, 0, this.seed) * (len / 2 - 8)};
        BlockPos.Mutable p = new BlockPos.Mutable();
        int minX = Math.max(boundingBox.getMinX(), chunkBox.getMinX()), maxX = Math.min(boundingBox.getMaxX(), chunkBox.getMaxX());
        int minZ = Math.max(boundingBox.getMinZ(), chunkBox.getMinZ()), maxZ = Math.min(boundingBox.getMaxZ(), chunkBox.getMaxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double px = x - this.from.getX(), pz = z - this.from.getZ();
                double s = px * ux + pz * uz, side = pz * ux - px * uz;
                if (s < -0.8 || s > len + 0.8) continue;
                if (this.wide ? Math.abs(side) > 1.5 : side < -0.72 || side > 1.3) continue;
                double t = MathHelper.clamp(s / len, 0, 1);
                int halves = (int) Math.floor((this.from.getY() + 1 + dy * t) * 2 + 0.5);
                int y = Math.floorDiv(halves, 2);          // the first air block over the deck (or its half step)
                boolean half = (halves & 1) != 0;
                boolean end = s < 2 || s > len - 2;
                double gap = 99;
                for (double g : gaps) gap = Math.min(gap, Math.abs(s - g));
                // The deck.
                boolean missing = !end && (gap < 0.95 || gap > 3 && BurnNoise.hash(x, 7, z, this.seed) < RUIN);
                if (!missing) {
                    if (free(world.getBlockState(p.set(x, y - 1, z)))) world.setBlockState(p, masonry(x, y - 1, z, this.seed), 2);
                    if (half && free(world.getBlockState(p.set(x, y, z)))) world.setBlockState(p, slab(x, y, z, this.seed, SlabType.BOTTOM), 2);
                }
                for (int h = half && !missing ? 1 : 0; h < 3; h++) {
                    if (world.getBlockState(p.set(x, y + h, z)).isOf(Blocks.IRON_BARS)) world.setBlockState(p, Blocks.CAVE_AIR.getDefaultState(), 2);
                }
                // The roof, the same width as the deck: whole, or only in stretches. Never further from a floor to land on.
                int ry = y + 3 + (half ? 1 : 0);
                boolean covered = this.roofed || BurnNoise.noise(s, this.seed & 0xFF, 5, this.seed + 5) > 0.45;
                boolean roof = covered && gap > 1.6 && BurnNoise.hash(x, 8, z, this.seed) >= RUIN;
                if (roof && world.getBlockState(p.set(x, ry, z)).isAir()) {
                    world.setBlockState(p, Math.abs(side - (this.wide ? 0 : 0.3)) < 0.75 ? masonry(x, ry, z, this.seed) : slab(x, ry, z, this.seed, SlabType.BOTTOM), 2);
                }
                // Posts at the sides hold it up.
                boolean edge = this.wide ? Math.abs(side) > 0.9 : side > 0.75;
                if (covered && !missing && gap > 1.6 && edge && s > 2.5 && s < len - 2.5 && Math.floorMod((int) Math.floor(s), 6) == 3) {
                    boolean bars = BurnNoise.hash((int) Math.floor(s), 9, 0, this.seed) < 0.5;
                    for (int h = y + (half ? 1 : 0); h < ry; h++) {
                        if (!world.getBlockState(p.set(x, h, z)).isAir()) continue;
                        world.setBlockState(p, bars ? Blocks.IRON_BARS.getDefaultState() : masonry(x, h, z, this.seed), 2);
                    }
                }
            }
        }
    }
}
