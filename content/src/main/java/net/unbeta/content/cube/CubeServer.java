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

    /** How many chunks away at most the ground across an edge is loaded. */
    public static final int EXTRA_VIEW = 8;

    /** Test logging (start the game with -Dunbeta.cube.debug=true). */
    public static final boolean DEBUG = Boolean.getBoolean("unbeta.cube.debug");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Unbeta Cube");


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
        if (DEBUG && world.getTime() % 100 == 0) {
            int extra = 0;
            for (LongSet set : EXTRA.values()) extra += set.size();
            LOG.info("cube load: mspt {} loaded chunks {} extra {}", String.format("%.1f", world.getServer().getTickTime()),
                    world.getChunkManager().getLoadedChunkCount(), extra);
        }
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
        Vec3d newPos = freeSpot(world, layout, e, from, to, pos);
        Vec3d newVel = layout.turnVector(from, to, e.getVelocity());
        // The look turns with the feet: up stays up, and toward the edge becomes away from it on the new face.
        Vec3d look = Vec3d.fromPolar(e.getPitch(), e.getYaw());
        Vec3d newLook = layout.turnVector(from, to, bodyTurn(layout, from, pos, look));
        float yaw = (float) (MathHelper.atan2(-newLook.x, newLook.z) * (180.0 / Math.PI));
        float pitch = (float) (-Math.asin(MathHelper.clamp(newLook.y, -1.0, 1.0)) * (180.0 / Math.PI));
        e.fallDistance = 0.0F;
        if (DEBUG) LOG.info("cross {} face {}->{} {} -> {} vel {} -> {}", e.getName().getString(), from, to, pos, newPos, e.getVelocity(), newVel);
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
     * Where the entity stands after crossing. Its feet keep their place on the cube, but its body turns about them,
     * so the half of it that stuck out toward the old up now sticks out sideways and can poke into the ground it was
     * standing on. Such a spot is moved a little away from that ground, or up, to the nearest place it fits.
     */
    private static Vec3d freeSpot(ServerWorld world, CubeLayout layout, Entity e, int from, int to, Vec3d pos) {
        Vec3d feet = layout.movePosition(from, to, pos);
        Vec3d oldUp = layout.turnVector(from, to, new Vec3d(0, 1, 0));
        double half = e.getWidth() / 2.0 + 0.01;
        double[] away = {0.0, half, 2 * half};
        for (double a : away) {
            for (int up = 0; up <= 12; up++) {
                Vec3d spot = feet.add(oldUp.multiply(a)).add(0, up * 0.1, 0);
                if (world.isSpaceEmpty(e, e.getDimensions(e.getPose()).getBoxAt(spot))) return spot;
            }
        }
        return feet;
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

    /**
     * The extra chunks are worked out right after the game moves a player's view (the end of
     * ThreadedAnvilChunkStorage.updatePosition, see CubeChunkWatchMixin), so that both agree on what the player's
     * game holds: a chunk is never dropped and sent again because one of them looked at an older position.
     */
    private static final Map<UUID, ChunkSectionPos> BEFORE_MOVE = new HashMap<>();
    /** The chunks across an edge that a player in the middle of a view move needs, worked out once per move. */
    private static final Map<UUID, LongSet> WANT_NOW = new HashMap<>();
    /** True while this class itself sends or drops a chunk, which the view-move guard must let through. */
    private static boolean sending;

    public static boolean sending() {
        return sending;
    }

    /** Start of a view move: remember the view the player's game had. */
    public static void beforeMove(ServerWorld world, ServerPlayerEntity player) {
        if (world.getRegistryKey() != World.OVERWORLD || Cube.of(world) == null) return;
        BEFORE_MOVE.put(player.getUuid(), player.getWatchedSection());
        WANT_NOW.remove(player.getUuid());
    }

    /** During a view move: is this chunk across an edge from where the player is now? Then it is kept. */
    public static boolean wantedNow(ServerWorld world, ServerPlayerEntity player, ChunkPos pos) {
        CubeLayout layout = Cube.of(world);
        if (layout == null || !BEFORE_MOVE.containsKey(player.getUuid())) return false;
        LongSet want = WANT_NOW.computeIfAbsent(player.getUuid(), u -> wanted(world, layout, player));
        return want.contains(pos.toLong());
    }

    /** End of a view move: the extra chunks for the new position. */
    public static void afterMove(ServerWorld world, ServerPlayerEntity player) {
        ChunkSectionPos before = BEFORE_MOVE.remove(player.getUuid());
        LongSet want = WANT_NOW.remove(player.getUuid());
        CubeLayout layout = Cube.of(world);
        if (before == null || layout == null) return;
        // Most moves stay in the same section; nothing across an edge changes then, apart from now and then.
        Long last = LAST_SECTION.get(player.getUuid());
        if (before.equals(player.getWatchedSection()) && last != null && last == ChunkSectionPos.from(player).asLong()
                && world.getTime() % 20 != 0) return;
        updateExtra(world, layout, player, before, want);
    }

    private static LongSet wanted(ServerWorld world, CubeLayout layout, ServerPlayerEntity player) {
        // As far as the player can see (only the ground of each face counts, see collectNeighborChunks).
        // Never farther than 8 chunks: each chunk across an edge also makes the game prepare the chunks around it.
        int view = Math.min(EXTRA_VIEW, world.getServer().getPlayerManager().getViewDistance());
        LongSet want = new LongOpenHashSet();
        layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), view, want);
        return want;
    }

    private static void updateExtra(ServerWorld world, CubeLayout layout, ServerPlayerEntity player) {
        // Between view moves only. A player whose view is about to move (their section changed since the last
        // move) is handled by that move instead.
        if (!player.getWatchedSection().equals(ChunkSectionPos.from(player))) return;
        long section = ChunkSectionPos.from(player).asLong();
        Long last = LAST_SECTION.get(player.getUuid());
        if (last != null && last == section && world.getTime() % 20 != 0) return;
        updateExtra(world, layout, player, player.getWatchedSection(), null);
    }

    /**
     * @param before the view the player's game had before this update: chunks within it are already there
     * @param want   the chunks wanted, if already worked out for this position
     */
    private static void updateExtra(ServerWorld world, CubeLayout layout, ServerPlayerEntity player, ChunkSectionPos before, LongSet want) {
        LAST_SECTION.put(player.getUuid(), ChunkSectionPos.from(player).asLong());
        if (want == null) want = wanted(world, layout, player);
        LongSet have = EXTRA.computeIfAbsent(player.getUuid(), u -> new LongOpenHashSet());
        if (DEBUG) LOG.info("extra chunks for {} at {}: want {} have {}", player.getName().getString(), player.getBlockPos(), want.size(), have.size());
        ThreadedAnvilChunkStorage storage = world.getChunkManager().threadedAnvilChunkStorage;
        CubeChunkStorageAccess access = (CubeChunkStorageAccess) storage;
        int distance = access.unbeta$watchDistance();
        ChunkSectionPos now = player.getWatchedSection();
        sending = true;
        try {
            // Gone: no longer across an edge from the player. Dropped, unless the player's own view has it.
            for (LongIterator it = have.iterator(); it.hasNext(); ) {
                long key = it.nextLong();
                if (want.contains(key)) continue;
                it.remove();
                ChunkPos pos = new ChunkPos(key);
                removeWatcher(key, player);
                world.getChunkManager().removeTicket(SEAM_TICKET, pos, 1, pos);
                if (!within(pos, now, distance)) access.unbeta$sendWatchPackets(player, pos, new MutableObject<>(), true, false);
            }
            // New: load it, and send it now if the player's game does not have it yet and it is ready (else it
            // goes out when it becomes ready).
            for (LongIterator it = want.iterator(); it.hasNext(); ) {
                long key = it.nextLong();
                if (!have.add(key)) continue;
                ChunkPos pos = new ChunkPos(key);
                WATCHERS.computeIfAbsent(key, k -> new HashSet<>()).add(player);
                world.getChunkManager().addTicket(SEAM_TICKET, pos, 1, pos);
                if (!within(pos, now, distance) && !within(pos, before, distance)) {
                    access.unbeta$sendWatchPackets(player, pos, new MutableObject<>(), false, true);
                }
            }
        } finally {
            sending = false;
        }
    }

    private static boolean within(ChunkPos pos, ChunkSectionPos view, int distance) {
        return ThreadedAnvilChunkStorage.isWithinDistance(pos.x, pos.z, view.getSectionX(), view.getSectionZ(), distance);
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
        BEFORE_MOVE.remove(player.getUuid());
        WANT_NOW.remove(player.getUuid());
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
