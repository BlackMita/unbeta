package net.unbeta.content.cube;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * How mobs see the ground when they plan where to go: past the edge of their face, the next face laid out flat
 * (CubeLayout.unfold), as if the cube were opened out like a box. So they pick spots and plan walks over an edge as
 * over any ground.
 */
public final class CubePathing {

    private CubePathing() {}

    /**
     * The block a mob planning on its face means by {@code pos}: where it really is, when that is past an edge and
     * loaded; null otherwise.
     */
    public static @Nullable BlockPos real(World world, BlockPos pos) {
        CubeLayout layout = Cube.of(world);
        if (layout == null) return null;
        int g = layout.unfoldedFace(pos.getX(), pos.getY(), pos.getZ());
        if (g < 0) return null;
        int f = layout.faceIndexAt(pos.getX());
        BlockPos real = BlockPos.ofFloored(layout.unfold(f, g, new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)));
        // Only ground already loaded: looking at more would make the game stop and load it.
        return LoadedChunks.isLoaded(world, real.getX() >> 4, real.getZ() >> 4) ? real : null;
    }

    public static BlockPos realOrSame(World world, BlockPos pos) {
        BlockPos real = real(world, pos);
        if (real != null) return real;
        // Past an edge where the ground is not loaded: read as empty space above the world (never loaded, so the
        // game does not stop to load it), so the spot is simply not chosen.
        CubeLayout layout = Cube.of(world);
        if (layout != null && layout.unfoldedFace(pos.getX(), pos.getY(), pos.getZ()) >= 0) {
            return new BlockPos(pos.getX(), world.getTopY() + 16, pos.getZ());
        }
        return pos;
    }
}
