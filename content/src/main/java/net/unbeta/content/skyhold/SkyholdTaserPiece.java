package net.unbeta.content.skyhold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.unbeta.content.taser.Taser;
import net.unbeta.content.taser.TaserBlock;
import net.unbeta.content.taser.TaserBlockEntity;

/** A taser left on the wall or the floor of a Skyhold room, now and then on a Redstone Block: a hint of what can be done. */
public final class SkyholdTaserPiece extends StructurePiece {

    private final long seed;

    /** Its box is the part of the room in one chunk, so that one chunk alone places it. */
    public SkyholdTaserPiece(BlockBox room, long seed) {
        super(Skyhold.TASER, 0, oneChunk(room));
        this.seed = seed;
    }

    public SkyholdTaserPiece(NbtCompound nbt) {
        super(Skyhold.TASER, nbt);
        this.seed = nbt.getLong("Seed");
    }

    private static BlockBox oneChunk(BlockBox room) {
        int x = room.getCenter().getX() >> 4 << 4, z = room.getCenter().getZ() >> 4 << 4;
        return new BlockBox(Math.max(room.getMinX(), x), room.getMinY(), Math.max(room.getMinZ(), z),
                Math.min(room.getMaxX(), x + 15), room.getMaxY(), Math.min(room.getMaxZ(), z + 15));
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putLong("Seed", this.seed);
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random unused, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
        java.util.Random random = new java.util.Random(this.seed);
        BlockBox b = this.boundingBox;
        boolean wall = random.nextInt(5) < 3;
        for (int i = 0; i < 400; i++) {
            if (i == 200) wall = !wall;
            BlockPos at = new BlockPos(b.getMinX() + random.nextInt(b.getBlockCountX()), b.getMinY() + 1 + (wall ? 1 + random.nextInt(2) : 0), b.getMinZ() + random.nextInt(b.getBlockCountZ()));
            Direction d = wall ? Direction.fromHorizontal(random.nextInt(4)) : Direction.UP;
            BlockPos base = at.offset(d.getOpposite());
            if (!box.contains(at) || !box.contains(base) || !world.getBlockState(at).isAir() || !world.getBlockState(at.up()).isAir()) continue;
            BlockState state = TaserBlock.BLOCK.getDefaultState().with(TaserBlock.FACING, d), on = world.getBlockState(base);
            // On the room's own walls and floor, not on a chest, a lamp or a shelf.
            if (!state.canPlaceAt(world, at) || on.isOf(Blocks.GLOWSTONE) || on.isOf(Blocks.BOOKSHELF) || on.hasBlockEntity()) continue;
            if (random.nextInt(3) == 0) world.setBlockState(base, Blocks.REDSTONE_BLOCK.getDefaultState(), 2);
            world.setBlockState(at, state, 2);
            if (world.getBlockEntity(at) instanceof TaserBlockEntity taser) {
                ItemStack stack = new ItemStack(Taser.TASER);
                stack.setDamage(random.nextInt(stack.getMaxDamage()));
                taser.set(stack);
            }
            return;
        }
    }
}
