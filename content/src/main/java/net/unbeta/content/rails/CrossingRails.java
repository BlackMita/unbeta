package net.unbeta.content.rails;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PoweredRailBlock;
import net.minecraft.block.RailPlacementHelper;
import net.minecraft.block.enums.RailShape;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Rail crossings: a four-way, plus-shaped rail. There is no crossing to craft or carry: a rail (or powered rail)
 * becomes one by itself when it has a rail on all four sides, just as a rail turns into a curve, and turns back
 * into a plain rail when one of the four is taken away. Mined, it gives the rail it was made from.
 *
 * <p>A cart goes straight over a crossing, along whichever way it is already going. A powered crossing passes
 * power along both of its lines, as a powered rail does along its one, and boosts carts on either.
 */
public final class CrossingRails {

    private CrossingRails() {}

    public static Block CROSSING;
    public static Block POWERED_CROSSING;

    public static void register() {
        CROSSING = Registry.register(Registries.BLOCK, new Identifier("unbeta-content", "rail_crossing"),
                new RailCrossingBlock(AbstractBlock.Settings.copy(Blocks.RAIL).dropsLike(Blocks.RAIL)));
        POWERED_CROSSING = Registry.register(Registries.BLOCK, new Identifier("unbeta-content", "powered_rail_crossing"),
                new PoweredRailCrossingBlock(AbstractBlock.Settings.copy(Blocks.POWERED_RAIL).dropsLike(Blocks.POWERED_RAIL)));
    }

    public static boolean isCrossing(BlockState state) {
        return CROSSING != null && (state.isOf(CROSSING) || state.isOf(POWERED_CROSSING));
    }

    public static boolean isPoweredRail(BlockState state) {
        return state.isOf(Blocks.POWERED_RAIL) || (POWERED_CROSSING != null && state.isOf(POWERED_CROSSING));
    }

    /** The line of a crossing a cart is on: the way it is going (east-west when it is still). */
    public static RailShape axisFor(Vec3d velocity) {
        return Math.abs(velocity.z) > Math.abs(velocity.x) ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST;
    }

    // ---- Becoming a crossing, and back ----

    /** A rail or powered rail with a rail on all four sides becomes a crossing. */
    public static void check(World world, BlockPos pos) {
        if (world.isClient) return;
        BlockState state = world.getBlockState(pos);
        boolean plain = state.isOf(Blocks.RAIL), powered = state.isOf(Blocks.POWERED_RAIL);
        if (!plain && !powered) return;
        RailShape shape = state.get(((AbstractRailBlock) state.getBlock()).getShapeProperty());
        if (shape.isAscending() || !surrounded(world, pos, true)) return;
        BlockState crossing = (plain ? CROSSING : POWERED_CROSSING).getDefaultState()
                .with(AbstractRailBlock.WATERLOGGED, state.get(AbstractRailBlock.WATERLOGGED));
        if (powered) crossing = crossing.with(PoweredRailBlock.POWERED, state.get(PoweredRailBlock.POWERED));
        world.setBlockState(pos, crossing, Block.NOTIFY_ALL);
        // The four rails around now lead onto it (those that led nowhere else).
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos n = pos.offset(d);
            BlockState ns = world.getBlockState(n);
            if (!AbstractRailBlock.isRail(ns) || isCrossing(ns)) continue;
            AbstractRailBlock rail = (AbstractRailBlock) ns.getBlock();
            RailShape axis = d.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
            new RailPlacementHelper(world, n, ns).updateBlockState(world.isReceivingRedstonePower(n), true, axis);
            if (rail.cannotMakeCurves()) world.updateNeighbor(world.getBlockState(n), n, rail, n, false);
        }
        if (powered) world.updateNeighbor(world.getBlockState(pos), pos, POWERED_CROSSING, pos, false);
    }

    /** A crossing without a rail on all four sides turns back into the rail it was made from. */
    static boolean revertIfBroken(BlockState state, World world, BlockPos pos) {
        if (surrounded(world, pos, false)) return false;
        boolean powered = state.isOf(POWERED_CROSSING);
        RailShape keep = RailShape.EAST_WEST;
        if (!AbstractRailBlock.isRail(world, pos.east()) && !AbstractRailBlock.isRail(world, pos.west())) keep = RailShape.NORTH_SOUTH;
        BlockState rail = (powered ? Blocks.POWERED_RAIL : Blocks.RAIL).getDefaultState()
                .with(AbstractRailBlock.WATERLOGGED, state.get(AbstractRailBlock.WATERLOGGED));
        rail = powered ? rail.with(PoweredRailBlock.SHAPE, keep) : rail.with(net.minecraft.block.RailBlock.SHAPE, keep);
        // A different block: the game shapes it (onBlockAdded), as when it is placed.
        world.setBlockState(pos, rail, Block.NOTIFY_ALL);
        return true;
    }

    /**
     * True when there is a rail on all four sides, at the same height, each of which leads onto this place or leads
     * nowhere else (so the middle of three side-by-side tracks never becomes a crossing). With {@code strict}
     * false, any rail on each side will do (a crossing already made keeps its rails).
     */
    private static boolean surrounded(World world, BlockPos pos, boolean strict) {
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos n = pos.offset(d);
            BlockState ns = world.getBlockState(n);
            if (!AbstractRailBlock.isRail(ns)) return false;
            if (!strict || isCrossing(ns)) continue;
            RailShape s = ns.get(((AbstractRailBlock) ns.getBlock()).getShapeProperty());
            if (leadsTo(s, d.getOpposite())) continue;
            if (linked(world, n, s)) return false;
        }
        return true;
    }

    /** True when a rail of this shape leads out of its block toward a side. */
    private static boolean leadsTo(RailShape s, Direction side) {
        return switch (side) {
            case NORTH -> s == RailShape.NORTH_SOUTH || s == RailShape.ASCENDING_NORTH || s == RailShape.ASCENDING_SOUTH || s == RailShape.NORTH_EAST || s == RailShape.NORTH_WEST;
            case SOUTH -> s == RailShape.NORTH_SOUTH || s == RailShape.ASCENDING_NORTH || s == RailShape.ASCENDING_SOUTH || s == RailShape.SOUTH_EAST || s == RailShape.SOUTH_WEST;
            case EAST -> s == RailShape.EAST_WEST || s == RailShape.ASCENDING_EAST || s == RailShape.ASCENDING_WEST || s == RailShape.NORTH_EAST || s == RailShape.SOUTH_EAST;
            case WEST -> s == RailShape.EAST_WEST || s == RailShape.ASCENDING_EAST || s == RailShape.ASCENDING_WEST || s == RailShape.NORTH_WEST || s == RailShape.SOUTH_WEST;
            default -> false;
        };
    }

    /** True when a rail leads onto another rail on either of its ends. */
    private static boolean linked(World world, BlockPos pos, RailShape s) {
        for (Direction d : Direction.Type.HORIZONTAL) {
            if (!leadsTo(s, d)) continue;
            BlockPos n = pos.offset(d);
            if (AbstractRailBlock.isRail(world, n) || AbstractRailBlock.isRail(world, n.up()) || AbstractRailBlock.isRail(world, n.down())) return true;
        }
        return false;
    }
}
