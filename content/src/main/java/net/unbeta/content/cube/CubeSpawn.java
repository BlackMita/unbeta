package net.unbeta.content.cube;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Where a cube planet's world spawn goes: dry land near the middle of the face chosen in Customize Planet (the Top one, unless changed). */
public final class CubeSpawn {

    private CubeSpawn() {}

    /** The start face's number that means "any". */
    public static final int RANDOM = CubeLayout.FACES.length;
    /** How far from a face's middle to look, at first: for land clear of strongholds, and before giving up on a random face for another. */
    private static final int NEAR = 192;
    /** Blocks to keep between the start and a stronghold that stands on the ground. */
    private static final int CLEAR = 176;
    /** From here up it's a Skyhold or an Icehold. */
    private static final int SKY = 185;
    private static final List<CubeHolds.Kind> ON_THE_GROUND = List.of(CubeHolds.Kind.BURNHOLD, CubeHolds.Kind.DARKHOLD, CubeHolds.Kind.HAUNTED);

    /** Puts a new world's spawn where it belongs; true if that moved it. */
    public static boolean fix(ServerWorld world) {
        CubeLayout layout = Cube.of(world);
        if (layout == null) return false;
        int limit = Math.max(4, layout.radius - 32), near = Math.min(limit, NEAR);
        int start = world.getGameRules().getInt(Cube.START_RULE);
        BlockPos best = null;
        int face = start;
        if (start == 0) {
            BlockPos spawn = world.getSpawnPos();
            if (layout.inRegion(spawn.getX(), spawn.getZ()) && layout.faceIndexAt(spawn.getX()) == 0
                    && Math.max(Math.abs(spawn.getX()), Math.abs(spawn.getZ())) <= limit && dry(world, spawn.getX(), spawn.getZ())) {
                return false;
            }
        } else if (start >= RANDOM) {
            // Any face, each as likely; the next one if there's no land near the middle of that one.
            List<Integer> faces = new ArrayList<>();
            for (int f = 0; f < RANDOM; f++) faces.add(f);
            Collections.shuffle(faces, new Random(world.getSeed() * 0x9E3779B97F4A7C15L + 0x57A27L));
            face = faces.get(0);
            for (int f : faces) {
                best = land(world, layout, f, near, true);
                if (best != null) break;
            }
        } else {
            best = land(world, layout, face, near, true);
        }
        if (best == null) best = land(world, layout, face, limit, false);
        if (best == null) best = new BlockPos(layout.offsetX(face), top(world, layout.offsetX(face), 0), 0);
        world.setSpawnPos(best, 0.0F);
        return true;
    }

    /** The dry land nearest the middle of a face: a square spiral out from there, 8 blocks a step. */
    private static @Nullable BlockPos land(ServerWorld world, CubeLayout layout, int face, int limit, boolean clear) {
        int mx = layout.offsetX(face);
        for (int ring = 0; ring * 8 <= limit; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int x = mx + dx * 8, z = dz * 8;
                    if (clear && byStronghold(world, layout, x, z)) continue;
                    if (dry(world, x, z)) return new BlockPos(x, top(world, x, z), z);
                }
            }
        }
        return null;
    }

    private static boolean byStronghold(ServerWorld world, CubeLayout layout, int x, int z) {
        HoldPlan.Place p = HoldPlan.nearest(world, ON_THE_GROUND, x, z, CLEAR >> 4);
        return p != null && layout.surfaceDistance(x, z, p.pos().getCenterX(), p.pos().getCenterZ()) < CLEAR;
    }

    /** The first air above the ground of a column, generating its chunk if need be. */
    private static int top(ServerWorld world, int x, int z) {
        return world.getChunk(x >> 4, z >> 4).sampleHeightmap(Heightmap.Type.MOTION_BLOCKING, x & 15, z & 15) + 1;
    }

    /** Dry ground, and not the top of an island in the sky. */
    private static boolean dry(ServerWorld world, int x, int z) {
        int y = top(world, x, z);
        BlockPos ground = new BlockPos(x, y - 1, z);
        return y > CubeLayout.SURFACE_Y - 1 && y < SKY && world.getFluidState(ground).isEmpty() && !world.getBlockState(ground).isAir();
    }
}
