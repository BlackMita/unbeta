package net.unbeta.content.cube;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.jetbrains.annotations.Nullable;

/**
 * Reads and writes across a seam. Outside its wedge, a face region holds only empty air; in the cube that space is
 * part of another face. A block read there is the block of the face that owns the position, turned into this
 * face's frame (when that face's chunk is loaded); a block set there goes to that face. So water, sand, collisions
 * and block logic near an edge see the ground across it.
 */
public final class CubeSeams {

    private CubeSeams() {}

    /** The owner position of a position outside its wedge whose owner chunk is loaded, else null. */
    public static @Nullable BlockPos owner(World world, CubeLayout layout, BlockPos pos) {
        if (!layout.inRegion(pos.getX(), pos.getZ())) return null;
        int face = layout.faceIndexAt(pos.getX());
        if (layout.pastWedge(face, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 0.0) return null;
        int[] o = new int[3];
        layout.ownerStorage(pos.getX(), pos.getY(), pos.getZ(), o);
        if (o[0] == pos.getX() && o[1] == pos.getY() && o[2] == pos.getZ()) return null;
        if (o[1] < world.getBottomY() || o[1] >= world.getTopY()) return null;
        return new BlockPos(o[0], o[1], o[2]);
    }

    public static @Nullable WorldChunk loadedChunk(World world, BlockPos pos) {
        if (world instanceof net.minecraft.server.world.ServerWorld server && Thread.currentThread() != server.getServer().getThread()) {
            return world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        }
        return LoadedChunks.get(world, pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** The turned block across a seam, or null when the position is inside its wedge or the owner is not loaded. */
    public static @Nullable BlockState across(World world, BlockPos pos) {
        CubeLayout layout = Cube.of(world);
        if (layout == null) return null;
        BlockPos owner = owner(world, layout, pos);
        if (owner == null) return null;
        WorldChunk chunk = loadedChunk(world, owner);
        if (chunk == null) return null;
        return CubeStates.turn(layout, chunk.getBlockState(owner), layout.faceIndexAt(owner.getX()), layout.faceIndexAt(pos.getX()));
    }
}
