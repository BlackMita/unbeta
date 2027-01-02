package net.unbeta.content.haunted;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.PersistentState;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Once in a very long while, a Stalker far from any Haunted Village. Either it stands right behind you, and is gone half
 * a second after you turn round; or it is a figure in the distance, that stops when you look at it, and walks off.
 *
 * <p>Counted in time each player has played: never within five days of starting or of the last one, and then some time
 * over the days that follow (fifteen more, on average).
 */
public final class StalkerSightings {

    private StalkerSightings() {}

    enum Kind { BEHIND, FAR }

    private static final int DAY = 24000;
    private static final int LEAST = 5 * DAY, MEAN = 15 * DAY;
    /** One nobody ever saw doesn't count: another before long. */
    private static final int UNSEEN = 20 * 60 * 8;
    private static final int TEST = 20 * 120;

    /** Each player's Stalker out there now, and (server time) until when /unbeta stalker has them likely. */
    private static final Map<UUID, StalkerEntity> OUT = new HashMap<>();
    private static final Map<UUID, Integer> TESTING = new HashMap<>();
    private static final Map<UUID, Kind> LAST = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(StalkerSightings::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            OUT.clear();
            TESTING.clear();
            LAST.clear();
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(CommandManager.literal("unbeta")
                .then(CommandManager.literal("stalker").requires(src -> src.hasPermissionLevel(2)).executes(ctx -> {
                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                    TESTING.put(p.getUuid(), p.server.getTicks() + TEST);
                    ctx.getSource().sendFeedback(() -> Text.literal("Stalkers are very likely to find you for the next 2 minutes, one every few seconds: right behind you, or far off. (Best outdoors, in the open.)"), false);
                    return 1;
                }))));
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTicks();
        if (now % 20 != 0) return;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            Integer until = TESTING.get(p.getUuid());
            if (until != null && now >= until) {
                TESTING.remove(p.getUuid());
                until = null;
                p.sendMessage(Text.literal("Stalkers are back to being very rare."));
            }
            boolean test = until != null;
            StalkerEntity out = OUT.get(p.getUuid());
            if (out != null) {
                if (!out.isRemoved()) continue;
                OUT.remove(p.getUuid());
                if (!test) Due.get(server).put(p.getUuid(), played(p) + (out.wasSeen() ? wait(p.getRandom()) : UNSEEN));
                continue;
            }
            if (test ? p.getRandom().nextInt(4) != 0 : !due(server, p)) continue;
            if (p.isSpectator() || !p.isAlive() || p.isSleeping() || p.hasVehicle() || p.getWorld().getRegistryKey() != World.OVERWORLD) continue;
            ServerWorld world = p.getServerWorld();
            if (HauntedVillages.nearest(world, p.getBlockPos(), 96) != null) continue;
            // By turns while testing; otherwise either, as chance has it.
            Kind kind = test && LAST.containsKey(p.getUuid()) ? LAST.get(p.getUuid()) == Kind.FAR ? Kind.BEHIND : Kind.FAR
                    : p.getRandom().nextBoolean() ? Kind.FAR : Kind.BEHIND;
            StalkerEntity s = come(world, p, kind, test);
            if (s == null && test) s = come(world, p, kind = kind == Kind.FAR ? Kind.BEHIND : Kind.FAR, true);
            if (s == null) continue;
            OUT.put(p.getUuid(), s);
            LAST.put(p.getUuid(), kind);
            if (test) org.slf4j.LoggerFactory.getLogger("Unbeta Stalkers").info("{}: {} at {}", p.getName().getString(), kind, s.getBlockPos().toShortString());
        }
    }

    private static int played(ServerPlayerEntity p) {
        return p.getStatHandler().getStat(Stats.CUSTOM.getOrCreateStat(Stats.PLAY_TIME));
    }

    private static int wait(Random random) {
        return LEAST + (int) Math.min(MEAN * 6.0, -Math.log(1 - random.nextDouble()) * MEAN);
    }

    private static boolean due(MinecraftServer server, ServerPlayerEntity p) {
        Due due = Due.get(server);
        Integer at = due.at.get(p.getUuid());
        if (at == null) {
            due.put(p.getUuid(), played(p) + wait(p.getRandom()));
            return false;
        }
        return played(p) >= at;
    }

    // ------------------------------------------------------------------ where it stands

    private static StalkerEntity come(ServerWorld world, ServerPlayerEntity p, Kind kind, boolean test) {
        return kind == Kind.BEHIND ? behind(world, p) : far(world, p, test);
    }

    private static StalkerEntity behind(ServerWorld world, ServerPlayerEntity p) {
        Random r = world.random;
        for (int i = 0; i < 16; i++) {
            double a = Math.toRadians(p.getYaw() + 180 + (r.nextDouble() - 0.5) * 50), d = 2.6 + r.nextDouble() * 2.2;
            int x = (int) Math.floor(p.getX() - Math.sin(a) * d), z = (int) Math.floor(p.getZ() + Math.cos(a) * d);
            for (int dy : new int[] {0, 1, -1}) {
                BlockPos at = new BlockPos(x, p.getBlockY() + dy, z);
                if (!StalkerSpawns.stands(world, at) || !clear(world, p, Vec3d.ofBottomCenter(at).add(0, 1.6, 0))) continue;
                if (watched(world, Vec3d.ofBottomCenter(at))) continue;
                return put(world, p, Vec3d.ofBottomCenter(at), Kind.BEHIND);
            }
        }
        return null;
    }

    private static StalkerEntity far(ServerWorld world, ServerPlayerEntity p, boolean test) {
        if (!world.isSkyVisible(p.getBlockPos().up()) || !test && !world.isDay()) return null;
        int most = Math.min(78, world.getServer().getPlayerManager().getViewDistance() * 16 - 16);
        if (most < 44) return null;
        Random r = world.random;
        for (int i = 0; i < 40; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 44 + r.nextDouble() * (most - 44);
            BlockPos at = ground(world, (int) Math.floor(p.getX() + Math.cos(a) * d), (int) Math.floor(p.getZ() + Math.sin(a) * d));
            // In plain sight, but not while anyone is facing that way: it is never seen to appear.
            if (at == null || !clear(world, p, Vec3d.ofBottomCenter(at).add(0, 1.6, 0)) || watched(world, Vec3d.ofBottomCenter(at))) continue;
            return put(world, p, Vec3d.ofBottomCenter(at), Kind.FAR);
        }
        return null;
    }

    private static StalkerEntity put(ServerWorld world, ServerPlayerEntity p, Vec3d at, Kind kind) {
        StalkerEntity s = StalkerEntity.TYPE.create(world);
        if (s == null) return null;
        float yaw = (float) Math.toDegrees(Math.atan2(-(p.getX() - at.x), p.getZ() - at.z));
        s.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0);
        s.setHeadYaw(yaw);
        s.setBodyYaw(yaw);
        s.sighting(kind, p);
        world.spawnEntity(s);
        return s;
    }

    /** The ground at a column, out in the open, to stand on; or null. */
    static BlockPos ground(ServerWorld world, int x, int z) {
        if (!world.isChunkLoaded(x >> 4, z >> 4)) return null;
        BlockPos at = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        return StalkerSpawns.stands(world, at) ? at : null;
    }

    // ------------------------------------------------------------------ who sees it

    /** Nothing between this player's eyes and a place. */
    static boolean clear(ServerWorld world, ServerPlayerEntity p, Vec3d to) {
        return world.raycast(new RaycastContext(p.getEyePos(), to, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS;
    }

    /** How squarely this player faces a place: 1 dead ahead, 0 off to the side, -1 behind. */
    static double facing(ServerPlayerEntity p, Vec3d at) {
        return at.subtract(p.getEyePos()).normalize().dotProduct(p.getRotationVec(1));
    }

    /** Any of it could be on this player's screen, however wide their view. */
    static boolean sees(ServerWorld world, ServerPlayerEntity p, Vec3d feet) {
        if (p.isSpectator() || p.squaredDistanceTo(feet) > 128 * 128 || facing(p, feet.add(0, 1, 0)) < 0.15) return false;
        return clear(world, p, feet.add(0, 1.7, 0)) || clear(world, p, feet.add(0, 0.9, 0)) || clear(world, p, feet.add(0, 0.2, 0));
    }

    static boolean watched(ServerWorld world, Vec3d feet) {
        for (ServerPlayerEntity p : world.getPlayers()) if (sees(world, p, feet)) return true;
        return false;
    }

    // ------------------------------------------------------------------ when the next is due

    static final class Due extends PersistentState {
        private final Map<UUID, Integer> at = new HashMap<>();

        static Due get(MinecraftServer server) {
            return server.getOverworld().getPersistentStateManager().getOrCreate(Due::read, Due::new, "unbeta_stalker_sightings");
        }

        void put(UUID who, int when) {
            this.at.put(who, when);
            this.markDirty();
        }

        private static Due read(NbtCompound nbt) {
            Due d = new Due();
            for (String k : nbt.getKeys()) {
                try {
                    d.at.put(UUID.fromString(k), nbt.getInt(k));
                } catch (IllegalArgumentException ignored) {
                    // Not a player.
                }
            }
            return d;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            this.at.forEach((who, when) -> nbt.putInt(who.toString(), when));
            return nbt;
        }
    }
}
