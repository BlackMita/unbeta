package net.unbeta.content.cube;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ConnectingBlock;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.Property;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.EmptyBlockView;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns block states from the frame of one face into the frame of a neighbor face (ported from Cubism's
 * SeamStates), so that blocks next to a seam see the blocks across it. Two neighbor faces are turned 90 degrees
 * about their shared edge, and block states can only turn through their direction, axis and side properties; the
 * turn counts only when the turned state has the turned shape. A state that cannot turn (a floor torch that would
 * lie on a wall) stays as it is when it is a full block, and reads as air when it is not, so it does not hold up
 * or connect to the blocks across the seam.
 */
public final class CubeStates {

    private CubeStates() {}

    private static final int FACES = CubeLayout.FACES.length;
    @SuppressWarnings("unchecked")
    private static final Map<BlockState, BlockState>[] TURNED = new Map[FACES * FACES];
    private static volatile CubeLayout cachedFor;

    static {
        for (int i = 0; i < TURNED.length; i++) TURNED[i] = new ConcurrentHashMap<>();
    }

    public static BlockState turn(CubeLayout layout, BlockState state, int fromFace, int toFace) {
        if (fromFace == toFace) return state;
        if (cachedFor != layout) {
            // The turns depend only on the face order, but clear them for a new planet all the same.
            for (Map<BlockState, BlockState> m : TURNED) m.clear();
            cachedFor = layout;
        }
        return TURNED[fromFace * FACES + toFace].computeIfAbsent(state, s -> compute(layout, s, fromFace, toFace));
    }

    /** True when a state that is not air turns into the air stand-in. */
    public static boolean unturnable(CubeLayout layout, BlockState state, int fromFace, int toFace) {
        return !state.isAir() && turn(layout, state, fromFace, toFace).isAir();
    }

    private static BlockState compute(CubeLayout layout, BlockState state, int fromFace, int toFace) {
        int[] m = layout.motion(fromFace, toFace);
        BlockState turned = turnProperties(layout, state, fromFace, toFace);
        if (turned != null) {
            VoxelShape expected = rotate(shape(state), m);
            if (!VoxelShapes.matchesAnywhere(expected, shape(turned), BooleanBiFunction.NOT_SAME)) return turned;
        }
        return state.isFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN) ? state : Blocks.AIR.getDefaultState();
    }

    private static VoxelShape shape(BlockState state) {
        return state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
    }

    /** The shape turned by the rotation part of a motion, about the middle of the block. */
    private static VoxelShape rotate(VoxelShape shape, int[] m) {
        VoxelShape out = VoxelShapes.empty();
        for (Box b : shape.getBoundingBoxes()) {
            double[] lo = {b.minX - 0.5, b.minY - 0.5, b.minZ - 0.5};
            double[] hi = {b.maxX - 0.5, b.maxY - 0.5, b.maxZ - 0.5};
            double[] p = new double[3], q = new double[3];
            for (int i = 0; i < 3; i++) {
                double a = 0, c = 0;
                for (int j = 0; j < 3; j++) {
                    a += m[i * 3 + j] * lo[j];
                    c += m[i * 3 + j] * hi[j];
                }
                p[i] = Math.min(a, c) + 0.5;
                q[i] = Math.max(a, c) + 0.5;
            }
            out = VoxelShapes.union(out, VoxelShapes.cuboid(p[0], p[1], p[2], q[0], q[1], q[2]));
        }
        return out;
    }

    private static BlockState turnProperties(CubeLayout layout, BlockState state, int from, int to) {
        BlockState out = state;
        for (Property<?> property : state.getProperties()) {
            Object value = state.get(property);
            Object turned;
            if (value instanceof Direction direction) {
                turned = layout.turnDirection(from, to, direction);
            } else if (value instanceof Direction.Axis axis) {
                turned = layout.turnDirection(from, to, Direction.from(axis, Direction.AxisDirection.POSITIVE)).getAxis();
            } else {
                continue;
            }
            if (!property.getValues().contains(turned)) return null;
            out = with(out, property, turned);
        }
        // Side flags, as on vines and mushroom blocks, move with their sides. A set flag with no side to move to
        // cannot turn.
        BlockState sides = out;
        for (BooleanProperty property : ConnectingBlock.FACING_PROPERTIES.values()) {
            if (state.contains(property)) sides = sides.with(property, false);
        }
        for (Map.Entry<Direction, BooleanProperty> side : ConnectingBlock.FACING_PROPERTIES.entrySet()) {
            if (!state.contains(side.getValue()) || !state.get(side.getValue())) continue;
            BooleanProperty target = ConnectingBlock.FACING_PROPERTIES.get(layout.turnDirection(from, to, side.getKey()));
            if (!state.contains(target)) return null;
            sides = sides.with(target, true);
        }
        return sides;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState with(BlockState state, Property property, Object value) {
        return state.with(property, (Comparable) value);
    }
}
