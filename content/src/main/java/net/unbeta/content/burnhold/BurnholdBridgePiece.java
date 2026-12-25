package net.unbeta.content.burnhold;

import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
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

/** A narrow stone-brick bridge from one burnhold building's door to another's, through the open air of the cavern. */
public final class BurnholdBridgePiece extends StructurePiece {

    final BlockPos from, to;
    final long seed;

    BurnholdBridgePiece(BlockPos from, BlockPos to, long seed) {
        super(Burnholds.BRIDGE, 0, BlockBox.create(from, to).expand(1));
        this.from = from;
        this.to = to;
        this.seed = seed;
    }

    public BurnholdBridgePiece(NbtCompound nbt) {
        super(Burnholds.BRIDGE, nbt);
        this.from = BlockPos.fromLong(nbt.getLong("From"));
        this.to = BlockPos.fromLong(nbt.getLong("To"));
        this.seed = nbt.getLong("Seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putLong("From", from.asLong());
        nbt.putLong("To", to.asLong());
        nbt.putLong("Seed", seed);
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int dx = this.to.getX() - this.from.getX(), dz = this.to.getZ() - this.from.getZ(), dy = this.to.getY() - this.from.getY();
        int steps = Math.max(Math.abs(dx), Math.abs(dz));
        if (steps == 0) return;
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int cx = this.from.getX() + (int) Math.round(dx * t), cz = this.from.getZ() + (int) Math.round(dz * t);
            double fy = this.from.getY() + dy * t;
            int y = (int) Math.floor(fy);
            boolean half = fy - y >= 0.5;
            // Three wide (a plus at each step), so there are no gaps to fall through, even going cornerwise.
            for (int[] o : PLUS) {
                int x = cx + o[0], z = cz + o[1];
                if (!chunkBox.contains(p.set(x, y, z)) || !world.getBlockState(p).isAir()) continue;   // never through rock or buildings
                double h = BurnNoise.hash(x, y, z, this.seed);
                world.setBlockState(p, h < 0.2 ? Blocks.CRACKED_STONE_BRICKS.getDefaultState() : Blocks.STONE_BRICKS.getDefaultState(), 2);
                if (half && world.getBlockState(p.set(x, y + 1, z)).isAir()) {
                    world.setBlockState(p, Blocks.STONE_BRICK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM), 2);
                }
            }
        }
    }

    private static final int[][] PLUS = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
}
