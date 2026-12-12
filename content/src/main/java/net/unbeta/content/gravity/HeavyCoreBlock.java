package net.unbeta.content.gravity;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

import java.util.List;

/**
 * A placed Heavy Core. It keeps no down of its own: its down is the ground of the face it sits on, and the core
 * mined from it remembers that down (see HeavyCore).
 */
public class HeavyCoreBlock extends Block {

    private static final VoxelShape SHAPE = Block.createCuboidShape(4.0, 0.0, 4.0, 12.0, 8.0, 12.0);

    public HeavyCoreBlock(Settings settings) {
        super(settings);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPE;
    }

    @Override
    public List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        List<ItemStack> drops = super.getDroppedStacks(state, builder);
        Vec3d origin = builder.getOptional(LootContextParameters.ORIGIN);
        if (origin == null) return drops;
        Direction down = HeavyCore.downAt(builder.getWorld(), BlockPos.ofFloored(origin));
        for (ItemStack stack : drops) if (stack.isOf(HeavyCore.ITEM)) HeavyCore.setDown(stack, down);
        return drops;
    }

    @Override
    public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
        ItemStack stack = super.getPickStack(world, pos, state);
        if (world instanceof World w) HeavyCore.setDown(stack, HeavyCore.downAt(w, pos));
        return stack;
    }
}
