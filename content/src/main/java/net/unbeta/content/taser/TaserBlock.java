package net.unbeta.content.taser;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A taser set down as a torch is: upright on a floor, or leaning out from a wall. (Its workings: TaserBlockEntity.) */
public class TaserBlock extends Block implements BlockEntityProvider {

    /** Which way it stands out from what holds it: up, or a side. */
    public static final DirectionProperty FACING = DirectionProperty.of("facing", d -> d != Direction.DOWN);
    /** Its line is on. */
    public static final BooleanProperty POWERED = net.minecraft.state.property.Properties.POWERED;

    public static Block BLOCK;
    public static BlockEntityType<TaserBlockEntity> ENTITY;

    private static final VoxelShape FLOOR = createCuboidShape(6, 0, 6, 10, 11, 10);
    private static final VoxelShape NORTH = createCuboidShape(5.5, 3, 11, 10.5, 14, 16), SOUTH = createCuboidShape(5.5, 3, 0, 10.5, 14, 5),
            WEST = createCuboidShape(11, 3, 5.5, 16, 14, 10.5), EAST = createCuboidShape(0, 3, 5.5, 5, 14, 10.5);

    TaserBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.getDefaultState().with(FACING, Direction.UP).with(POWERED, false));
    }

    static void register() {
        Identifier id = new Identifier("unbeta", "taser");
        BLOCK = Registry.register(Registries.BLOCK, id, new TaserBlock(AbstractBlock.Settings.create().noCollision().breakInstantly()
                .sounds(BlockSoundGroup.COPPER).pistonBehavior(PistonBehavior.DESTROY)));
        ENTITY = Registry.register(Registries.BLOCK_ENTITY_TYPE, id, FabricBlockEntityTypeBuilder.create(TaserBlockEntity::new, BLOCK).build());
    }

    /** What holds it up. */
    public static BlockPos base(BlockPos pos, BlockState state) {
        return pos.offset(state.get(FACING).getOpposite());
    }

    /** Between its prongs: where its line starts. */
    public static Vec3d tip(BlockPos pos, BlockState state) {
        Direction d = state.contains(FACING) ? state.get(FACING) : Direction.UP;
        if (d == Direction.UP) return new Vec3d(pos.getX() + 0.5, pos.getY() + 0.66, pos.getZ() + 0.5);
        return new Vec3d(pos.getX() + 0.5 - d.getOffsetX() * 0.25, pos.getY() + 0.83, pos.getZ() + 0.5 - d.getOffsetZ() * 0.25);
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return switch (state.get(FACING)) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> FLOOR;
        };
    }

    @Override
    public boolean canPlaceAt(BlockState state, WorldView world, BlockPos pos) {
        Direction d = state.get(FACING);
        if (d == Direction.UP) return sideCoversSmallSquare(world, pos.down(), Direction.UP);
        BlockPos on = pos.offset(d.getOpposite());
        return world.getBlockState(on).isSideSolidFullSquare(world, on, d);
    }

    /** As a torch: on whatever of the floor and walls you look at most. Never a ceiling. */
    @Override
    public @Nullable BlockState getPlacementState(ItemPlacementContext context) {
        for (Direction d : context.getPlacementDirections()) {
            if (d == Direction.UP) continue;
            BlockState state = this.getDefaultState().with(FACING, d.getOpposite());
            if (state.canPlaceAt(context.getWorld(), context.getBlockPos())) return state;
        }
        return null;
    }

    @Override
    public BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighbor, WorldAccess world, BlockPos pos, BlockPos from) {
        return direction == state.get(FACING).getOpposite() && !state.canPlaceAt(world, pos) ? Blocks.AIR.getDefaultState()
                : super.getStateForNeighborUpdate(state, direction, neighbor, world, pos, from);
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (world.getBlockEntity(pos) instanceof TaserBlockEntity taser) {
            taser.set(stack);
            if (!world.isClient && placer instanceof PlayerEntity p) taser.take(Taser.handOver(p, stack));
        }
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!(world.getBlockEntity(pos) instanceof TaserBlockEntity taser)) return ActionResult.PASS;
        ItemStack held = player.getStackInHand(hand);
        if (held.isOf(Items.REDSTONE)) {
            if (!world.isClient && taser.recharge(player) && !player.getAbilities().creativeMode) held.decrement(1);
            return ActionResult.success(world.isClient);
        }
        // Dust in the other hand: that one's turn comes next.
        if (hand == Hand.MAIN_HAND && player.getOffHandStack().isOf(Items.REDSTONE)) return ActionResult.PASS;
        if (!world.isClient) taser.toggle(player);
        return ActionResult.success(world.isClient);
    }

    @Override
    public List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        return List.of(builder.getOptional(LootContextParameters.BLOCK_ENTITY) instanceof TaserBlockEntity taser ? taser.stack().copy() : new ItemStack(Taser.TASER));
    }

    @Override
    public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
        return new ItemStack(Taser.TASER);
    }

    @Override
    public boolean canPathfindThrough(BlockState state, BlockView world, BlockPos pos, NavigationType type) {
        return true;
    }

    @Override
    public BlockState rotate(BlockState state, BlockRotation rotation) {
        return state.get(FACING).getAxis().isVertical() ? state : state.with(FACING, rotation.rotate(state.get(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, BlockMirror mirror) {
        return state.get(FACING).getAxis().isVertical() ? state : state.rotate(mirror.getRotation(state.get(FACING)));
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new TaserBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        return world.isClient || type != ENTITY ? null : (BlockEntityTicker<T>) (BlockEntityTicker<TaserBlockEntity>) TaserBlockEntity::tick;
    }
}
