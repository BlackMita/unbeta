package net.unbeta.content.serpent;

import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.Waterloggable;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What's left of a Bone Serpent: its skull, its eyes gone dark. Nothing breaks it. It holds what the serpent stole,
 * and anyone can put things in or take them out, like a bone pile. On lava it floats; in water it sinks to the bottom.
 * Set it alight (flint and steel, a lit torch or jack o'lantern) and the serpent comes back.
 */
public class BoneSerpentSkullBlock extends BlockWithEntity implements Waterloggable {

    public static final BooleanProperty WATERLOGGED = Properties.WATERLOGGED;
    private static final VoxelShape SHAPE = Block.createCuboidShape(3, 0, 3, 13, 8, 13);

    public BoneSerpentSkullBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.getDefaultState().with(HorizontalFacingBlock.FACING, Direction.NORTH).with(WATERLOGGED, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(HorizontalFacingBlock.FACING, WATERLOGGED);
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
        return new BoneSerpentSkullBlockEntity(pos, state);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.get(WATERLOGGED) ? Fluids.WATER.getStill(false) : super.getFluidState(state);
    }

    @Override
    public BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighbor, WorldAccess world,
                                                BlockPos pos, BlockPos neighborPos) {
        if (state.get(WATERLOGGED)) world.scheduleFluidTick(pos, Fluids.WATER, Fluids.WATER.getTickRate(world));
        return super.getStateForNeighborUpdate(state, direction, neighbor, world, pos, neighborPos);
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!(world.getBlockEntity(pos) instanceof BoneSerpentSkullBlockEntity skull)) return ActionResult.PASS;
        ItemStack held = player.getStackInHand(hand);
        if (net.unbeta.content.light.HeldLight.isIgniter(held)) {
            if (state.get(WATERLOGGED)) {
                // Nothing burns under water: the water has to go first (a sponge would do it).
                world.playSound(player, pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.4F, 1.6F);
                return ActionResult.success(world.isClient);
            }
            if (world instanceof ServerWorld sw) {
                if (held.isOf(Items.FLINT_AND_STEEL)) held.damage(1, player, p -> p.sendToolBreakStatus(hand));
                world.playSound(null, pos, SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.BLOCKS, 1.0F, 1.0F);
                revive(sw, pos, state, skull);
            }
            return ActionResult.success(world.isClient);
        }
        if (!world.isClient) player.openHandledScreen(skull);
        return ActionResult.success(world.isClient);
    }

    /** Only a creative player can break one: what's in it spills. */
    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && world.getBlockEntity(pos) instanceof BoneSerpentSkullBlockEntity skull) ItemScatterer.spawn(world, pos, skull);
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    /** The serpent comes back from its skull, with everything in it. */
    private static void revive(ServerWorld world, BlockPos pos, BlockState state, BoneSerpentSkullBlockEntity skull) {
        BoneSerpentEntity serpent = BoneSerpents.SERPENT.create(world);
        if (serpent == null) return;
        for (int i = 0; i < skull.size(); i++) {
            ItemStack s = skull.removeStack(i);
            if (!s.isEmpty()) serpent.stolen.add(s);
        }
        BlockState back = state.get(WATERLOGGED) ? Blocks.WATER.getDefaultState() : skull.onLava() ? Blocks.LAVA.getDefaultState() : Blocks.AIR.getDefaultState();
        world.setBlockState(pos, back, Block.NOTIFY_ALL);
        float yaw = state.get(HorizontalFacingBlock.FACING).asRotation();
        serpent.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, yaw, 0);
        world.spawnEntity(serpent);
        world.playSound(null, pos, SoundEvents.ENTITY_SKELETON_HORSE_AMBIENT, SoundCategory.HOSTILE, 1.5F, 0.5F);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 20, 0.3, 0.3, 0.3, 0.05);
        serpent.revive(world);
    }

    /** Leaves a dead serpent's skull where it fell: on top of lava, at the bottom of water, or on the ground. */
    static void leave(ServerWorld world, BoneSerpentEntity serpent, List<ItemStack> stolen) {
        BlockPos.Mutable p = serpent.getBlockPos().mutableCopy();
        FluidState here = world.getFluidState(p);
        boolean lava = here.isIn(FluidTags.LAVA), water = here.isIn(FluidTags.WATER);
        int guard = 64;
        if (lava) {
            while (guard-- > 0 && world.getFluidState(p.up()).isIn(FluidTags.LAVA)) p.move(Direction.UP);
            if (world.getBlockState(p.up()).isReplaceable()) p.move(Direction.UP);   // riding on top of it
        } else if (water) {
            while (guard-- > 0 && p.getY() > world.getBottomY() && world.getFluidState(p.down()).isIn(FluidTags.WATER)
                    && world.getBlockState(p.down()).isReplaceable()) p.move(Direction.DOWN);
        } else {
            while (guard-- > 0 && p.getY() > world.getBottomY() && world.getBlockState(p.down()).isReplaceable()) p.move(Direction.DOWN);
        }
        for (int up = 0; up < 4 && !(world.getBlockState(p).isReplaceable() || !world.getFluidState(p).isEmpty()); up++) p.move(Direction.UP);
        boolean wet = world.getFluidState(p).isIn(FluidTags.WATER);
        boolean onLava = world.getFluidState(p).isIn(FluidTags.LAVA);
        Direction facing = Direction.fromRotation(serpent.getYaw());
        BlockPos at = p.toImmutable();
        world.setBlockState(at, BoneSerpents.SKULL.getDefaultState().with(HorizontalFacingBlock.FACING, facing).with(WATERLOGGED, wet), Block.NOTIFY_ALL);
        if (world.getBlockEntity(at) instanceof BoneSerpentSkullBlockEntity skull) {
            skull.setOnLava(onLava);
            int slot = 0;
            for (ItemStack s : stolen) {
                if (slot < skull.size()) skull.setStack(slot++, s);
                else ItemScatterer.spawn(world, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, s);
            }
        }
        world.playSound(null, at, SoundEvents.ENTITY_SKELETON_HORSE_DEATH, SoundCategory.HOSTILE, 1.0F, 0.5F);
    }
}
