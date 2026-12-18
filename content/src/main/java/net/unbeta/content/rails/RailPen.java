package net.unbeta.content.rails;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.StructureWorldAccess;

/**
 * Writes rail lines and stations into one chunk and nowhere else. Every chunk a line or station passes through
 * draws its own share, so the result is the same whatever order the chunks are made in.
 */
final class RailPen {

    final StructureWorldAccess world;
    final int minX, minZ, maxX, maxZ;
    private final BlockPos.Mutable m = new BlockPos.Mutable();

    RailPen(StructureWorldAccess world, int minX, int minZ) {
        this.world = world;
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = minX + 15;
        this.maxZ = minZ + 15;
    }

    boolean in(int x, int z) {
        return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
    }

    /** True when a square around a place (reaching {@code reach} each way) touches this chunk. */
    boolean near(int x, int z, int reach) {
        return x + reach >= this.minX && x - reach <= this.maxX && z + reach >= this.minZ && z - reach <= this.maxZ;
    }

    boolean inHeight(int y) {
        return y > this.world.getBottomY() + 1 && y < this.world.getTopY() - 1;
    }

    /** The block at a place in this chunk (air outside it). */
    BlockState get(int x, int y, int z) {
        if (!this.in(x, z) || !this.inHeight(y)) return Blocks.AIR.getDefaultState();
        return this.world.getBlockState(this.m.set(x, y, z));
    }

    boolean solid(int x, int y, int z) {
        if (!this.in(x, z) || !this.inHeight(y)) return false;
        this.m.set(x, y, z);
        return this.world.getBlockState(this.m).isSolidBlock(this.world, this.m);
    }

    boolean fluid(int x, int y, int z) {
        return !this.get(x, y, z).getFluidState().isEmpty();
    }

    /** Never touched: bedrock and the bottom of the world. */
    boolean locked(int x, int y, int z) {
        return !this.in(x, z) || !this.inHeight(y) || this.get(x, y, z).isOf(Blocks.BEDROCK);
    }

    /** Sets a block, in this chunk only. Grass under it that was snowy (from snow just cleared) is not any more. */
    boolean set(int x, int y, int z, BlockState state) {
        if (state == null || this.locked(x, y, z)) return false;
        this.world.setBlockState(this.m.set(x, y, z), state, 2);
        if (!state.isOf(Blocks.SNOW) && !state.isOf(Blocks.SNOW_BLOCK) && this.inHeight(y - 1)) {
            BlockState below = this.world.getBlockState(this.m.set(x, y - 1, z));
            if (below.contains(net.minecraft.state.property.Properties.SNOWY) && below.get(net.minecraft.state.property.Properties.SNOWY)) {
                this.world.setBlockState(this.m, below.with(net.minecraft.state.property.Properties.SNOWY, false), 2);
            }
        }
        return true;
    }

    BlockPos pos(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    /** A rail, or the deck under one: never dug away by another line's headroom. */
    static boolean structural(BlockState state) {
        return state.getBlock() instanceof AbstractRailBlock
                || state.isOf(Blocks.OAK_PLANKS)
                || state.isOf(Blocks.REDSTONE_BLOCK)
                || state.isOf(Blocks.REDSTONE_TORCH);
    }
}
