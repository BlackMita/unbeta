package net.unbeta.content.gravity;

import gravity_changer.GravityComponent;
import gravity_changer.api.GravityChangerAPI;
import gravity_changer.util.RotationUtil;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.LoadedChunks;

/**
 * Gravity on the cube planet (with the Gravity Changer mod, bundled). Normally "down" is the ground of the face you
 * are on, and over an edge you turn with the ground (CubeCrossing). An entity carrying a Heavy Core is pulled toward
 * the core's down instead, a fixed direction of the cube, so it can stand on walls and ceilings; such an entity, and
 * any entity whose gravity is not plain down, is "locked": over an edge it does not turn at all. It is only moved,
 * stiffly, into the storage of the next face (the same place and the same direction in space), and its gravity, look
 * and motion are written in that face's frame. Nothing about it changes but the numbers.
 *
 * <p>Gravity Changer keeps an entity's motion and look in its own frame (turned by its gravity); positions are
 * plain storage positions.
 */
public final class CubeGravity {

    private CubeGravity() {}

    /** Blocks past the dividing line at which the middle of a locked entity moves onto the next face. */
    public static final double MARGIN = 0.3;
    private static final boolean DEBUG = Boolean.getBoolean("unbeta.cube.debug");
    /** Blocks above the top of the world past which the sky kills, as the void does below. */
    public static final int VOID_ABOVE = 12;
    /** To watching players: a locked entity crossed an edge (id, from, to, place, look, motion). */
    public static final Identifier FOLD_PACKET = new Identifier("unbeta-content", "cube_fold");

