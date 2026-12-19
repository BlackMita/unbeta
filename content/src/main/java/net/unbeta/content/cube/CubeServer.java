package net.unbeta.content.cube;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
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


    /** How many chunks away at most the ground across an edge is loaded. */
    public static final int EXTRA_VIEW = 10;

    /** Test logging (start the game with -Dunbeta.cube.debug=true). */
    public static final boolean DEBUG = Boolean.getBoolean("unbeta.cube.debug");
    /** Test aid: blocks whose light is logged ("x y z|x y z"), with DEBUG. */
    private static final String PROBE = System.getProperty("unbeta.cube.probe");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Unbeta Cube");


    public static final ChunkTicketType<ChunkPos> SEAM_TICKET = ChunkTicketType.create("unbeta_seam", Comparator.comparingLong(ChunkPos::toLong));
    /**
     * Chunks across an edge close to a player are also "active" (mobs there move, as in the player's own
     * surroundings); the ticket is the player's own (its argument is the player's entity id).
     */
    public static final ChunkTicketType<Integer> SEAM_ACTIVE_TICKET = ChunkTicketType.create("unbeta_seam_active", Integer::compare);
    /** Blocks from a player (measured over the cube) within which chunks across an edge are active, at least. */
    private static final double ACTIVE_RANGE = 64.0;
    /** Per player: the chunks across an edge that hold that player's active ticket. */
    private static final Map<UUID, LongSet> ACTIVE = new HashMap<>();

    /** The extra chunks each player has, and who has each extra chunk. */
    private static final Map<UUID, LongSet> EXTRA = new HashMap<>();
    private static final Map<UUID, Long> LAST_SECTION = new HashMap<>();
    /** Players who still have chunks across an edge waiting to be loaded. */
    private static final Set<UUID> PENDING = new HashSet<>();
    /** Chunks across an edge that start loading per player per tick, at most. */
    private static final int NEW_PER_UPDATE = 4;
    private static final Long2ObjectOpenHashMap<Set<ServerPlayerEntity>> WATCHERS = new Long2ObjectOpenHashMap<>();

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(CubeServer::tick);
        // A player leaving is told on the network thread: the chunks are let go on the server's own thread, as the
        // game's list of loaded chunks may only be changed there (changing it elsewhere could crash the game later).
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayerEntity player = handler.player;
            if (server.isOnThread()) forget(player);
            else server.execute(() -> forget(player));
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Cube.CROSS_PACKET, (server, player, handler, buf, sender) -> {
            int from = buf.readVarInt(), to = buf.readVarInt();
            Vec3d before = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3d after = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            float yaw = buf.readFloat(), pitch = buf.readFloat();
            // In order with the player's movement packets, which also run on the server thread.
            server.execute(() -> clientCrossed(player, from, to, before, after, yaw, pitch));
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Cube.CROSS_VEHICLE_PACKET, (server, player, handler, buf, sender) -> {
            int from = buf.readVarInt(), to = buf.readVarInt();
            Vec3d before = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3d after = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            float vehicleYaw = buf.readFloat(), yaw = buf.readFloat(), pitch = buf.readFloat();
            server.execute(() -> clientCrossedVehicle(player, from, to, before, after, vehicleYaw, yaw, pitch));
        });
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
        List<net.minecraft.entity.LivingEntity> living = new ArrayList<>();
        for (Entity e : world.iterateEntities()) {
            if (e instanceof net.minecraft.entity.LivingEntity l && !e.isRemoved()) living.add(l);
            if (e.hasVehicle() || e.isRemoved()) continue;
            crossing.add(e);
        }
        // Heavy Cores of different downs carried at once tear the carrier apart (after the loop: it drops things).
        for (net.minecraft.entity.LivingEntity l : living) net.unbeta.content.gravity.CubeGravity.tearIfPulledApart(world, l);
        for (Entity e : crossing) cross(world, layout, e);
        // Too far up in the sky is like below the bottom of the world.
        int ceiling = world.getTopY() + net.unbeta.content.gravity.CubeGravity.VOID_ABOVE;
        for (Entity e : crossing) if (!e.isRemoved() && e.getY() > ceiling) net.unbeta.content.gravity.CubeGravity.voidAbove(e);
        if (DEBUG) {
            for (Entity e : crossing) {
                if (e instanceof net.minecraft.entity.LivingEntity l && e.getCommandTags().contains("dbg") && debugLines < 120) {
                    debugLines++;
                    LOG.info("dbg {} t{} pos {} yaw {} head {} body {}", e.getName().getString(), world.getTime(), e.getBlockPos().toShortString(),
                            String.format("%.1f", e.getYaw()), String.format("%.1f", l.headYaw), String.format("%.1f", l.bodyYaw));
                }
            }
        }
        for (ServerPlayerEntity p : world.getPlayers()) updateExtra(world, layout, p);
        for (ServerPlayerEntity p : world.getPlayers()) feedAhead(world, p);
        if (DEBUG && world.getTime() % 100 == 0 && PROBE != null) {
            StringBuilder sb = new StringBuilder("light probe");
            for (String p : PROBE.split("\\|")) {
                String[] c = p.trim().split("[ _]");
                net.minecraft.util.math.BlockPos bp = new net.minecraft.util.math.BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
                if (!LoadedChunks.isLoaded(world, bp.getX() >> 4, bp.getZ() >> 4)) { sb.append(" | ").append(p.trim()).append(" -"); continue; }
                sb.append(" | ").append(p.trim()).append(" b").append(world.getLightLevel(net.minecraft.world.LightType.BLOCK, bp))
                        .append(" s").append(world.getLightLevel(net.minecraft.world.LightType.SKY, bp));
            }
            LOG.info(sb.toString());
        }
        if (DEBUG && world.getTime() % 100 == 0) {
            int extra = 0;
            for (LongSet set : EXTRA.values()) extra += set.size();
            LOG.info("cube load: mspt {} loaded chunks {} extra {}", String.format("%.1f", world.getServer().getTickTime()),
                    world.getChunkManager().getLoadedChunkCount(), extra);
        }
    }

    // ------------------------------------------------------------------ crossing an edge

    /** Ticks a mob that just crossed an edge stays on its new face before it may cross back. */
    private static final int BACK_COOLDOWN = 20;
    /** Mobs that crossed an edge lately: when, and the face they came from. */
    private static final java.util.Map<Entity, long[]> JUST_CROSSED = new java.util.WeakHashMap<>();

    private static int debugLines;

    private static void cross(ServerWorld world, CubeLayout layout, Entity e) {
        // A player, and a boat or horse a player steers, crosses on that player's own game (CubeClientCrossing);
        // the server steps in only well past the edge.
        boolean steered = e.getControllingPassenger() instanceof ServerPlayerEntity;
        if (net.unbeta.content.gravity.CubeGravity.locked(e)) {
            // Held to a Heavy Core's down (or pulled some other way): over an edge without turning. A player's own
            // game moves the player (CubeClientCrossing); the server moves the rest.
            int to = e instanceof ServerPlayerEntity ? -1 : net.unbeta.content.gravity.CubeGravity.crossing(world, layout, e);
            if (to >= 0) {
                if (DEBUG) LOG.info("locked cross {} face {}->{} at {}", e.getName().getString(), layout.faceIndexAt(MathHelper.floor(e.getX())), to, e.getPos());
                net.unbeta.content.gravity.CubeGravity.serverCross(world, layout, e, to);
            } else {
                Vec3d pos = e.getPos();
                if (layout.inRegion(MathHelper.floor(pos.x), MathHelper.floor(pos.z))) keepInRegion(layout, e, layout.faceIndexAt(MathHelper.floor(pos.x)));
            }
            return;
        }
        double margin = e instanceof ServerPlayerEntity || steered ? CubeCrossing.SERVER_PLAYER_MARGIN : CubeCrossing.MARGIN;
        // A mob steps over at its feet, as a player does: just past the line, while its feet are still on the
        // ground at the edge, so it walks over instead of tipping off and falling.
        // A minecart too: it rolls off the end of the rail at the edge onto the rail over it, without dropping.
        boolean walker = (e instanceof MobEntity || e instanceof net.minecraft.entity.vehicle.AbstractMinecartEntity)
                && !(e instanceof ServerPlayerEntity) && !steered;
        CubeCrossing.Plan plan = walker ? CubeCrossing.plan(world, layout, e, CubeCrossing.MOB_FEET_MARGIN, true)
                : CubeCrossing.plan(world, layout, e, margin);
        // A mob that has just come over an edge does not go straight back: it settles on its new face first, so it
        // cannot step back and forth over the line.
        if (plan != null && e instanceof MobEntity) {
            long[] last = JUST_CROSSED.get(e);
            if (last != null && last[1] == plan.to() && world.getTime() - last[0] < BACK_COOLDOWN) plan = null;
        }
        if (plan == null) {
            Vec3d pos = e.getPos();
            if (layout.inRegion(MathHelper.floor(pos.x), MathHelper.floor(pos.z))) keepInRegion(layout, e, layout.faceIndexAt(MathHelper.floor(pos.x)));
            return;
        }
        // A steered vehicle that got this far without its player's game crossing it: they part ways.
        if (steered) e.removeAllPassengers();
        e.fallDistance = 0.0F;
        if (DEBUG) LOG.info("cross {} face {}->{} {} -> {} vel {} -> {}", e.getName().getString(), plan.from(), plan.to(), e.getPos(), plan.pos(), e.getVelocity(), plan.velocity());
        if (e instanceof ServerPlayerEntity player) {
            player.networkHandler.requestTeleport(plan.pos().x, plan.pos().y, plan.pos().z, plan.yaw(), plan.pitch());
            player.setVelocity(plan.velocity());
            player.velocityModified = true;
        } else {
            e.refreshPositionAndAngles(plan.pos().x, plan.pos().y, plan.pos().z, plan.yaw(), plan.pitch());
            e.setHeadYaw(plan.yaw());
            e.setBodyYaw(plan.yaw());
            e.setVelocity(plan.velocity());
            e.velocityModified = true;
            if (e instanceof MobEntity mob) {
                // Its path was planned on the face it left, with this face laid out flat beyond the edge: turned
                // about the edge the same way, it carries on here, so the mob walks on where it was going.
                if (!carryPath(layout, mob, plan.from(), plan.to())) {
                    mob.getNavigation().stop();
                    mob.getMoveControl().moveTo(plan.pos().x, plan.pos().y, plan.pos().z, 0.0);
                    mob.setForwardSpeed(0.0F);
                    mob.setSidewaysSpeed(0.0F);
                }
                JUST_CROSSED.put(mob, new long[] {world.getTime(), plan.from()});
            }
            // Riders (a player in a minecart) go along, turned the same way.
            for (Entity rider : e.getPassengerList()) {
                e.updatePassengerPosition(rider);
                if (rider instanceof ServerPlayerEntity player) {
                    CubeCrossing.Plan look = CubeCrossing.planTo(world, layout, rider, plan.from(), plan.to(), e.getPos(), rider.getVelocity(), rider.getYaw(), rider.getPitch());
                    player.setYaw(look.yaw());
                    player.setPitch(look.pitch());
                    player.networkHandler.syncWithPlayerPosition();
                }
            }
        }
    }

    /** Turns a mob's path about the edge it just crossed (see CubeLayout.unfold). False when it had none. */
    private static boolean carryPath(CubeLayout layout, MobEntity mob, int from, int to) {
        net.minecraft.entity.ai.pathing.EntityNavigation nav = mob.getNavigation();
        net.minecraft.entity.ai.pathing.Path old = nav.getCurrentPath();
        if (old == null || old.isFinished() || old.getLength() == 0) return false;
        List<net.minecraft.entity.ai.pathing.PathNode> nodes = new ArrayList<>(old.getLength());
        for (int i = 0; i < old.getLength(); i++) {
            net.minecraft.entity.ai.pathing.PathNode n = old.getNode(i);
            net.minecraft.util.math.BlockPos p = net.minecraft.util.math.BlockPos.ofFloored(layout.unfold(from, to, new Vec3d(n.x + 0.5, n.y + 0.5, n.z + 0.5)));
            // Only as far as the ground is loaded: the game looks at the ground under every step of a path it is
            // given, and ground not loaded would make it stop everything and load it (a 12-second freeze once).
            if (!LoadedChunks.isLoaded(mob.getWorld(), p.getX() >> 4, p.getZ() >> 4)) break;
            nodes.add(n.copyWithNewPosition(p.getX(), p.getY(), p.getZ()));
        }
        if (nodes.size() <= old.getCurrentNodeIndex() + 1) return false;
        net.minecraft.util.math.BlockPos target = net.minecraft.util.math.BlockPos.ofFloored(layout.unfold(from, to, net.minecraft.util.math.Vec3d.ofCenter(old.getTarget())));
        net.minecraft.entity.ai.pathing.Path path = new net.minecraft.entity.ai.pathing.Path(nodes, target, old.reachesTarget());
        path.setCurrentNodeIndex(old.getCurrentNodeIndex());
        double speed = ((net.unbeta.content.mixin.CubeNavigationAccess) nav).unbeta$speed();
        nav.stop();
        return nav.startMovingAlong(path, speed);
    }

    /**
     * A player's own game says the boat (or horse) the player steers crossed an edge. Checked like a player's own
     * crossing; the server then moves the vehicle and the player in it the same way.
     */
    public static void clientCrossedVehicle(ServerPlayerEntity player, int from, int to, Vec3d before, Vec3d after, float vehicleYaw, float yaw, float pitch) {
        ServerWorld world = player.getServerWorld();
        CubeLayout layout = Cube.of(world);
        Entity vehicle = player.getRootVehicle();
        if (layout == null || vehicle == player || vehicle.getControllingPassenger() != player) return;
        boolean ok = from >= 0 && from < CubeLayout.FACES.length && to >= 0 && to < CubeLayout.FACES.length
                && layout.sharesSeam(from, to)
                && layout.inRegion(MathHelper.floor(before.x), MathHelper.floor(before.z))
                && layout.faceIndexAt(MathHelper.floor(before.x)) == from
                && vehicle.getPos().squaredDistanceTo(before) < 10.0 * 10.0
                && layout.movePosition(from, to, before).squaredDistanceTo(after) < 3.0 * 3.0
                && layout.aheadOfSeam(from, to, before.add(0, 0.1, 0)) < 1.5;
        if (!ok) {
            if (DEBUG) LOG.info("refused vehicle crossing of {} {}->{} at {} (server has {})", player.getName().getString(), from, to, before, vehicle.getPos());
            return;
        }
        Vec3d velocity = layout.turnVector(from, to, vehicle.getVelocity());
        vehicle.refreshPositionAndAngles(after.x, after.y, after.z, vehicleYaw, vehicle.getPitch());
        vehicle.setVelocity(velocity);
        vehicle.fallDistance = 0.0F;
        vehicle.updatePassengerPosition(player);
        player.setYaw(yaw);
        player.setPitch(pitch);
        player.networkHandler.syncWithPlayerPosition();
        world.getChunkManager().updatePosition(player);
        if (DEBUG) LOG.info("client vehicle cross {} face {}->{} {} -> {}", player.getName().getString(), from, to, before, after);
    }

    /**
     * A player's own game says it crossed an edge. It is checked against where the server has the player, then
     * the server moves the player the same way, so the next movements from that game fit.
     */
    public static void clientCrossed(ServerPlayerEntity player, int from, int to, Vec3d before, Vec3d after, float yaw, float pitch) {
        ServerWorld world = player.getServerWorld();
        CubeLayout layout = Cube.of(world);
        if (layout == null || world.getRegistryKey() != World.OVERWORLD || player.hasVehicle()) {
            refuse(player);
            return;
        }
        boolean ok = from >= 0 && from < CubeLayout.FACES.length && to >= 0 && to < CubeLayout.FACES.length
                && layout.sharesSeam(from, to)
                && layout.inRegion(MathHelper.floor(before.x), MathHelper.floor(before.z))
                && layout.faceIndexAt(MathHelper.floor(before.x)) == from
                && player.getPos().squaredDistanceTo(before) < 10.0 * 10.0
                && layout.movePosition(from, to, before).squaredDistanceTo(after) < 3.0 * 3.0;
        boolean locked = net.unbeta.content.gravity.CubeGravity.locked(player);
        // At or near the dividing line toward that face (the game crosses at the feet, just past it; a player held
        // to a Heavy Core's down at the middle of the body).
        Vec3d judged = locked ? before.add(player.getBoundingBox().getCenter().subtract(player.getPos())) : before.add(0, 0.1, 0);
        if (ok) ok = layout.aheadOfSeam(from, to, judged) < 1.5;
        if (!ok) {
            if (DEBUG) LOG.info("refused crossing of {} {}->{} at {} (server has {})", player.getName().getString(), from, to, before, player.getPos());
            refuse(player);
            return;
        }
        if (locked) {
            // Moved stiffly: the motion and gravity are written in the new face's frame, nothing turns.
            net.minecraft.util.math.Direction oldG = gravity_changer.api.GravityChangerAPI.getGravityDirection(player);
            Vec3d v = net.unbeta.content.gravity.CubeGravity.foldLocal(layout, from, to, oldG, layout.turnDirection(from, to, oldG), player.getVelocity());
            player.refreshPositionAndAngles(after.x, after.y, after.z, yaw, pitch);
            player.setVelocity(v);
            net.unbeta.content.gravity.CubeGravity.sendFold(player, from, to);
            net.unbeta.content.gravity.CubeGravity.foldGravity(layout, player, from, to);
            player.networkHandler.syncWithPlayerPosition();
            world.getChunkManager().updatePosition(player);
            if (DEBUG) LOG.info("client locked cross {} face {}->{} {} -> {}", player.getName().getString(), from, to, before, after);
            return;
        }
        Vec3d velocity = layout.turnVector(from, to, player.getVelocity());
        player.refreshPositionAndAngles(after.x, after.y, after.z, yaw, pitch);
        player.setVelocity(velocity);
        player.fallDistance = 0.0F;
        player.networkHandler.syncWithPlayerPosition();
        world.getChunkManager().updatePosition(player);
        if (DEBUG) LOG.info("client cross {} face {}->{} {} -> {}", player.getName().getString(), from, to, before, after);
    }

    /** Puts a player back where the server has them. */
    private static void refuse(ServerPlayerEntity player) {
        player.networkHandler.requestTeleport(player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
    }

    /** High above a face near an edge, an entity is held inside the region of its face. */
    private static void keepInRegion(CubeLayout layout, Entity e, int face) {
        double limit = layout.regionLimit();
        double lx = e.getX() - layout.offsetX(face);
        double lz = e.getZ();
        if (Math.abs(lx) <= limit && Math.abs(lz) <= limit) return;
        double x = layout.offsetX(face) + MathHelper.clamp(lx, -limit, limit);
        double z = MathHelper.clamp(lz, -limit, limit);
        // In storage directions (Gravity Changer keeps the motion of a sideways-pulled entity in its own frame).
        Vec3d v = gravity_changer.api.GravityChangerAPI.getWorldVelocity(e);
        gravity_changer.api.GravityChangerAPI.setWorldVelocity(e, new Vec3d(Math.abs(lx) > limit ? 0 : v.x, v.y, Math.abs(lz) > limit ? 0 : v.z));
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
        // Never farther than EXTRA_VIEW chunks: each chunk across an edge also makes the game prepare the chunks around it.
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
        if (last != null && last == section && world.getTime() % 20 != 0 && !PENDING.contains(player.getUuid())) return;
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
                // Another player near the same edge may still need it.
                if (removeWatcher(key, player)) world.getChunkManager().removeTicket(SEAM_TICKET, pos, 1, pos);
                if (!within(pos, now, distance)) access.unbeta$sendWatchPackets(player, pos, new MutableObject<>(), true, false);
            }
            // New: load it, and send it now if the player's game does not have it yet and it is ready (else it
            // goes out when it becomes ready). Chunks the player's game already has are taken at once; the others
            // a few at a time, nearest first, so they load along with the player's own chunks instead of all at once.
            it.unimi.dsi.fastutil.longs.LongArrayList fresh = new it.unimi.dsi.fastutil.longs.LongArrayList();
            for (LongIterator it = want.iterator(); it.hasNext(); ) {
                long key = it.nextLong();
                if (have.contains(key)) continue;
                ChunkPos pos = new ChunkPos(key);
                if (within(pos, now, distance) || within(pos, before, distance)) {
                    have.add(key);
                    WATCHERS.computeIfAbsent(key, k -> new HashSet<>()).add(player);
                    world.getChunkManager().addTicket(SEAM_TICKET, pos, 1, pos);
                } else {
                    fresh.add(key);
                }
            }
            if (fresh.size() > NEW_PER_UPDATE) {
                int[] own = new int[3];
                layout.toCube(layout.faceIndexAt(player.getBlockX()), player.getBlockX(), player.getBlockY(), player.getBlockZ(), own);
                int[] at = new int[3];
                it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap far = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
                for (int i = 0; i < fresh.size(); i++) {
                    long key = fresh.getLong(i);
                    int mx = ChunkPos.getPackedX(key) * 16 + 8, mz = ChunkPos.getPackedZ(key) * 16 + 8;
                    // Distance on that face's own map from where the player would be on it: the chunks where a
                    // crossing lands come first.
                    layout.toStorage(layout.faceIndexAt(mx), own[0], own[1], own[2], at);
                    double dx = at[0] - mx, dz = at[2] - mz;
                    far.put(key, dx * dx + dz * dz);
                }
                fresh.sort((a, b) -> Double.compare(far.get(a), far.get(b)));
                PENDING.add(player.getUuid());
            } else {
                PENDING.remove(player.getUuid());
            }
            for (int i = 0; i < Math.min(fresh.size(), NEW_PER_UPDATE); i++) {
                long key = fresh.getLong(i);
                ChunkPos pos = new ChunkPos(key);
                have.add(key);
                WATCHERS.computeIfAbsent(key, k -> new HashSet<>()).add(player);
                world.getChunkManager().addTicket(SEAM_TICKET, pos, 1, pos);
                access.unbeta$sendWatchPackets(player, pos, new MutableObject<>(), false, true);
            }
        } finally {
            sending = false;
        }
        updateActive(world, layout, player, have);
        planAhead(world, layout, player, want);
    }

    // ------------------------------------------------------------------ ground across an edge, made early

    /**
     * Chunks farther than this beyond the extra chunks (as the player would walk) are made ahead of time: the ground
     * across an edge starts generating this much sooner, quietly, so that by the time it comes into view it is
     * ready to send instead of only starting to be made.
     */
    public static final int AHEAD = 8;
    /** At most this many chunks across an edge are being made ahead for one player. */
    private static final int AHEAD_MAX = 640;
    /** Chunks being made ahead for one player at once, at most: more wait their turn, so they never crowd out chunks needed now. */
    private static final int AHEAD_IN_FLIGHT = 12;
    /**
     * Held ahead: made up to just short of a finished chunk (terrain, caves and features done; not loaded, ticking
     * or sent), one level below anything the game needs now, so the makers always do those first. Its own type, so
     * it never clashes with the chunks a player has. The chunk is saved when it is let go.
     */
    public static final ChunkTicketType<ChunkPos> AHEAD_TICKET = ChunkTicketType.create("unbeta_seam_ahead", Comparator.comparingLong(ChunkPos::toLong));
    /** Per player: the chunks held ahead, and those still to be started (nearest first). */
    private static final Map<UUID, LongSet> AHEAD_HELD = new HashMap<>();
    private static final Map<UUID, it.unimi.dsi.fastutil.longs.LongArrayList> AHEAD_QUEUE = new HashMap<>();
    /** Per player: the chunks started ahead and not yet made. */
    private static final Map<UUID, LongSet> AHEAD_MAKING = new HashMap<>();
    /** The ticket's level (one past a full chunk), and how far such a chunk gets made. */
    private static final int AHEAD_RADIUS = -1;
    private static final net.minecraft.world.chunk.ChunkStatus AHEAD_STATUS =
            net.minecraft.server.world.ChunkLevels.getStatus(net.minecraft.server.world.ChunkLevels.getLevelFromType(net.minecraft.server.world.ChunkLevelType.FULL) - AHEAD_RADIUS);

    /** For the load probe: how many chunks are held ahead of a player. */
    public static int aheadHeld(ServerPlayerEntity player) {
        LongSet held = AHEAD_HELD.get(player.getUuid());
        return held == null ? 0 : held.size();
    }

    /** Works out which chunks across an edge to make ahead of this player, and lets go of the rest. */
    private static void planAhead(ServerWorld world, CubeLayout layout, ServerPlayerEntity player, LongSet want) {
        int view = Math.min(EXTRA_VIEW, world.getServer().getPlayerManager().getViewDistance());
        LongSet ahead = new LongOpenHashSet();
        layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), view + AHEAD, ahead);
        ahead.removeAll(want);
        LongSet held = AHEAD_HELD.computeIfAbsent(player.getUuid(), u -> new LongOpenHashSet());
        for (LongIterator it = held.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (ahead.contains(key)) continue;
            it.remove();
            ChunkPos pos = new ChunkPos(key);
            world.getChunkManager().removeTicket(AHEAD_TICKET, pos, AHEAD_RADIUS, pos);
            LongSet making = AHEAD_MAKING.get(player.getUuid());
            if (making != null) making.remove(key);
        }
        it.unimi.dsi.fastutil.longs.LongArrayList queue = new it.unimi.dsi.fastutil.longs.LongArrayList();
        it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap far = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
        for (LongIterator it = ahead.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (held.contains(key)) continue;
            queue.add(key);
            far.put(key, layout.walkDistance(player.getBlockX(), player.getBlockY(), player.getBlockZ(), ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key)));
        }
        // Nearest first: those come into view first.
        queue.sort((a, b) -> Double.compare(far.get(a), far.get(b)));
        int room = Math.max(0, AHEAD_MAX - held.size());
        if (queue.size() > room) queue.size(room);
        AHEAD_QUEUE.put(player.getUuid(), queue);
    }

    /** Keeps a few of a player's chunks ahead being made: as each is done, the next starts. */
    private static void feedAhead(ServerWorld world, ServerPlayerEntity player) {
        LongSet making = AHEAD_MAKING.computeIfAbsent(player.getUuid(), u -> new LongOpenHashSet());
        if (!making.isEmpty()) {
            net.unbeta.content.mixin.CubeChunkManagerAccess chunks = (net.unbeta.content.mixin.CubeChunkManagerAccess) world.getChunkManager();
            for (LongIterator it = making.iterator(); it.hasNext(); ) {
                net.minecraft.server.world.ChunkHolder holder = chunks.unbeta$getChunkHolder(it.nextLong());
                net.minecraft.world.chunk.ChunkStatus status = holder == null ? null : holder.getCurrentStatus();
                if (status != null && status.isAtLeast(AHEAD_STATUS)) it.remove();
            }
        }
        it.unimi.dsi.fastutil.longs.LongArrayList queue = AHEAD_QUEUE.get(player.getUuid());
        if (queue == null || queue.isEmpty()) return;
        LongSet held = AHEAD_HELD.computeIfAbsent(player.getUuid(), u -> new LongOpenHashSet());
        int n = 0;
        while (n < queue.size() && making.size() < AHEAD_IN_FLIGHT) {
            long key = queue.getLong(n++);
            if (!held.add(key)) continue;
            ChunkPos pos = new ChunkPos(key);
            world.getChunkManager().addTicket(AHEAD_TICKET, pos, AHEAD_RADIUS, pos);
            making.add(key);
        }
        queue.removeElements(0, n);
    }

    /** A player gone: the chunks held ahead of them are let go. */
    private static void forgetAhead(ServerPlayerEntity player, ServerWorld overworld) {
        AHEAD_QUEUE.remove(player.getUuid());
        AHEAD_MAKING.remove(player.getUuid());
        LongSet held = AHEAD_HELD.remove(player.getUuid());
        if (held == null || overworld == null) return;
        for (LongIterator it = held.iterator(); it.hasNext(); ) {
            ChunkPos pos = new ChunkPos(it.nextLong());
            overworld.getChunkManager().removeTicket(AHEAD_TICKET, pos, AHEAD_RADIUS, pos);
        }
    }

    private static boolean within(ChunkPos pos, ChunkSectionPos view, int distance) {
        return ThreadedAnvilChunkStorage.isWithinDistance(pos.x, pos.z, view.getSectionX(), view.getSectionZ(), distance);
    }

    /** Forgets that a player watches a chunk; true when no one watches it any more. */
    private static boolean removeWatcher(long key, ServerPlayerEntity player) {
        Set<ServerPlayerEntity> set = WATCHERS.get(key);
        if (set == null) return true;
        set.remove(player);
        if (!set.isEmpty()) return false;
        WATCHERS.remove(key);
        return true;
    }

    /** A player who leaves or changes world: their extra chunks are let go. */
    private static void forget(ServerPlayerEntity player) {
        LongSet have = EXTRA.remove(player.getUuid());
        LAST_SECTION.remove(player.getUuid());
        BEFORE_MOVE.remove(player.getUuid());
        WANT_NOW.remove(player.getUuid());
        PENDING.remove(player.getUuid());
        ServerWorld overworld = player.getServer() == null ? null : player.getServer().getOverworld();
        forgetAhead(player, overworld);
        if (have == null) return;
        for (LongIterator it = have.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (removeWatcher(key, player) && overworld != null) {
                ChunkPos pos = new ChunkPos(key);
                overworld.getChunkManager().removeTicket(SEAM_TICKET, pos, 1, pos);
            }
        }
        LongSet active = ACTIVE.remove(player.getUuid());
        if (active != null && overworld != null) {
            for (LongIterator it = active.iterator(); it.hasNext(); ) {
                ChunkPos pos = new ChunkPos(it.nextLong());
                overworld.getChunkManager().removeTicket(SEAM_ACTIVE_TICKET, pos, 2, player.getId());
            }
        }
    }

    /** Keeps the chunks across an edge near a player active, and lets go of those no longer near. */
    private static void updateActive(ServerWorld world, CubeLayout layout, ServerPlayerEntity player, LongSet have) {
        LongSet active = ACTIVE.computeIfAbsent(player.getUuid(), u -> new LongOpenHashSet());
        LongSet want = new LongOpenHashSet();
        // As far as mobs move around the player on their own face (the simulation distance), but two chunks inside
        // the loaded ground: a moving chunk needs the two rings of chunks around it.
        int sim = world.getServer().getPlayerManager().getSimulationDistance();
        double range = Math.max(ACTIVE_RANGE, Math.min(sim, EXTRA_VIEW - 2) * 16.0);
        for (LongIterator it = have.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            // Measured as the player would walk there, over the edge.
            if (layout.walkDistance(player.getBlockX(), player.getBlockY(), player.getBlockZ(), ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key)) <= range) want.add(key);
        }
        for (LongIterator it = active.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (want.contains(key)) continue;
            it.remove();
            ChunkPos pos = new ChunkPos(key);
            world.getChunkManager().removeTicket(SEAM_ACTIVE_TICKET, pos, 2, player.getId());
        }
        for (LongIterator it = want.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (!active.add(key)) continue;
            ChunkPos pos = new ChunkPos(key);
            world.getChunkManager().addTicket(SEAM_ACTIVE_TICKET, pos, 2, player.getId());
        }
    }
}
