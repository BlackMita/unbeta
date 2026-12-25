package net.unbeta.content.endersnail;

import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.unbeta.content.obsidiandoor.XpHelper;
import org.jetbrains.annotations.Nullable;

/**
 * An Endersnail's shell, set down: right-click it to pour a level of your experience into it (as many times as you
 * like). Break it and everything in it comes back out as orbs (and the shell drops, empty, to use again).
 */
public class EndersnailShellBlock extends BlockWithEntity {

    private static final VoxelShape SHAPE = Block.createCuboidShape(3, 0, 3, 13, 10, 13);

    public EndersnailShellBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.getDefaultState().with(HorizontalFacingBlock.FACING, net.minecraft.util.math.Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(HorizontalFacingBlock.FACING);
    }

    @Override
    public @Nullable BlockState getPlacementState(ItemPlacementContext ctx) {
        return this.getDefaultState().with(HorizontalFacingBlock.FACING, ctx.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPE;
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    public @Nullable BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new EndersnailShellBlockEntity(pos, state);
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!(world.getBlockEntity(pos) instanceof EndersnailShellBlockEntity shell)) return ActionResult.PASS;
        int before = XpHelper.totalPoints(player);
        if (before <= 0) return ActionResult.PASS;
        if (world.isClient) return ActionResult.SUCCESS;
        // A level a click (what's left of the last one, if there's no whole level).
        if (player.experienceLevel > 0) player.addExperienceLevels(-1);
        else player.addExperience(-before);
        int taken = Math.max(0, before - XpHelper.totalPoints(player));
        shell.add(taken);
        world.playSound(null, pos, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.BLOCKS, 0.6F, 0.5F + world.random.nextFloat() * 0.2F);
        if (world instanceof ServerWorld sw) sw.spawnParticles(ParticleTypes.REVERSE_PORTAL, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.2, 0.2, 0.2, 0.02);
        return ActionResult.CONSUME;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && world instanceof ServerWorld sw
                && world.getBlockEntity(pos) instanceof EndersnailShellBlockEntity shell && shell.stored() > 0) {
            // Out it all comes.
            ExperienceOrbEntity.spawn(sw, Vec3d.ofCenter(pos), shell.stored());
            shell.add(-shell.stored());
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }
}