    public static final net.minecraft.registry.RegistryKey<net.minecraft.entity.damage.DamageType> SIDEWAYS_FALL =
            net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE, new Identifier("unbeta-content", "sideways_fall"));

    static void register() {
        GravityComponent.GRAVITY_UPDATE_EVENT.register(CubeGravity::update);
        // A fall while pulled some other way than toward the ground underfoot: the same damage, a knowing message.
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!source.isOf(net.minecraft.entity.damage.DamageTypes.FALL) || Cube.of(entity.getWorld()) == null) return true;
            if (GravityChangerAPI.getGravityDirection(entity) == Direction.DOWN) return true;
            entity.damage(damage(entity.getWorld(), SIDEWAYS_FALL), amount);
            return false;
        });
    }

    static net.minecraft.entity.damage.DamageSource damage(World world, net.minecraft.registry.RegistryKey<net.minecraft.entity.damage.DamageType> key) {
        return new net.minecraft.entity.damage.DamageSource(world.getRegistryManager().get(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE).entryOf(key));
    }

    /** Each tick, for each entity: a carried core sets its gravity (in the frame of the face it is stored on). */
    private static void update(Entity e, GravityComponent component) {
        CubeLayout layout = Cube.of(e.getWorld());
        if (layout == null) return;
        Direction down = HeavyCore.heldDown(e);
        if (down == null) return;
        int bx = MathHelper.floor(e.getX()), bz = MathHelper.floor(e.getZ());
        if (!layout.inRegion(bx, bz)) return;
        component.applyGravityDirectionEffect(layout.storageDirection(layout.faceIndexAt(bx), down), null, 100.0);
    }

    /** True for an entity that keeps its down over an edge: it carries a core, or its gravity is not plain down. */
    public static boolean locked(Entity e) {
        if (e == null || e.hasVehicle() || e.hasPassengers() || !GravityChangerAPI.canChangeGravity(e)) return false;
        return HeavyCore.heldDown(e) != null || GravityChangerAPI.getGravityDirection(e) != Direction.DOWN;
    }

    /**
     * The face a locked entity moves onto now (judged at the middle of its body), or -1. On the server it waits for
     * the chunk where it lands. A player's own game does not wait: a player falling past an edge would fall on in
     * the wrong face's frame meanwhile, so the player crosses at once and, if the ground there has not come yet,
     * waits on the new face, as the game always does in a chunk it does not have yet.
     */
    public static int crossing(World world, CubeLayout layout, Entity e) {
        Vec3d pos = e.getPos();
        int bx = MathHelper.floor(pos.x), bz = MathHelper.floor(pos.z);
        if (!layout.inRegion(bx, bz)) return -1;
        int from = layout.faceIndexAt(bx);
        Vec3d mid = e.getBoundingBox().getCenter();
        if (!layout.inRegion(MathHelper.floor(mid.x), MathHelper.floor(mid.z)) || layout.faceIndexAt(MathHelper.floor(mid.x)) != from) return -1;
        int to = layout.crossingFace(mid.x, mid.y, mid.z, MARGIN);
        if (to < 0 || !layout.sharesSeam(from, to)) return -1;
        // Only onto ground that is there: the chunk where it lands must be loaded (the crossing waits). Just that
        // one: a locked entity may be falling past the edge, and the place it would land moves on while it waits.
        Vec3d dest = layout.movePosition(from, to, pos);
        int cx = MathHelper.floor(dest.x) >> 4, cz = MathHelper.floor(dest.z) >> 4;
        if (!world.isClient() && !LoadedChunks.isLoaded(world, cx, cz)) {
            if (DEBUG) org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("locked crossing of {} waits for chunk {} {}", e.getName().getString(), cx, cz);
            return -1;
        }
        return to;
    }

    /** A vector in an entity's own frame (gravity oldG, face from), written in its frame after the edge. */
    public static Vec3d foldLocal(CubeLayout layout, int from, int to, Direction oldG, Direction newG, Vec3d v) {
        return RotationUtil.vecWorldToPlayer(layout.turnVector(from, to, RotationUtil.vecPlayerToWorld(v, oldG)), newG);
    }

    /**
     * How much a locked entity's yaw changes over an edge. Its own up stays its own up, so the change of frame is a
     * turn about it: the same for every look, and the pitch stays.
     */
    public static float yawDelta(CubeLayout layout, int from, int to, Direction oldG, Direction newG) {
        Vec3d f = foldLocal(layout, from, to, oldG, newG, new Vec3d(0.0, 0.0, 1.0));
        return (float) (MathHelper.atan2(-f.x, f.z) * (180.0 / Math.PI));
    }

    /** Moves a locked entity over an edge: place (and where it was, for smooth drawing), look and motion. */
    public static void moveBody(CubeLayout layout, Entity e, int from, int to) {
        Direction oldG = GravityChangerAPI.getGravityDirection(e);
        Direction newG = layout.turnDirection(from, to, oldG);
        float dy = yawDelta(layout, from, to, oldG, newG);
        Vec3d v = foldLocal(layout, from, to, oldG, newG, e.getVelocity());
        Vec3d p = layout.movePosition(from, to, e.getPos());
        Vec3d prev = layout.movePosition(from, to, new Vec3d(e.prevX, e.prevY, e.prevZ));
        Vec3d last = layout.movePosition(from, to, new Vec3d(e.lastRenderX, e.lastRenderY, e.lastRenderZ));
        e.setPosition(p.x, p.y, p.z);
        e.prevX = prev.x;
        e.prevY = prev.y;
        e.prevZ = prev.z;
        e.lastRenderX = last.x;
        e.lastRenderY = last.y;
        e.lastRenderZ = last.z;
        e.setYaw(e.getYaw() + dy);
        e.prevYaw += dy;
        if (e instanceof LivingEntity living) {
            living.bodyYaw += dy;
            living.prevBodyYaw += dy;
            living.headYaw += dy;
            living.prevHeadYaw += dy;
        }
        e.setVelocity(v);
    }

    /**
     * Writes an entity's gravity in the frame of the face it just moved onto, at once, with none of Gravity
     * Changer's turning: in space nothing turned. For a mob or another player on a watching game, the gravity the
     * server sent is turned the same way (the server sends the new one right after).
     */
    public static void foldGravity(CubeLayout layout, Entity e, int from, int to) {
        GravityComponent c = GravityChangerAPI.getGravityComponent(e);
        Direction base = c.getBaseGravityDirection();
        Direction newBase = base == Direction.DOWN ? Direction.DOWN : layout.turnDirection(from, to, base);
        boolean remote = e.getWorld().isClient() && !(e instanceof PlayerEntity p && p.isMainPlayer());
        if (remote) {
            NbtCompound tag = new NbtCompound();
            tag.putString("baseGravityDirection", newBase.getName());
            tag.putString("currentGravityDirection", layout.turnDirection(from, to, c.getCurrGravityDirection()).getName());
            tag.putDouble("baseGravityStrength", c.getBaseGravityStrength());
            tag.putDouble("currentGravityStrength", c.getCurrGravityStrength());
            c.readFromNbt(tag);
        } else {
            if (newBase != base) c.setBaseGravityDirection(newBase);
            c.updateGravityStatus();
        }
        c.forceApplyGravityChange();
        // The body's box stands along the new gravity.
        e.setPosition(e.getX(), e.getY(), e.getZ());
    }

    /** The server moves a locked mob, item or arrow over an edge, and tells the players who see it. */
    public static void serverCross(ServerWorld world, CubeLayout layout, Entity e, int to) {
        int from = layout.faceIndexAt(MathHelper.floor(e.getX()));
        moveBody(layout, e, from, to);
        sendFold(e, from, to);
        foldGravity(layout, e, from, to);
        e.velocityModified = true;
        if (e instanceof MobEntity mob) mob.getNavigation().stop();
    }

    /** Tells the players who see an entity (other than itself) that it crossed an edge stiffly. */
    public static void sendFold(Entity e, int from, int to) {
        Vec3d v = e.getVelocity();
        float head = e instanceof LivingEntity l ? l.headYaw : e.getYaw();
        float body = e instanceof LivingEntity l ? l.bodyYaw : e.getYaw();
        for (ServerPlayerEntity p : PlayerLookup.tracking(e)) {
            if (p == e) continue;
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeVarInt(e.getId());
            buf.writeVarInt(from);
            buf.writeVarInt(to);
            buf.writeDouble(e.getX()).writeDouble(e.getY()).writeDouble(e.getZ());
            buf.writeFloat(e.getYaw()).writeFloat(e.getPitch()).writeFloat(head).writeFloat(body);
            buf.writeDouble(v.x).writeDouble(v.y).writeDouble(v.z);
            ServerPlayNetworking.send(p, FOLD_PACKET, buf);
        }
    }

    public static final net.minecraft.registry.RegistryKey<net.minecraft.entity.damage.DamageType> TORN_APART =
            net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE, new Identifier("unbeta-content", "torn_apart"));

    /**
     * Carrying Heavy Cores of different downs at once pulls a body two ways: it is torn apart, at once, whatever
     * it wears or however it is playing (creative too). Others near by see the message for a mob as well.
     */
    public static void tearIfPulledApart(ServerWorld world, LivingEntity e) {
        if (!e.isAlive() || !HeavyCore.differingDowns(e)) return;
        double x = e.getX(), y = e.getBodyY(0.5), z = e.getZ();
        world.playSound(null, x, y, z, net.minecraft.sound.SoundEvents.ENTITY_SHEEP_SHEAR, net.minecraft.sound.SoundCategory.HOSTILE, 1.5F, 0.5F);
        world.playSound(null, x, y, z, net.minecraft.sound.SoundEvents.ENTITY_SLIME_SQUISH, net.minecraft.sound.SoundCategory.HOSTILE, 1.5F, 0.55F);
        world.playSound(null, x, y, z, net.minecraft.sound.SoundEvents.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, net.minecraft.sound.SoundCategory.HOSTILE, 0.6F, 1.7F);
        world.playSound(null, x, y, z, net.minecraft.sound.SoundEvents.BLOCK_HONEY_BLOCK_BREAK, net.minecraft.sound.SoundCategory.HOSTILE, 1.5F, 0.6F);
        world.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(net.minecraft.particle.ParticleTypes.BLOCK,
                net.minecraft.block.Blocks.REDSTONE_BLOCK.getDefaultState()), x, y, z, 60, e.getWidth() / 2.0, e.getHeight() / 3.0, e.getWidth() / 2.0, 0.15);
        if (!(e instanceof PlayerEntity)) {
            // Players' deaths are told to everyone anyway; a mob's is told to those who saw it.
            net.minecraft.text.Text message = net.minecraft.text.Text.translatable("death.attack.unbeta_torn_apart", e.getDisplayName());
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (p.squaredDistanceTo(e) < 48.0 * 48.0) p.sendMessage(message, false);
            }
        }
        e.damage(damage(world, TORN_APART), Float.MAX_VALUE);
        // Nothing survives it, not even what shrugs off damage.
        if (e.isAlive()) e.kill();
    }

    /** Too far up in the sky: the same as falling out of the bottom of the world. */
    public static void voidAbove(Entity e) {
        if (e instanceof PlayerEntity p && p.isSpectator()) return;
        if (e instanceof LivingEntity living) {
            living.damage(e.getWorld().getDamageSources().outOfWorld(), 4.0F);
            return;
        }
        if (e instanceof net.minecraft.entity.ItemEntity item && item.getStack().isOf(HeavyCore.ITEM) && e.getWorld() instanceof ServerWorld world) {
            // Told to whoever dropped it, or else to those who could see it go.
            net.minecraft.text.Text message = net.minecraft.text.Text.translatable("unbeta-content.heavy_core.left");
            if (item.getOwner() instanceof ServerPlayerEntity owner) {
                owner.sendMessage(message, false);
            } else {
                for (ServerPlayerEntity p : PlayerLookup.tracking(e)) p.sendMessage(message, false);
            }
        }
        e.discard();
    }
}
