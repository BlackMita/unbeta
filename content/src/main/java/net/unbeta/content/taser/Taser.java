package net.unbeta.content.taser;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LightBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Taser lines and stuns.
 *
 * <p>A line runs from a taser (in a player's hand, or set down: TaserBlockEntity) or from a Taze to a living thing or a
 * copper block. While it holds (the taser stays in hand, within 12 blocks, and the battery lasts) electricity flows:
 * <ul>
 *   <li>the target is stunned (a creeper hit directly becomes charged; a skeleton takes the darts
 *       and nothing happens);</li>
 *   <li>copper blocks carry it: a copper block the darts hit, or any copper block a stunned thing
 *       touches, energizes every copper block joined to it face to face;</li>
 *   <li>anything touching an energized copper block, or touching a stunned thing, is stunned too,
 *       and so on outward.</li>
 * </ul>
 * Stunned things can't move or attack, shake, buzz and glow like a redstone torch. Nothing is
 * ever hurt, and a stunned player can do nothing at all - not even let go of their own taser. Water stops it all: if the holder or the target touches water, nothing happens, and
 * anything standing in water can't be stunned. Skeletons are never stunned and don't pass it on, unless they wear copper
 * chainmail. Everyone near is told of every line, and draws it as a wire (TaserWires).
 */
public final class Taser {

    private Taser() {}

    public static final Identifier BUZZ_ID = new Identifier("unbeta", "taser_buzz");
    public static SoundEvent BUZZ;
    public static Item TASER;
    public static final TagKey<Block> CONDUCTS = TagKey.of(RegistryKeys.BLOCK, new Identifier("unbeta", "conducts_taser"));

    /** Who can never be stunned, beyond skeletons, Creative and Spectator players (Hunger Games adds out players). */
    public static Predicate<Entity> IMMUNE = e -> false;

    static final double REACH = 12.0;          // the darts' range
    static final double SNAP = 12.0;           // the line breaks beyond this
    private static final int MAX_STUNNED = 256;
    private static final int MAX_COPPER = 1024;
    private static final int MAX_BUZZING = 6;   // of a crowd, only so many are heard
    private static final int MAX_COPPER_LIGHTS = 48;
    private static final int GLOW = 7;          // a redstone torch

    /** Every taut line near a player: {from: a thing (and its hand) or a set-down taser, to: a thing or a block}. */
    public static final Identifier WIRES = new Identifier("unbeta", "taser_wires");
    /** How a line's near end is held. */
    public static final int MAIN = 0, OFF = 1, BODY = 2;

    static final class Line {
        final ServerWorld world;
        final Entity target;      // or null
        final BlockPos block;     // or null
        final Hand hand;          // or null: not held in a hand
        final Entity from;        // or null: a taser set down at
        final BlockPos at;

        Line(ServerWorld world, Entity target, BlockPos block, Hand hand, Entity from, BlockPos at) {
            this.world = world;
            this.target = target;
            this.block = block;
            this.hand = hand;
            this.from = from;
            this.at = at;
        }

        Vec3d end() {
            return target != null ? target.getPos().add(0, target.getHeight() * 0.6, 0) : Vec3d.ofCenter(block);
        }

        void write(net.minecraft.network.PacketByteBuf buf) {
            buf.writeBoolean(from != null);
            if (from != null) {
                buf.writeVarInt(from.getId());
                buf.writeByte(hand == null ? BODY : hand == Hand.MAIN_HAND ? MAIN : OFF);
            } else buf.writeBlockPos(at);
            buf.writeBoolean(target != null);
            if (target != null) buf.writeVarInt(target.getId());
            else buf.writeBlockPos(block);
        }
    }

    private static final class Stun {
        Vec3d anchor;
        long last;
        int sound;

        Stun(Vec3d anchor, long last) {
            this.anchor = anchor;
            this.last = last;
        }
    }

    private static final Map<UUID, Line> LINES = new HashMap<>();
    /** Lines of tasers set down and of Tazes: each says so again every tick that its line holds. */
    private static final List<Line> OTHERS = new ArrayList<>();
    /** What each player was last told of the lines about them. */
    private static final Map<UUID, Integer> TOLD = new HashMap<>();
    private static final Map<Entity, Stun> STUNNED = new WeakHashMap<>();
    private static final Map<BlockPos, ServerWorld> LIGHTS = new HashMap<>();

    private static final UUID SLOW_ID = UUID.fromString("0d6c2a41-5d8e-4f0b-b8c4-6a9d1f2e7b33");
    private static final EntityAttributeModifier STILL = new EntityAttributeModifier(SLOW_ID, "Tased", -1.0,
            EntityAttributeModifier.Operation.MULTIPLY_TOTAL);

    public static void register() {
        BUZZ = Registry.register(Registries.SOUND_EVENT, BUZZ_ID, SoundEvent.of(BUZZ_ID));
        TaserBlock.register();
        TASER = Registry.register(Registries.ITEM, new Identifier("unbeta", "taser"),
                new TaserItem(TaserBlock.BLOCK, new Item.Settings().maxDamage(TaserItem.BATTERY_TICKS)));
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> TOLD.remove(h.player.getUuid()));
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(net.minecraft.item.ItemGroups.TOOLS)
                .register(entries -> entries.add(TASER));
        ServerTickEvents.END_SERVER_TICK.register(Taser::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            for (Map.Entry<BlockPos, ServerWorld> e : LIGHTS.entrySet()) unlight(e.getValue(), e.getKey());
            LIGHTS.clear();
            for (Entity e : new ArrayList<>(STUNNED.keySet())) release(e);
            STUNNED.clear();
            LINES.clear();
            OTHERS.clear();
            TOLD.clear();
        });
        // A stunned player can't attack, mine, build or use anything - their own taser included.
        AttackEntityCallback.EVENT.register((p, w, h, e, hit) -> isStunned(p) ? ActionResult.FAIL : ActionResult.PASS);
        AttackBlockCallback.EVENT.register((p, w, h, pos, dir) -> isStunned(p) ? ActionResult.FAIL : ActionResult.PASS);
        UseBlockCallback.EVENT.register((p, w, h, hit) -> isStunned(p) ? ActionResult.FAIL : ActionResult.PASS);
        UseEntityCallback.EVENT.register((p, w, h, e, hit) -> isStunned(p) ? ActionResult.FAIL : ActionResult.PASS);
        UseItemCallback.EVENT.register((p, w, h) -> isStunned(p)
                ? TypedActionResult.fail(p.getStackInHand(h)) : TypedActionResult.pass(p.getStackInHand(h)));
    }

    public static boolean isStunned(Entity e) {
        Stun s = STUNNED.get(e);
        return s != null && e.getWorld().getTime() - s.last <= 1;
    }

    // ------------------------------------------------------------------ firing and letting go

    static void toggle(ServerPlayerEntity p, Hand hand) {
        ServerWorld world = p.getServerWorld();
        if (isStunned(p)) return;   // a stunned holder can't let go: it runs until the battery's flat
        if (LINES.remove(p.getUuid()) != null) {
            world.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLOCK_LEVER_CLICK, SoundCategory.PLAYERS, 0.6F, 0.7F);
            return;
        }
        ItemStack stack = p.getStackInHand(hand);
        if (stack.getDamage() >= stack.getMaxDamage()) {
            p.sendMessage(Text.literal("The taser's battery is flat. Craft it with redstone dust to recharge it.").formatted(Formatting.GRAY), true);
            world.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.6F, 1.6F);
            return;
        }
        Vec3d eye = p.getEyePos();
        Vec3d look = p.getRotationVec(1.0F);
        Vec3d far = eye.add(look.multiply(REACH));
        HitResult blockHit = p.raycast(REACH, 1.0F, false);
        double blockDist = blockHit.getType() == HitResult.Type.MISS ? REACH * REACH : blockHit.getPos().squaredDistanceTo(eye);
        EntityHitResult entityHit = ProjectileUtil.raycast(p, eye, far, p.getBoundingBox().stretch(look.multiply(REACH)).expand(1.0),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != p, blockDist);
        world.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENTITY_FISHING_BOBBER_THROW, SoundCategory.PLAYERS, 0.6F, 1.6F);
        Line line = null;
        if (entityHit != null) {
            line = new Line(world, entityHit.getEntity(), null, hand, p, null);
            if (entityHit.getEntity() instanceof CreeperEntity creeper && !(entityHit.getEntity() instanceof AbstractSkeletonEntity)) charge(creeper);
        } else if (blockHit instanceof BlockHitResult bh && blockHit.getType() == HitResult.Type.BLOCK
                && world.getBlockState(bh.getBlockPos()).isIn(CONDUCTS)) {
            line = new Line(world, null, bh.getBlockPos().toImmutable(), hand, p, null);
        }
        Vec3d end = line != null ? line.end() : (blockHit.getType() == HitResult.Type.MISS ? far : blockHit.getPos());
        if (line == null) {
            sparks(world, handPos(p, hand), end, 10);
            p.sendMessage(Text.literal("The darts didn't catch on anything.").formatted(Formatting.GRAY), true);
            return;
        }
        LINES.put(p.getUuid(), line);
        world.playSound(null, end.x, end.y, end.z, SoundEvents.BLOCK_CHAIN_PLACE, SoundCategory.PLAYERS, 0.8F, 1.4F);
    }

    /** A taser is being set down out of this hand: its line, if it has one, is let go here and returned. */
    static Line handOver(PlayerEntity p, ItemStack stack) {
        Line line = LINES.get(p.getUuid());
        if (line == null || p.getStackInHand(line.hand) != stack) return null;
        return LINES.remove(p.getUuid());
    }

    /** A set-down taser's or a Taze's line, for this tick. */
    static void hold(ServerWorld world, Entity from, BlockPos at, Entity target, BlockPos block) {
        OTHERS.add(new Line(world, target, block, null, from, at));
    }

    static String battery(ItemStack stack) {
        int left = (stack.getMaxDamage() - stack.getDamage()) / 20;
        return "Taser battery: " + left / 60 + ":" + String.format("%02d", left % 60);
    }

    /** A creeper hit by the darts becomes charged, like a lightning strike. */
    private static void charge(CreeperEntity creeper) {
        NbtCompound n = new NbtCompound();
        creeper.writeNbt(n);
        if (n.getBoolean("powered")) return;
        n.putBoolean("powered", true);
        creeper.readNbt(n);
    }

    private static Vec3d handPos(PlayerEntity p, Hand hand) {
        Vec3d look = p.getRotationVec(1.0F);
        Vec3d side = new Vec3d(-look.z, 0, look.x).normalize().multiply(hand == Hand.MAIN_HAND ? 0.35 : -0.35);
        return p.getEyePos().add(look.multiply(0.5)).add(side).add(0, -0.35, 0);
    }

    // ------------------------------------------------------------------ every tick

    private static void tick(MinecraftServer server) {
        if (LINES.isEmpty() && OTHERS.isEmpty() && STUNNED.isEmpty() && LIGHTS.isEmpty() && TOLD.isEmpty()) return;
        Set<Entity> stunnedNow = new LinkedHashSet<>();
        Map<BlockPos, ServerWorld> copperNow = new HashMap<>();
        for (Iterator<Map.Entry<UUID, Line>> it = LINES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Line> en = it.next();
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(en.getKey());
            Line line = en.getValue();
            String broke = broken(p, line);
            if (broke != null) {
                it.remove();
                if (p != null) {
                    p.sendMessage(Text.literal(broke).formatted(Formatting.GRAY), true);
                    line.world.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENTITY_LEASH_KNOT_BREAK, SoundCategory.PLAYERS, 0.7F, 1.5F);
                }
                continue;
            }
            ItemStack stack = p.getStackInHand(line.hand);
            stack.setDamage(Math.min(stack.getMaxDamage(), stack.getDamage() + 1));   // the battery drains while the line is on
            long now = line.world.getTime();
            if (now % 20 == 0) {
                p.sendMessage(Text.literal(battery(stack)).formatted(Formatting.YELLOW), true);
            }
            // Water shorts it out: nothing happens while the holder or the target is wet.
            if (p.isTouchingWater() || (line.target != null && line.target.isTouchingWater())) continue;
            flow(line, stunnedNow, copperNow);
        }
        for (Line line : OTHERS) {
            if (line.target != null && (line.target.isTouchingWater() || !line.target.isAlive())) continue;
            flow(line, stunnedNow, copperNow);
        }
        tell(server);
        OTHERS.clear();
        buzzing = 0;
        for (Entity e : stunnedNow) stun(e);
        // Release whatever wasn't stunned this tick.
        for (Iterator<Map.Entry<Entity, Stun>> it = STUNNED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Entity, Stun> en = it.next();
            if (!stunnedNow.contains(en.getKey())) {
                release(en.getKey());
                it.remove();
            }
        }
        glow(stunnedNow, copperNow);
    }

    /** Tells each player of the lines near them, whenever those change. */
    private static void tell(MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            List<Line> near = new ArrayList<>();
            for (Line l : LINES.values()) if (sees(p, l)) near.add(l);
            for (Line l : OTHERS) if (sees(p, l)) near.add(l);
            Integer told = TOLD.get(p.getUuid());
            if (near.isEmpty() && told == null) continue;
            net.minecraft.network.PacketByteBuf buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            buf.writeVarInt(near.size());
            for (Line l : near) l.write(buf);
            int is = buf.hashCode();
            if (told != null && told == is) continue;
            if (near.isEmpty()) TOLD.remove(p.getUuid());
            else TOLD.put(p.getUuid(), is);
            if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p, WIRES)) net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p, WIRES, buf);
        }
    }

    private static boolean sees(ServerPlayerEntity p, Line l) {
        return p.getWorld() == l.world && l.end().squaredDistanceTo(p.getPos()) < 96 * 96;
    }

    private static int buzzing;

    private static String broken(ServerPlayerEntity p, Line line) {
        if (p == null || !p.isAlive() || p.getServerWorld() != line.world) return "The taser line broke.";
        ItemStack stack = p.getStackInHand(line.hand);
        if (!stack.isOf(TASER)) return "You let go of the taser: the line broke.";
        if (stack.getDamage() >= stack.getMaxDamage()) return "The taser's battery ran flat.";
        if (line.target != null) {
            if (!line.target.isAlive() || line.target.isRemoved() || line.target.getWorld() != line.world) return "The taser line broke.";
            if (line.target.squaredDistanceTo(p) > SNAP * SNAP) return "Too far: the taser line snapped.";
        } else {
            if (!line.world.getBlockState(line.block).isIn(CONDUCTS)) return "The taser line broke.";
            if (Vec3d.ofCenter(line.block).squaredDistanceTo(p.getPos()) > SNAP * SNAP) return "Too far: the taser line snapped.";
        }
        return null;
    }

    private static boolean stunnable(Entity e) {
        if (!(e instanceof LivingEntity living) || !e.isAlive()) return false;
        // A skeleton has nothing to carry the charge, unless it wears copper chainmail.
        if (e instanceof AbstractSkeletonEntity && !net.unbeta.content.chainmail.CopperChainmail.wearsCopper(living)) return false;
        if (e instanceof PlayerEntity pl && (pl.isCreative() || pl.isSpectator())) return false;
        if (e.isTouchingWater() || e instanceof TazeEntity) return false;
        return !IMMUNE.test(e);
    }

    /** Electricity spreads out from the line: through touching things and joined copper. */
    private static void flow(Line line, Set<Entity> stunned, Map<BlockPos, ServerWorld> copper) {
        ServerWorld w = line.world;
        ArrayDeque<Entity> things = new ArrayDeque<>();
        ArrayDeque<BlockPos> blocks = new ArrayDeque<>();
        if (line.target != null) {
            if (stunnable(line.target) && stunned.add(line.target)) things.add(line.target);
        } else {
            if (!copper.containsKey(line.block)) energize(w, line.block, copper, blocks);
        }
        int guard = 0;
        while ((!things.isEmpty() || !blocks.isEmpty()) && guard++ < 4096) {
            if (!things.isEmpty()) {
                Entity e = things.poll();
                Box box = e.getBoundingBox().expand(0.05);
                // copper it touches
                for (BlockPos pos : BlockPos.iterate(BlockPos.ofFloored(box.minX, box.minY, box.minZ), BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ))) {
                    if (!copper.containsKey(pos) && w.getBlockState(pos).isIn(CONDUCTS)) energize(w, pos.toImmutable(), copper, blocks);
                }
                // a minecart (or body) with copper in it that it touches: the charge goes through that, and along
                // copper chains to every cart linked to it
                for (Entity c : w.getOtherEntities(e, box, net.unbeta.content.cart.CartLoad::conducts)) {
                    for (Entity cart : chargedCarts(w, c)) {
                        if (stunned.size() >= MAX_STUNNED) break;
                        for (Entity o : cart.getPassengerList()) if (stunnable(o) && stunned.add(o)) things.add(o);
                        for (Entity o : w.getOtherEntities(cart, cart.getBoundingBox().expand(0.05), Taser::stunnable)) {
                            if (stunned.size() >= MAX_STUNNED) break;
                            if (stunned.add(o)) things.add(o);
                        }
                    }
                }
                // things it touches
                if (stunned.size() < MAX_STUNNED) {
                    for (Entity o : w.getOtherEntities(e, box, Taser::stunnable)) {
                        if (stunned.size() >= MAX_STUNNED) break;
                        if (stunned.add(o)) things.add(o);
                    }
                }
            } else {
                // All the copper just reached, together: whoever is about it and touches any of it.
                Set<BlockPos> live = new HashSet<>(blocks);
                blocks.clear();
                int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
                for (BlockPos p : live) {
                    x0 = Math.min(x0, p.getX());
                    y0 = Math.min(y0, p.getY());
                    z0 = Math.min(z0, p.getZ());
                    x1 = Math.max(x1, p.getX());
                    y1 = Math.max(y1, p.getY());
                    z1 = Math.max(z1, p.getZ());
                }
                for (Entity o : w.getOtherEntities(null, new Box(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1).expand(0.05), Taser::stunnable)) {
                    if (stunned.size() >= MAX_STUNNED) break;
                    if (!stunned.contains(o) && touches(o, live)) {
                        stunned.add(o);
                        things.add(o);
                    }
                }
            }
        }
    }

    private static boolean touches(Entity e, Set<BlockPos> live) {
        Box box = e.getBoundingBox().expand(0.05);
        for (BlockPos p : BlockPos.iterate(BlockPos.ofFloored(box.minX, box.minY, box.minZ), BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ))) {
            if (live.contains(p)) return true;
        }
        return false;
    }

    /** A charged minecart (or body) with copper in it, and every minecart joined to it by copper chains. */
    private static List<Entity> chargedCarts(ServerWorld w, Entity start) {
        List<Entity> out = new java.util.ArrayList<>();
        out.add(start);
        if (!(start instanceof net.minecraft.entity.vehicle.AbstractMinecartEntity)) return out;
        java.util.Set<java.util.UUID> seen = new java.util.HashSet<>();
        seen.add(start.getUuid());
        ArrayDeque<Entity> q = new ArrayDeque<>();
        q.add(start);
        while (!q.isEmpty() && out.size() < 64) {
            Entity c = q.poll();
            if (!(c instanceof net.unbeta.content.train.TrainCart t)) continue;
            for (int slot = 0; slot < 2; slot++) {
                java.util.UUID id = t.unbeta_link(slot);
                if (id == null || t.unbeta_linkType(slot) != net.unbeta.content.train.TrainCart.COPPER || !seen.add(id)) continue;
                Entity n = w.getEntity(id);
                if (n != null) {
                    out.add(n);
                    q.add(n);
                }
            }
        }
        return out;
    }

    /** Every copper block joined face to face with this one carries the current. */
    private static void energize(ServerWorld w, BlockPos start, Map<BlockPos, ServerWorld> copper, ArrayDeque<BlockPos> out) {
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(start);
        copper.put(start, w);
        out.add(start);
        while (!q.isEmpty() && copper.size() < MAX_COPPER) {
            BlockPos p = q.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.offset(d);
                if (copper.containsKey(n)) continue;
                BlockState st = w.getBlockState(n);
                if (st.isIn(CONDUCTS)) {
                    copper.put(n, w);
                    q.add(n);
                    out.add(n);
                }
            }
        }
    }

    // ------------------------------------------------------------------ being stunned

    private static void stun(Entity e) {
        ServerWorld w = (ServerWorld) e.getWorld();
        long now = w.getTime();
        Stun s = STUNNED.get(e);
        if (s == null) {
            s = new Stun(e.getPos(), now);
            STUNNED.put(e, s);
            if (e instanceof LivingEntity le) {
                EntityAttributeInstance speed = le.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
                if (speed != null && speed.getModifier(SLOW_ID) == null) speed.addTemporaryModifier(STILL);
            }
        }
        s.last = now;
        // Gravity still works: a stunned thing falls. Only walking and jumping are stopped.
        if (e.getY() < s.anchor.y) s.anchor = new Vec3d(s.anchor.x, e.getY(), s.anchor.z);
        if (e instanceof CreeperEntity c) c.setFuseSpeed(-1);
        if (e instanceof ServerPlayerEntity p) {
            // Held in place: no walking and no jumping (any step or hop is put straight back), but free to fall.
            double dx = p.getX() - s.anchor.x, dz = p.getZ() - s.anchor.z;
            if (dx * dx + dz * dz > 0.0025 || p.getY() > s.anchor.y + 0.05) {
                p.networkHandler.requestTeleport(s.anchor.x, Math.min(p.getY(), s.anchor.y), s.anchor.z, p.getYaw(), p.getPitch());
            }
            if (now % 10 == 0) p.sendMessage(Text.literal("Stunned!").formatted(Formatting.YELLOW), true);
        } else {
            // Shake in place.
            double j = 0.045;
            e.setVelocity(0, Math.min(0, e.getVelocity().y), 0);   // no walking or jumping, but gravity still pulls
            e.refreshPositionAfterTeleport(s.anchor.x + (w.random.nextDouble() - 0.5) * j * 2, e.getY(), s.anchor.z + (w.random.nextDouble() - 0.5) * j * 2);
            if (e instanceof MobEntity m) m.getNavigation().stop();
        }
        if (now % 3 == 0) {
            w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ(), 2,
                    e.getWidth() * 0.4, e.getHeight() * 0.35, e.getWidth() * 0.4, 0.05);
        }
        if (s.sound-- <= 0) {
            s.sound = 10;   // the buzz is half a second long: keep it going
            if (buzzing++ < MAX_BUZZING) w.playSound(null, e.getX(), e.getY(), e.getZ(), BUZZ, SoundCategory.NEUTRAL, 0.6F, 0.9F + w.random.nextFloat() * 0.2F);
        }
    }

    private static void release(Entity e) {
        if (e instanceof LivingEntity le) {
            EntityAttributeInstance speed = le.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
            if (speed != null) speed.removeModifier(SLOW_ID);
        }
        if (e instanceof ServerPlayerEntity p) p.sendMessage(Text.empty(), true);
    }

    static void sparks(ServerWorld w, Vec3d from, Vec3d to, int n) {
        for (int i = 1; i <= n; i++) {
            Vec3d p = from.lerp(to, i / (double) (n + 1));
            w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
        }
    }

    // ------------------------------------------------------------------ the glow (a redstone torch's worth)

    private static void glow(Set<Entity> stunned, Map<BlockPos, ServerWorld> copper) {
        Map<BlockPos, ServerWorld> want = new HashMap<>();
        for (Entity e : stunned) {
            ServerWorld w = (ServerWorld) e.getWorld();
            BlockPos eyes = BlockPos.ofFloored(e.getEyePos());
            BlockPos at = free(w, eyes) ? eyes : free(w, e.getBlockPos()) ? e.getBlockPos() : null;
            if (at != null) want.put(at, w);
        }
        int n = 0;
        for (Map.Entry<BlockPos, ServerWorld> c : copper.entrySet()) {
            if (n >= MAX_COPPER_LIGHTS) break;
            for (Direction d : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN}) {
                BlockPos at = c.getKey().offset(d);
                if (free(c.getValue(), at)) {
                    want.put(at, c.getValue());
                    n++;
                    break;
                }
            }
        }
        for (Iterator<Map.Entry<BlockPos, ServerWorld>> it = LIGHTS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, ServerWorld> e = it.next();
            if (want.get(e.getKey()) != e.getValue()) {
                unlight(e.getValue(), e.getKey());
                it.remove();
            }
        }
        for (Map.Entry<BlockPos, ServerWorld> e : want.entrySet()) {
            if (LIGHTS.containsKey(e.getKey())) continue;
            e.getValue().setBlockState(e.getKey(), Blocks.LIGHT.getDefaultState().with(LightBlock.LEVEL_15, GLOW), Block.NOTIFY_ALL);
            LIGHTS.put(e.getKey().toImmutable(), e.getValue());
        }
    }

    private static boolean free(ServerWorld w, BlockPos pos) {
        BlockState st = w.getBlockState(pos);
        return st.isAir() || (LIGHTS.containsKey(pos) && st.isOf(Blocks.LIGHT));
    }

    private static void unlight(ServerWorld w, BlockPos pos) {
        BlockState st = w.getBlockState(pos);
        if (st.isOf(Blocks.LIGHT) && st.get(LightBlock.LEVEL_15) == GLOW) w.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
    }
}
