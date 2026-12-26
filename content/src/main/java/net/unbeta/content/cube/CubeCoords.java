package net.unbeta.content.cube;

import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * How a place is written for players, everywhere in Unbeta: "120, 40, -33", or on a cube planet the face first and then
 * the numbers they'd read standing there ("West Face 120, 40, -33"). A cube's own storage positions are never shown.
 */
public final class CubeCoords {

    private CubeCoords() {}

    public static MutableText text(World world, BlockPos pos) {
        return text(world, pos.getX(), String.valueOf(pos.getY()), pos.getZ());
    }

    /** As {@link #text(World, BlockPos)}, with the height written as given (such as "~" for one not known). */
    public static MutableText text(World world, int x, String y, int z) {
        CubeLayout layout = Cube.of(world);
        int[] c = layout == null ? null : layout.faceCoords(x, 0, z);
        if (c == null) return Text.literal(x + ", " + y + ", " + z);
        return Text.translatable("unbeta.cube.face." + CubeLayout.FACE_KEYS[c[0]]).append(" " + c[1] + ", " + y + ", " + c[3]);
    }

    /** "Key is at " and the place. */
    public static MutableText line(String before, World world, BlockPos pos) {
        return Text.literal(before).append(text(world, pos));
    }
}
