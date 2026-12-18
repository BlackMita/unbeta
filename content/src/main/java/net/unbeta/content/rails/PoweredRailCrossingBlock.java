package net.unbeta.content.rails;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PoweredRailBlock;
import net.minecraft.block.enums.RailShape;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * A powered rail crossing (see CrossingRails). It is powered by redstone, or by a powered rail on any of its four
 * sides that is itself powered (within the usual 8 rails of a source), and passes power on along both lines.
 */
public class PoweredRailCrossingBlock extends PoweredRailBlock {

    public PoweredRailCrossingBlock(Settings settings) {
        super(settings);
    }

    /** Never reshaped: it already joins all four ways. */
    @Override
    protected BlockState updateBlockState(World world, BlockPos pos, BlockState state, boolean forceUpdate) {
        return state;
    }

    /** Powered from redstone, or along either of its two lines. */
    @Override
    protected void updateBlockState(BlockState state, World world, BlockPos pos, Block neighbor) {
        boolean was = state.get(POWERED);
        boolean now = world.isReceivingRedstonePower(pos);
        for (RailShape axis : new RailShape[] {RailShape.EAST_WEST, RailShape.NORTH_SOUTH}) {
            if (now) break;
            BlockState along = state.with(SHAPE, axis);
            now = this.isPoweredByOtherRails(world, pos, along, true, 0) || this.isPoweredByOtherRails(world, pos, along, false, 0);
        }
        if (now != was) {
            world.setBlockState(pos, state.with(POWERED, now), Block.NOTIFY_ALL);
            world.updateNeighborsAlways(pos.down(), this);
        }
    }

    @Override
    public void neighborUpdate(BlockState state, World world, BlockPos pos, Block sourceBlock, BlockPos sourcePos, boolean notify) {
        if (!world.isClient && CrossingRails.revertIfBroken(state, world, pos)) return;
        super.neighborUpdate(state, world, pos, sourceBlock, sourcePos, notify);
    }

    @Override
    public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
        return new ItemStack(Blocks.POWERED_RAIL);
    }

    @Override
    public BlockState rotate(BlockState state, BlockRotation rotation) {
        return state;
    }

    @Override
    public BlockState mirror(BlockState state, BlockMirror mirror) {
        return state;
    }
}
