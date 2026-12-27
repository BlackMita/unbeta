package net.unbeta.content.haunted;

import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.PoolStructurePiece;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Stalkers appear while a player is in a Haunted Village: two at most, near the player but where nobody can see it
 * happen, most often inside one of the houses.
 */
public final class StalkerSpawns {

    private StalkerSpawns() {}

    static final int MOST = 2;
    /** One chance in this many, twice a second. */
    private static final int ODDS = Integer.getInteger("unbeta.stalker.odds", 24);
    private static final double NEAREST = 7, FARTHEST = 36;

    /** By village (its start chunk): when the next one may come, after one was struck and vanished. */
    private static final Map<Long, Long> QUIET = new HashMap<>();

    static void tick(ServerWorld world, ServerPlayerEntity player, StructureStart start, HauntedArea area) {
        if (world.random.nextInt(ODDS) != 0) return;
        Long quiet = QUIET.get(start.getPos().toLong());
        if (quiet != null && world.getTime() < quiet && quiet - world.getTime() < 20 * 300) return;
        if (count(world, area) >= MOST) return;
        for (int i = 0; i < 24; i++) {
            BlockPos at = world.random.nextInt(5) != 0 ? inHouse(world, start, world.random, player.getBlockPos(), (int) FARTHEST) : outside(world, area, player);
            if (at == null) continue;
            double d = Math.sqrt(player.squaredDistanceTo(Vec3d.ofBottomCenter(at)));
            if (d < NEAREST || d > FARTHEST || seen(world, at)) continue;
            StalkerEntity stalker = StalkerEntity.TYPE.create(world);
            if (stalker == null) return;
            stalker.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, world.random.nextFloat() * 360, 0);
            stalker.setHeadYaw(stalker.getYaw());
            stalker.setBodyYaw(stalker.getYaw());
            stalker.home(start);
            world.spawnEntity(stalker);
            return;
        }
    }

    static int count(ServerWorld world, HauntedArea a) {
        return world.getEntitiesByType(StalkerEntity.TYPE, new Box(a.minX() - 48, a.minY() - 32, a.minZ() - 48, a.maxX() + 48, a.maxY() + 32, a.maxZ() + 48), Entity::isAlive).size();
    }

    /** One was struck: none for a minute or two. */
    static void struck(World world, ChunkPos village) {
        QUIET.put(village.toLong(), world.getTime() + 20 * (45 + world.random.nextInt(60)));
    }

    /** Anyone there could see one standing here. */
    private static boolean seen(ServerWorld world, BlockPos at) {
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isSpectator() || p.squaredDistanceTo(Vec3d.ofBottomCenter(at)) > 96 * 96) continue;
            for (double h : new double[] {0.2, 1.0, 1.7}) {
                Vec3d to = new Vec3d(at.getX() + 0.5, at.getY() + h, at.getZ() + 0.5);
                if (world.raycast(new RaycastContext(p.getEyePos(), to, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS) return true;
            }
        }
        return false;
    }

    /** The buildings with an inside. */
    static List<BlockBox> houses(StructureStart start) {
        List<BlockBox> out = new ArrayList<>();
        for (StructurePiece p : start.getChildren()) {
            if (!(p instanceof PoolStructurePiece pool)) continue;
            String name = pool.getPoolElement().toString();
            if (name.contains("/houses/") && !name.contains("farm") && !name.contains("pen") && !name.contains("meeting_point")) out.add(p.getBoundingBox());
        }
        return out;
    }

    /** A spot to stand under the roof of one of the houses no farther than this from a place; or null. */
    static BlockPos inHouse(ServerWorld world, StructureStart start, Random random, BlockPos near, int within) {
        List<BlockBox> houses = houses(start);
        houses.removeIf(b -> !b.getCenter().isWithinDistance(near, within));
        if (houses.isEmpty()) return null;
        BlockBox b = houses.get(random.nextInt(houses.size()));
        for (int i = 0; i < 12; i++) {
            BlockPos at = new BlockPos(b.getMinX() + 1 + random.nextInt(Math.max(1, b.getBlockCountX() - 2)), b.getMinY() + 1 + random.nextInt(4),
                    b.getMinZ() + 1 + random.nextInt(Math.max(1, b.getBlockCountZ() - 2)));
            if (stands(world, at) && !world.isSkyVisible(at)) return at;
        }
        return null;
    }

    private static BlockPos outside(ServerWorld world, HauntedArea area, ServerPlayerEntity player) {
        double a = world.random.nextDouble() * Math.PI * 2, d = NEAREST + world.random.nextDouble() * (FARTHEST - NEAREST);
        return ground(world, area, (int) Math.floor(player.getX() + Math.cos(a) * d), (int) Math.floor(player.getZ() + Math.sin(a) * d));
    }

    /** The ground of the village at a column, to stand on; or null. */
    static BlockPos ground(ServerWorld world, HauntedArea area, int x, int z) {
        if (area.outside(x + 0.5, z + 0.5) > 0 || !world.isChunkLoaded(x >> 4, z >> 4)) return null;
        BlockPos at = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        return stands(world, at) ? at : null;
    }

    /** Solid under it, and room for a body. */
    static boolean stands(ServerWorld world, BlockPos at) {
        if (!world.isChunkLoaded(at.getX() >> 4, at.getZ() >> 4)) return false;
        if (world.getBlockState(at.down()).getCollisionShape(world, at.down()).getMax(net.minecraft.util.math.Direction.Axis.Y) < 0.9) return false;
        for (int k = 0; k < 2; k++) {
            BlockPos p = at.up(k);
            if (!world.getBlockState(p).getCollisionShape(world, p).isEmpty() || !world.getFluidState(p).isEmpty()) return false;
        }
        return true;
    }
}
