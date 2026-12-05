package net.unbeta.content.cube;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.unbeta.content.mixin.CubeChunkStorageAccess;
import org.apache.commons.lang3.mutable.MutableObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The server side of a cube planet's edges:
 * <ul>
 *   <li>A player near an edge also gets the chunks of the faces across it (they are stored far away, in their own
 *       regions), so blocks across the edge can be stood on and seen.</li>
 *   <li>Every entity that passes 1 block over the diagonal of its face moves onto the next face: its position and
 *       speed turn with the cube, and its look turns with its feet, so it carries on along the new face.</li>
 * </ul>
 */
public final class CubeServer {

    private CubeServer() {}

    /** Blocks past the diagonal at which an entity moves onto the next face. */
    public static final double CROSSING_MARGIN = 1.0;

    /** How many chunks across an edge a player gets. */
    public static final int EXTRA_REACH = 4;

    public static final ChunkTicketType<ChunkPos> SEAM_TICKET = ChunkTicketType.create("unbeta_seam", Comparator.comparingLong(ChunkPos::toLong));

    /** The extra chunks each player has, and who has each extra chunk. */
    private static final Map<UUID, LongSet> EXTRA = new HashMap<>();
    private static final Map<UUID, Long> LAST_SECTION = new HashMap<>();
    private static final Long2ObjectOpenHashMap<Set<ServerPlayerEntity>> WATCHERS = new Long2ObjectOpenHashMap<>();

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(CubeServer::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player));
    }

    /** Players that watch a chunk only because it lies across an edge from them. */
    public static List<ServerPlayerEntity> extraWatchers(ChunkPos pos) {
        Set<ServerPlayerEntity> set = WATCHERS.get(pos.toLong());
        return set == null ? List.of() : new ArrayList<>(set);
    }

    public static boolean isExtra(ServerPlayerEntity player, ChunkPos pos) {
        LongSet set = EXTRA.get(player.getUuid());
        return set != null && set.contains(pos.toLong());
    }

    private static void tick(ServerWorld world) {
        if (world.getRegistryKey() != World.OVERWORLD) {
            // A player who left the overworld keeps no extra chunks there.
            for (ServerPlayerEntity p : world.getPlayers()) if (EXTRA.containsKey(p.getUuid())) forget(p);
            return;
        }
        CubeLayout layout = Cube.of(world);
        if (layout == null) return;
        List<Entity> crossing = new ArrayList<>();
        for (Entity e : world.iterateEntities()) {
            if (e.hasVehicle() || e.isRemoved()) continue;
            crossing.add(e);
        }
        for (Entity e : crossing) cross(world, layout, e);
        for (ServerPlayerEntity p : world.getPlayers()) updateExtra(world, layout, p);
    }

    // ------------------------------------------------------------------ crossing an edge

    private static void cross(ServerWorld world, CubeLayout layout, Entity e) {
        Vec3d pos = e.getPos();
        int from = layout.faceIndexAt(MathHelper.floor(pos.x));
        if (!layout.inRegion(MathHelper.floor(pos.x), MathHelper.floor(pos.z))) return;
        // The middle of the entity decides, as a block test would for a block there.
        Vec3d mid = pos.add(0, e.getHeight() / 2.0, 0);
        int to = layout.crossingFace(mid.x, mid.y, mid.z, CROSSING_MARGIN);
        if (to < 0) {
            keepInRegion(layout, e, from);
            return;
        }
        if (e.hasPassengers()) e.removeAllPassengers();
        Vec3d newPos = layout.movePosition(from, to, pos);
        Vec3d newVel = layout.turnVector(from, to, e.getVelocity());
        // The look turns with the feet: up stays up, and toward the edge becomes away from it on the new face.
        Vec3d look = Vec3d.fromPolar(e.getPitch(), e.getYaw());
        Vec3d newLook = layout.turnVector(from, to, bodyTurn(layout, from, pos, look));
        float yaw = (float) (MathHelper.atan2(-newLook.x, newLook.z) * (180.0 / Math.PI));
        float pitch = (float) (-Math.asin(MathHelper.clamp(newLook.y, -1.0, 1.0)) * (180.0 / Math.PI));
        e.fallDistance = 0.0F;
        if (e instanceof ServerPlayerEntity player) {
            player.networkHandler.requestTeleport(newPos.x, newPos.y, newPos.z, yaw, pitch);
            player.setVelocity(newVel);
            player.velocityModified = true;
        } else {
            e.refreshPositionAndAngles(newPos.x, newPos.y, newPos.z, yaw, pitch);
            e.setHeadYaw(yaw);
            e.setBodyYaw(yaw);
            e.setVelocity(newVel);
            e.velocityModified = true;
        }
    }

    /**
     * Turns a look, in the frame of the face being left, so that after the rigid turn of the cube the up of the old
     * face is the up of the new one: up becomes "toward the edge" (which the cube turns into up), and "toward the
     * edge" becomes down (which the cube turns into "away from the edge" on the new face).
     */
    private static Vec3d bodyTurn(CubeLayout layout, int face, Vec3d pos, Vec3d look) {
        double lx = pos.x - layout.offsetX(face) - 0.5;
        double lz = pos.z - 0.5;
        Vec3d toward = Math.abs(lx) >= Math.abs(lz) ? new Vec3d(Math.signum(lx), 0, 0) : new Vec3d(0, 0, Math.signum(lz));
        Vec3d up = new Vec3d(0, 1, 0);
        double a = look.dotProduct(up);
        double b = look.dotProduct(toward);
        Vec3d along = look.subtract(up.multiply(a)).subtract(toward.multiply(b));
        return toward.multiply(a).subtract(up.multiply(b)).add(along);
    }

    /** High above a face near an edge, an entity is held inside the region of its face. */
    private static void keepInRegion(CubeLayout layout, Entity e, int face) {
        double limit = layout.regionLimit();
        double lx = e.getX() - layout.offsetX(face);
        double lz = e.getZ();
        if (Math.abs(lx) <= limit && Math.abs(lz) <= limit) return;
        double x = layout.offsetX(face) + MathHelper.clamp(lx, -limit, limit);
        double z = MathHelper.clamp(lz, -limit, limit);
        Vec3d v = e.getVelocity();
        e.setVelocity(Math.abs(lx) > limit ? 0 : v.x, v.y, Math.abs(lz) > limit ? 0 : v.z);
        if (e instanceof ServerPlayerEntity player) {
            player.networkHandler.requestTeleport(x, e.getY(), z, e.getYaw(), e.getPitch());
        } else {
            e.refreshPositionAndAngles(x, e.getY(), z, e.getYaw(), e.getPitch());
        }
    }

    // ------------------------------------------------------------------ chunks across the edges

    private static void updateExtra(ServerWorld world, CubeLayout layout, ServerPlayerEntity player) {
        long section = ChunkSectionPos.from(player).asLong();
        Long last = LAST_SECTION.get(player.getUuid());
        if (last != null && last == section && world.getTime() % 20 != 0) return;
        LAST_SECTION.put(player.getUuid(), section);
        // Until the ground across an edge is drawn, it only has to be there to stand on: a few chunks are enough.
        int view = Math.min(EXTRA_REACH, world.getServer().getPlayerManager().getViewDistance());
        LongSet want = new LongOpenHashSet();
        layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), view, want);
        LongSet have = EXTRA.computeIfAbsent(player.getUuid(), u -> new LongOpenHashSet());
        ThreadedAnvilChunkStorage storage = world.getChunkManager().threadedAnvilChunkStorage;
        CubeChunkStorageAccess access = (CubeChunkStorageAccess) storage;
        // Gone: no longer across an edge from the player.
        for (LongIterator it = have.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (want.contains(key)) continue;
            it.remove();
            ChunkPos pos = new ChunkPos(key);
            removeWatcher(key, player);
            world.getChunkManager().removeTicket(SEAM_TICKET, pos, 1, pos);
            if (!withinView(access, player, pos)) access.unbeta$sendWatchPackets(player, pos, new MutableObject<>(), true, false);
        }
        // New: load it, and send it now if it is ready (else it goes out when it becomes ready).
        for (LongIterator it = want.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (!have.add(key)) continue;
            ChunkPos pos = new ChunkPos(key);
            WATCHERS.computeIfAbsent(key, k -> new HashSet<>()).add(player);
            world.getChunkManager().addTicket(SEAM_TICKET, pos, 1, pos);
            if (!withinView(access, player, pos)) access.unbeta$sendWatchPackets(player, pos, new MutableObject<>(), false, true);
        }
    }

    private static boolean withinView(CubeChunkStorageAccess access, ServerPlayerEntity player, ChunkPos pos) {
        ChunkSectionPos s = player.getWatchedSection();
        return ThreadedAnvilChunkStorage.isWithinDistance(pos.x, pos.z, s.getSectionX(), s.getSectionZ(), access.unbeta$watchDistance());
    }

    private static void removeWatcher(long key, ServerPlayerEntity player) {
        Set<ServerPlayerEntity> set = WATCHERS.get(key);
        if (set == null) return;
        set.remove(player);
        if (set.isEmpty()) WATCHERS.remove(key);
    }

    /** A player who leaves or changes world: their extra chunks are let go. */
    private static void forget(ServerPlayerEntity player) {
        LongSet have = EXTRA.remove(player.getUuid());
        LAST_SECTION.remove(player.getUuid());
        if (have == null) return;
        ServerWorld overworld = player.getServer() == null ? null : player.getServer().getOverworld();
        for (LongIterator it = have.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            removeWatcher(key, player);
            if (overworld != null) {
                ChunkPos pos = new ChunkPos(key);
                overworld.getChunkManager().removeTicket(SEAM_TICKET, pos, 1, pos);
            }
        }
    }
}
