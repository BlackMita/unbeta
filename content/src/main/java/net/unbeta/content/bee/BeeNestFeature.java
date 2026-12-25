package net.unbeta.content.bee;

import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

/** A bee nest on the side of a tree trunk near here, if there's a tree (about one chunk in four gets one). */
public class BeeNestFeature extends Feature<DefaultFeatureConfig> {

    public BeeNestFeature() {
        super(DefaultFeatureConfig.CODEC);
    }

    @Override
    public boolean generate(FeatureContext<DefaultFeatureConfig> context) {
        StructureWorldAccess world = context.getWorld();
        Random random = context.getRandom();
        BlockPos origin = context.getOrigin();
        for (int tries = 0; tries < 12; tries++) {
            int x = origin.getX() + random.nextInt(15) - 7, z = origin.getZ() + random.nextInt(15) - 7;
            for (int y = origin.getY() + 6; y > origin.getY() - 14; y--) {
                BlockPos log = new BlockPos(x, y, z);
                BlockState s = world.getBlockState(log);
                if (!s.isIn(BlockTags.LOGS) || !(s.getBlock() instanceof PillarBlock) || s.get(PillarBlock.AXIS) != Direction.Axis.Y) continue;
                // Under the leaves, with trunk below (not the very bottom of the tree).
                if (!world.getBlockState(log.down()).isIn(BlockTags.LOGS)) continue;
                Direction side = Direction.Type.HORIZONTAL.random(random);
                BlockPos spot = log.offset(side);
                if (!world.getBlockState(spot).isAir() || !world.getBlockState(spot.offset(side)).isAir()) continue;
                world.setBlockState(spot, Blocks.BEE_NEST.getDefaultState().with(BeehiveBlock.FACING, side), Block_NOTIFY);
                return true;
            }
        }
        return false;
    }

    private static final int Block_NOTIFY = 2;
}
