package net.unbeta.content.haunted;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.BedPart;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * When Stalkers come for someone. About every four minutes that a village has visitors, one sprints at a player near it.
 * And once anyone has been there over a minute, then each time a player comes to the edge to leave, one time in three a
 * Stalker is suddenly right in front of them, already sprinting.
 */
public final class StalkerAmbush {

    private StalkerAmbush() {}

    /** A minute and six seconds. */
    private static final int STAYED = 66 * 20;
    private static final int ODDS = Integer.getInteger("unbeta.stalker.ambush", 3);
    private static final int HUNT_EVERY = Integer.getInteger("unbeta.stalker.hunt", 240);
    /** Reaching this close to the edge is coming to it; having been this far in is having come from inside. */
    private static final double AT_EDGE = 7, INSIDE = 10;

    /** One village's visitors: since when there has been anyone, the last time there was, and when the next hunt is due. */
    private static final class Stay {
        long since, last, hunt;
    }

    private static final Map<Long, Stay> STAYS = new HashMap<>();

    /** One player's comings to the edge. */
    static final class Watch {
        private boolean armed, coming;
        private double depth;
        private Vec3d at;
    }

    static void register() {
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> STAYS.clear());
        // A bed with a Stalker in it: pull it out, and it is gone.
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            BlockPos pos = hit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!(state.getBlock() instanceof BedBlock) || player.isSpectator()) return ActionResult.PASS;
            if (state.get(BedBlock.PART) != BedPart.HEAD) pos = pos.offset(state.get(BedBlock.FACING));
            StalkerEntity in = StalkerSpawns.inBed(world, pos);
            if (in == null) return ActionResult.PASS;
            if (!world.isClient) in.vanish();
            return ActionResult.SUCCESS;
        });
    }

    /** Someone is in this village (told twice a second). */
    static void present(ServerWorld world, ChunkPos village) {
        long now = world.getTime();
        Stay s = STAYS.computeIfAbsent(village.toLong(), k -> new Stay());
        if (s.last == 0 || now - s.last > 60 || now < s.last) {
            // The first in after it stood empty.
            s.since = now;
            s.hunt = now + next(world) * 3 / 4;
        }
        s.last = now;
    }

    private static long next(World world) {
        return 20L * HUNT_EVERY / 2 + world.random.nextInt(20 * HUNT_EVERY + 1);
    }

    static boolean huntDue(World world, ChunkPos village) {
        Stay s = STAYS.get(village.toLong());
        return s != null && world.getTime() - s.last <= 60 && world.getTime() >= s.hunt;
    }

    static void hunted(World world, ChunkPos village) {
        Stay s = STAYS.get(village.toLong());
        if (s != null) s.hunt = world.getTime() + next(world);
    }

    // ------------------------------------------------------------------ at the edge

    static void watch(ServerWorld world, ServerPlayerEntity p, StructureStart village, HauntedArea area, Watch w) {
        if (village == null || area == null) return;
        double depth = area.depth(p.getX(), p.getZ());
        Vec3d at = p.getPos(), moved = w.at == null ? Vec3d.ZERO : at.subtract(w.at);
        boolean outward = w.at != null && depth < w.depth - 0.02;
        w.at = at;
        w.depth = depth;
        if (depth > INSIDE) {
            w.armed = true;
            w.coming = false;
        }
        if (depth > AT_EDGE || depth <= 0 || !outward || !StalkerGrip.canGrab(p) || StalkerGrip.held(p)) return;
        if (w.armed) {
            Stay s = STAYS.get(village.getPos().toLong());
            w.armed = false;
            w.coming = s != null && world.getTime() - s.since >= STAYED && world.random.nextInt(ODDS) == 0;
        }
        if (w.coming && appear(world, p, village, area, moved)) w.coming = false;
    }

    /** One right in front of them, 2 to 4 blocks off, already running at them. False: no room for it here. */
    private static boolean appear(ServerWorld world, ServerPlayerEntity p, StructureStart village, HauntedArea area, Vec3d moved) {
        double way = moved.horizontalLengthSquared() > 0.001 ? Math.atan2(moved.z, moved.x) : Math.toRadians(p.getYaw() + 90);
        for (double turn : new double[] {0, 0.3, -0.3, 0.6, -0.6}) {
            for (double far : new double[] {3.2, 2.6, 3.8, 2.1}) {
                double x = p.getX() + Math.cos(way + turn) * far, z = p.getZ() + Math.sin(way + turn) * far;
                if (area.outside(x, z) > 0) continue;
                for (int dy : new int[] {0, 1, -1, 2, -2}) {
                    BlockPos spot = BlockPos.ofFloored(x, p.getY() + 0.2 + dy, z);
                    if (!StalkerSpawns.stands(world, spot)) continue;
                    Vec3d feet = Vec3d.ofBottomCenter(spot);
                    if (world.raycast(new RaycastContext(p.getEyePos(), feet.add(0, 1.5, 0), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p)).getType() != HitResult.Type.MISS) continue;
                    // Never more than there may be: one of them, wherever it was, is here instead.
                    List<StalkerEntity> all = StalkerSpawns.in(world, area);
                    if (all.size() >= StalkerSpawns.MOST) {
                        all.removeIf(s -> StalkerGrip.heldBy(s) != null);
                        if (all.isEmpty()) return false;
                        all.sort(java.util.Comparator.comparingDouble(s -> -s.squaredDistanceTo(p)));
                        all.get(0).discard();
                    }
                    StalkerEntity s = StalkerSpawns.put(world, village, feet, (float) MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(p.getZ() - feet.z, p.getX() - feet.x)) - 90));
                    if (s != null) s.goFor(p);
                    return true;
                }
            }
        }
        return false;
    }
}
