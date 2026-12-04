package net.unbeta.content.cube;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

/** Where a cube planet's world spawn goes: dry land near the middle of the top face. */
public final class CubeSpawn {

    private CubeSpawn() {}

    public static void fix(ServerWorld world) {
        CubeLayout layout = Cube.of(world);
        if (layout == null) return;
        BlockPos spawn = world.getSpawnPos();
        int limit = Math.max(4, layout.radius - 32);
        if (layout.inRegion(spawn.getX(), spawn.getZ()) && layout.faceIndexAt(spawn.getX()) == 0
                && Math.max(Math.abs(spawn.getX()), Math.abs(spawn.getZ())) <= limit && dry(world, spawn.getX(), spawn.getZ())) {
            return;
        }
        BlockPos best = null;
        // A square spiral out from the middle of the top face, 8 blocks a step.
        search:
        for (int ring = 0; ring * 8 <= limit; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int x = dx * 8, z = dz * 8;
                    if (dry(world, x, z)) {
                        best = new BlockPos(x, top(world, x, z), z);
                        break search;
                    }
                }
            }
        }
        if (best == null) best = new BlockPos(0, top(world, 0, 0), 0);
        world.setSpawnPos(best, 0.0F);
    }

    /** The first air above the ground of a column, generating its chunk if need be. */
    private static int top(ServerWorld world, int x, int z) {
        return world.getChunk(x >> 4, z >> 4).sampleHeightmap(Heightmap.Type.MOTION_BLOCKING, x & 15, z & 15) + 1;
    }

    private static boolean dry(ServerWorld world, int x, int z) {
        int y = top(world, x, z);
        BlockPos ground = new BlockPos(x, y - 1, z);
        return y > CubeLayout.SURFACE_Y - 1 && world.getFluidState(ground).isEmpty() && !world.getBlockState(ground).isAir();
    }
}
