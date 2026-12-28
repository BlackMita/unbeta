package net.unbeta.content.haunted;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.skeleton.SkeletonGrip;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * A Stalker's grab: it holds a player still, harmlessly, for as long as they let it. Struck by the one it holds, it
 * vanishes, and they are somewhere inside one of the village's houses. An Unlike-like takes a player right out of its
 * hands (then it only vanishes); a skeleton that would grab them stands by instead.
 */
public final class StalkerGrip {

    private StalkerGrip() {}

    private static final double REACH = 3.5;
    private static final UUID SLOW_ID = UUID.fromString("0c7d9a52-61be-4a3f-8f0e-93d1c5b27e46");
    private static final EntityAttributeModifier HELD = new EntityAttributeModifier(SLOW_ID, "Held by a Stalker", -1.0,
            EntityAttributeModifier.Operation.MULTIPLY_TOTAL);

    private static final class Grip {
        final StalkerEntity stalker;
        Vec3d at;

        Grip(StalkerEntity stalker, Vec3d at) {
            this.stalker = stalker;
            this.at = at;
        }
    }

    private static final Map<ServerPlayerEntity, Grip> HELD_PLAYERS = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
        // Logging out ends it (what slows them is never saved either).
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> HELD_PLAYERS.remove(handler.player)));
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> HELD_PLAYERS.clear());
    }

    /** Someone a Stalker (or a skeleton) can get hold of: on their own feet. Only an Unlike-like takes people out of vehicles and beds. */
    public static boolean canGrab(PlayerEntity p) {
        return p.isAlive() && !p.isRemoved() && !p.isCreative() && !p.isSpectator() && !p.hasVehicle() && !p.isSleeping();
    }

    public static boolean held(PlayerEntity p) {
        return p instanceof ServerPlayerEntity sp && HELD_PLAYERS.containsKey(sp);
    }

    static ServerPlayerEntity heldBy(StalkerEntity s) {
        for (Map.Entry<ServerPlayerEntity, Grip> e : HELD_PLAYERS.entrySet()) if (e.getValue().stalker == s) return e.getKey();
        return null;
    }

    /** It reached them: takes hold; or a raised shield turns it away, and it is gone. False: it can't. */
    static boolean grab(StalkerEntity stalker, ServerPlayerEntity p) {
        if (!canGrab(p) || held(p) || SkeletonGrip.inUnlikeLike(p)) return false;
        if (SkeletonGrip.shieldBlocks(p, stalker)) {
            p.getWorld().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ITEM_SHIELD_BLOCK, SoundCategory.PLAYERS, 1F, 0.8F + p.getRandom().nextFloat() * 0.4F);
            stalker.vanish();
            return false;
        }
        SkeletonGrip.snatched(p);
        HELD_PLAYERS.put(p, new Grip(stalker, p.getPos()));
        EntityAttributeInstance speed = p.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SLOW_ID) == null) speed.addTemporaryModifier(HELD);
        p.getWorld().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENTITY_ENDERMAN_STARE, SoundCategory.HOSTILE, 0.5F, 0.5F);
        say(p, stalker);
        return true;
    }

    private static void say(ServerPlayerEntity p, StalkerEntity by) {
        p.sendMessage(Text.literal("Held by ").append(by.getName()).append(Text.literal(" - hit it to break free")).formatted(Formatting.GRAY), true);
    }

    private static void release(ServerPlayerEntity p) {
        EntityAttributeInstance speed = p.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SLOW_ID);
        if (p.networkHandler != null && !p.isRemoved()) p.sendMessage(Text.empty(), true);
    }

    /** It is about to vanish: lets go of whoever it had. Returns them, or null. */
    static ServerPlayerEntity letGo(StalkerEntity s) {
        ServerPlayerEntity p = heldBy(s);
        if (p != null) {
            HELD_PLAYERS.remove(p);
            release(p);
        }
        return p;
    }

    /** An Unlike-like has them: the Stalker is gone, and takes them nowhere. */
    public static void snatched(ServerPlayerEntity p) {
        Grip g = HELD_PLAYERS.get(p);
        if (g != null) g.stalker.vanish();
    }

    private static void tick() {
        if (HELD_PLAYERS.isEmpty()) return;
        for (Map.Entry<ServerPlayerEntity, Grip> e : new HashMap<>(HELD_PLAYERS).entrySet()) {
            ServerPlayerEntity p = e.getKey();
            Grip g = e.getValue();
            StalkerEntity s = g.stalker;
            if (HELD_PLAYERS.get(p) != g) continue;
            if (!canGrab(p) || s.isRemoved() || s.getWorld() != p.getWorld() || s.squaredDistanceTo(p) > REACH * REACH) {
                HELD_PLAYERS.remove(p);
                release(p);
                continue;
            }
            if (s.age % 4 == 0) say(p, s);
            Vec3d now = p.getPos();
            if (now.y < g.at.y) g.at = new Vec3d(g.at.x, now.y, g.at.z);
            if (now.squaredDistanceTo(g.at) > 0.04) p.networkHandler.requestTeleport(g.at.x, g.at.y, g.at.z, p.getYaw(), p.getPitch());
            // Skeletons that would grab them give up, and stand by.
            for (SkeletonEntity k : p.getWorld().getEntitiesByClass(SkeletonEntity.class, p.getBoundingBox().expand(4), k -> SkeletonGrip.grabs(k) && k.getTarget() == p)) {
                k.getNavigation().stop();
                k.getMoveControl().moveTo(k.getX(), k.getY(), k.getZ(), 0);
            }
        }
    }
}
