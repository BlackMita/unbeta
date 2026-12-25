package net.unbeta.content.cart;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Unbeta's minecarts, in two parts. The Minecart Chassis (3 iron ingots) runs on rails like any minecart, but is
 * only a flat car: nobody rides in it, but anything standing on it is carried along. The Minecart Body (iron, or
 * wood that wears out) is the box: set down on any block it stays put, and can be sat in, or filled with a chest or
 * a furnace. A body put on a chassis is a minecart (and a chest or furnace minecart, with that cargo).
 *
 * <p>Underneath, a body on a chassis is the game's own minecart, chest minecart or furnace minecart, so trains,
 * chains, boosters and everything else work just as they do for those.
 */
public final class Carts {

    private Carts() {}

    public static final int IRON = 0, WOOD = 1;
    /** A wooden body's durability: it falls apart at this much wear. */
    public static final int WOOD_WEAR = 100;
    /** Blocks a wooden body travels on a chassis for each point of wear (about 3,200 blocks in all). */
    public static final double WEAR_DISTANCE = 32.0;
    /** Wear a wooden body takes each time its cart knocks a creature off the track. */
    public static final int HIT_WEAR = 2;
    /** Of a carried creature's speed, how much it keeps when it steps or jumps off a chassis. */
    public static final double KEEP_SPEED = 1.0;

    public static EntityType<MinecartChassisEntity> CHASSIS;
    public static net.minecraft.screen.ScreenHandlerType<EngineScreenHandler> ENGINE_SCREEN;
    public static EntityType<UnbetaMinecartEntity> CART;
    public static EntityType<UnbetaChestCartEntity> CHEST_CART;
    public static EntityType<UnbetaFurnaceCartEntity> FURNACE_CART;
    public static EntityType<MinecartBodyEntity> BODY;

    public static Item CHASSIS_ITEM, IRON_BODY, WOODEN_BODY;

    private static Identifier id(String path) {
        return new Identifier("unbeta-content", path);
    }

    public static void register() {
        ENGINE_SCREEN = Registry.register(Registries.SCREEN_HANDLER, new Identifier("unbeta-content", "engine"),
                new net.minecraft.screen.ScreenHandlerType<>(EngineScreenHandler::new, net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA_FEATURES));
        CHASSIS = Registry.register(Registries.ENTITY_TYPE, id("minecart_chassis"),
                EntityType.Builder.<MinecartChassisEntity>create(MinecartChassisEntity::new, SpawnGroup.MISC)
                        .setDimensions(0.98F, 0.34375F).maxTrackingRange(8).build("minecart_chassis"));
        CART = Registry.register(Registries.ENTITY_TYPE, id("minecart"),
                EntityType.Builder.<UnbetaMinecartEntity>create(UnbetaMinecartEntity::new, SpawnGroup.MISC)
                        .setDimensions(0.98F, 0.7F).maxTrackingRange(8).build("minecart"));
        CHEST_CART = Registry.register(Registries.ENTITY_TYPE, id("chest_minecart"),
                EntityType.Builder.<UnbetaChestCartEntity>create(UnbetaChestCartEntity::new, SpawnGroup.MISC)
                        .setDimensions(0.98F, 0.7F).maxTrackingRange(8).build("chest_minecart"));
        FURNACE_CART = Registry.register(Registries.ENTITY_TYPE, id("furnace_minecart"),
                EntityType.Builder.<UnbetaFurnaceCartEntity>create(UnbetaFurnaceCartEntity::new, SpawnGroup.MISC)
                        .setDimensions(0.98F, 0.7F).maxTrackingRange(8).build("furnace_minecart"));
        BODY = Registry.register(Registries.ENTITY_TYPE, id("minecart_body"),
                EntityType.Builder.<MinecartBodyEntity>create(MinecartBodyEntity::new, SpawnGroup.MISC)
                        .setDimensions(0.98F, 0.5F).maxTrackingRange(8).build("minecart_body"));

        CHASSIS_ITEM = Registry.register(Registries.ITEM, id("minecart_chassis"), new ChassisItem(new Item.Settings().maxCount(1)));
        IRON_BODY = Registry.register(Registries.ITEM, id("iron_minecart_body"), new BodyItem(IRON, new Item.Settings().maxCount(1)));
        WOODEN_BODY = Registry.register(Registries.ITEM, id("wooden_minecart_body"), new BodyItem(WOOD, new Item.Settings().maxDamage(WOOD_WEAR)));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(e -> {
            e.add(CHASSIS_ITEM);
            e.add(IRON_BODY);
            e.add(WOODEN_BODY);
        });
        // With the other blocks you use, not the redstone ones.
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(e -> {
            e.add(CHASSIS_ITEM);
            e.add(IRON_BODY);
            e.add(WOODEN_BODY);
        });
    }

    // ---- Items ----

    public static Item bodyItem(int material) {
        return material == WOOD ? WOODEN_BODY : IRON_BODY;
    }

    /** A body item as it comes off a cart: a wooden one keeps its wear. */
    public static ItemStack bodyStack(int material, int wear) {
        ItemStack stack = new ItemStack(bodyItem(material));
        if (material == WOOD) stack.setDamage(Math.max(0, Math.min(WOOD_WEAR - 1, wear)));
        return stack;
    }

    public static SoundEvent placeSound(int material) {
        return material == WOOD ? SoundEvents.BLOCK_WOOD_PLACE : SoundEvents.BLOCK_METAL_PLACE;
    }

    // ---- Putting a cart together ----

    /** The cart a body with this cargo makes on a chassis, not yet in the world. */
    static AbstractMinecartEntity make(World world, Cargo cargo) {
        return switch (cargo) {
            case CHEST -> new UnbetaChestCartEntity(CHEST_CART, world);
            case FURNACE -> new UnbetaFurnaceCartEntity(FURNACE_CART, world);
            default -> new UnbetaMinecartEntity(CART, world);
        };
    }

    /**
     * Puts a cart in the place of another (a chassis getting a body, a cart getting cargo): same place, heading and
     * speed, name kept. Its body is {@code material} with {@code wear}; a chest cart gets {@code items}.
     */
    public static AbstractMinecartEntity replace(Entity old, Cargo cargo, int material, int wear, @Nullable Inventory items) {
        World world = old.getWorld();
        AbstractMinecartEntity cart = make(world, cargo);
        cart.refreshPositionAndAngles(old.getX(), old.getY(), old.getZ(), old.getYaw(), old.getPitch());
        cart.setVelocity(old.getVelocity());
        if (old.hasCustomName()) cart.setCustomName(old.getCustomName());
        ((CartBody) cart).unbeta$setMaterial(material);
        ((CartBody) cart).unbeta$setWear(wear);
        if (items != null && cart instanceof Inventory into) {
            for (int i = 0; i < Math.min(items.size(), into.size()); i++) {
                into.setStack(i, items.getStack(i));
                items.setStack(i, ItemStack.EMPTY);
            }
        }
        if (old instanceof LoadHolder from && cart instanceof LoadHolder to) CartLoad.copy(from, to);
        if (cargo == Cargo.CHEST) CartLoad.moveLock(old, cart);
        if (old instanceof LoadHolder from) CartLoad.clearLight(world, from);
        if (old instanceof AbstractMinecartEntity was) moveLinks(was, cart);
        old.discard();
        world.spawnEntity(cart);
        world.playSound(null, cart.getX(), cart.getY(), cart.getZ(), placeSound(material), SoundCategory.NEUTRAL, 1.0F, 1.1F);
        return cart;
    }

    /**
     * A body put on a chassis (the chassis used on it, or the body falling onto it): a minecart, where the chassis was
     * (or where the body is, with none). A furnace in it becomes the minecart's engine: its fuel goes over, and what
     * was cooking (and done) drops out.
     */
    public static void mergeOnto(MinecartBodyEntity body, @Nullable MinecartChassisEntity chassis) {
        World world = body.getWorld();
        Cargo cargo = body.getCargo();
        ItemStack fuel = ItemStack.EMPTY;
        if (cargo == Cargo.FURNACE) {
            body.dropStack(body.furnace().removeStack(0));
            body.dropStack(body.furnace().removeStack(2));
            fuel = body.furnace().removeStack(1);
        }
        AbstractMinecartEntity cart = replace(body, cargo, body.getMaterial(), body.getWear(), cargo == Cargo.CHEST ? body.chestItems() : null);
        if (cart instanceof UnbetaFurnaceCartEntity engine) engine.setFuelStack(fuel);
        if (chassis != null) {
            cart.refreshPositionAndAngles(chassis.getX(), chassis.getY(), chassis.getZ(), chassis.getYaw(), chassis.getPitch());
            cart.setVelocity(chassis.getVelocity());
            if (chassis.hasCustomName() && !cart.hasCustomName()) cart.setCustomName(chassis.getCustomName());
            moveLinks(chassis, cart);
            chassis.discard();
        }
    }

    /**
     * A cart swapped for another (a block or chest put in or taken out, a body worn through): its chains go over to
     * the new one, and its neighbours hold on to that instead.
     */
    public static void moveLinks(AbstractMinecartEntity from, AbstractMinecartEntity to) {
        if (!(from.getWorld() instanceof net.minecraft.server.world.ServerWorld world)) return;
        net.unbeta.content.train.TrainCart a = (net.unbeta.content.train.TrainCart) from, b = (net.unbeta.content.train.TrainCart) to;
        for (int slot = 0; slot < 2; slot++) {
            java.util.UUID other = a.unbeta_link(slot);
            if (other == null) continue;
            int type = a.unbeta_linkType(slot);
            b.unbeta_setLink(slot, other, type);
            a.unbeta_setLink(slot, null, net.unbeta.content.train.TrainCart.NONE);
            if (world.getEntity(other) instanceof net.unbeta.content.train.TrainCart n) {
                int os = n.unbeta_slotOf(from.getUuid());
                if (os >= 0) n.unbeta_setLink(os, to.getUuid(), type);
            }
        }
    }

    // ---- Breaking ----

    /** What a broken cart gives back: its chassis, its body (worn as it was) and its cargo. */
    static void dropParts(Entity cart, int material, int wear, Cargo cargo) {
        if (!cart.getWorld().getGameRules().getBoolean(GameRules.DO_ENTITY_DROPS)) return;
        ItemStack chassis = new ItemStack(CHASSIS_ITEM);
        if (cart.hasCustomName()) chassis.setCustomName(cart.getCustomName());
        cart.dropStack(chassis);
        cart.dropStack(bodyStack(material, wear));
        cart.dropStack(cargo.drop());
    }

    /** A wooden body worn through falls apart: its cargo and passengers spill out, and the chassis rolls on. */
    public static void breakBody(AbstractMinecartEntity cart, Cargo cargo) {
        World world = cart.getWorld();
        if (world.isClient || cart.isRemoved()) return;
        cart.removeAllPassengers();
        if (cart instanceof Inventory items) ItemScatterer.spawn(world, cart, items);
        if (world.getGameRules().getBoolean(GameRules.DO_ENTITY_DROPS)) cart.dropStack(cargo.drop());
        MinecartChassisEntity chassis = new MinecartChassisEntity(CHASSIS, world);
        chassis.refreshPositionAndAngles(cart.getX(), cart.getY(), cart.getZ(), cart.getYaw(), cart.getPitch());
        chassis.setVelocity(cart.getVelocity());
        if (cart.hasCustomName()) chassis.setCustomName(cart.getCustomName());
        if (cart instanceof LoadHolder load) CartLoad.dropAll(cart, load);
        moveLinks(cart, chassis);
        cart.discard();
        world.spawnEntity(chassis);
        world.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.ENTITY_ITEM_BREAK, SoundCategory.NEUTRAL, 1.0F, 0.8F);
        world.playSound(null, cart.getX(), cart.getY(), cart.getZ(), SoundEvents.BLOCK_WOOD_BREAK, SoundCategory.NEUTRAL, 1.0F, 0.7F);
        if (world instanceof ServerWorld server) {
            server.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.getDefaultState()),
                    cart.getX(), cart.getY() + 0.6, cart.getZ(), 40, 0.4, 0.3, 0.4, 0.1);
        }
    }

    /** A wooden body on a moving chassis wears a little with every stretch of track. */
    static void wearByTravel(AbstractMinecartEntity cart, CartBody body, Cargo cargo) {
        if (cart.getWorld().isClient || cart.isRemoved() || body.unbeta$material() != WOOD || CartLoad.lockOf(cart) != null) return;
        double moved = cart.getVelocity().horizontalLength();
        if (moved < 0.01) return;
        double travelled = body.unbeta$travelled() + moved;
        while (travelled >= WEAR_DISTANCE) {
            travelled -= WEAR_DISTANCE;
            body.unbeta$setWear(body.unbeta$wear() + 1);
        }
        body.unbeta$setTravelled(travelled);
        if (body.unbeta$wear() >= WOOD_WEAR) breakBody(cart, cargo);
    }

    public static Cargo cargoOf(Entity cart) {
        if (cart instanceof UnbetaChestCartEntity) return Cargo.CHEST;
        if (cart instanceof UnbetaFurnaceCartEntity) return Cargo.FURNACE;
        return Cargo.NONE;
    }

    // ---- Knocking creatures off the track ----

    /**
     * A moving cart that runs into an animal or monster knocks it off the track, to one side. (An empty minecart
     * still scoops a creature up instead, as it always has.) A wooden body takes a little wear from it.
     */
    public static void knock(AbstractMinecartEntity cart) {
        World world = cart.getWorld();
        Vec3d v = cart.getVelocity();
        double speed = v.horizontalLength();
        if (world.isClient || speed < 0.12) return;
        boolean scoops = cart instanceof MinecartEntity && !(cart instanceof MinecartChassisEntity) && !cart.hasPassengers();
        if (scoops) return;
        Vec3d dir = new Vec3d(v.x, 0.0, v.z).normalize();
        Vec3d side = new Vec3d(-dir.z, 0.0, dir.x);
        double top = cart.getBoundingBox().maxY;
        Box zone = cart.getBoundingBox().expand(0.15, 0.0, 0.15);
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, zone, e -> e.isAlive() && !(e instanceof PlayerEntity)
                && !(e instanceof IronGolemEntity) && !e.hasVehicle() && !cart.hasPassenger(e) && e.hurtTime == 0)) {
            if (cart instanceof MinecartChassisEntity && e.getBoundingBox().minY >= top - 0.1) continue; // riding on top
            double s = Math.signum(e.getPos().subtract(cart.getPos()).dotProduct(side));
            if (s == 0.0) s = (cart.getId() & 1) == 0 ? 1.0 : -1.0;
            double push = 0.3 + speed * 0.5;
            e.damage(world.getDamageSources().generic(), 2.0F);
            e.setVelocity(e.getVelocity().add(side.multiply(s * push)).add(dir.multiply(speed * 0.5)).add(0.0, 0.35, 0.0));
            e.velocityModified = true;
            if (cart instanceof CartBody body && body.unbeta$material() == WOOD && CartLoad.lockOf(cart) == null) {
                body.unbeta$setWear(body.unbeta$wear() + HIT_WEAR);
                if (body.unbeta$wear() >= WOOD_WEAR) {
                    breakBody(cart, cargoOf(cart));
                    return;
                }
            }
        }
    }

    // ---- Riding on a chassis ----

    /** True for the side (game or server) that moves this entity: a player on their own game, the rest on the server. */
    static boolean movesHere(Entity e, World world) {
        if (e instanceof PlayerEntity p) return world.isClient && p.isMainPlayer();
        return !world.isClient;
    }

    /**
     * Carries along whatever stands on a chassis, exactly as the chassis moved this tick, like a moving floor: you only
     * shift on it when you walk. Jumping on the spot keeps you over it (you're carried in the air too, while you're
     * above its deck). Whatever steps or jumps off its edge keeps the chassis's speed.
     */
    static void carry(MinecartChassisEntity chassis, Vec3d before, Box was, Set<Integer> carried, Vec3d[] lastMove) {
        World world = chassis.getWorld();
        Vec3d delta = chassis.getPos().subtract(before);
        double top = was.maxY;
        Box zone = new Box(was.minX, top - 0.15, was.minZ, was.maxX, top + 2.5, was.maxZ);
        java.util.Set<Integer> now = new java.util.HashSet<>();
        for (Entity e : world.getOtherEntities(chassis, zone, e -> !(e instanceof AbstractMinecartEntity) && !(e instanceof MinecartBodyEntity)
                && !e.hasVehicle() && !e.isSpectator() && !e.noClip)) {
            if (!movesHere(e, world)) continue;
            double feet = e.getBoundingBox().minY - top;
            boolean standing = feet > -0.15 && feet < 0.35 && (e.isOnGround() || carried.contains(e.getId()));
            boolean hopping = carried.contains(e.getId()) && feet >= -0.15 && feet < 2.5;   // jumped, still over the deck
            if (!standing && !hopping) continue;
            now.add(e.getId());
            if (delta.lengthSquared() > 1.0E-8) e.move(MovementType.SHULKER_BOX, delta);
        }
        Vec3d last = lastMove[0];
        for (int id : carried) {
            if (now.contains(id)) continue;
            Entity e = world.getEntityById(id);
            if (e == null || !movesHere(e, world) || last == null) continue;
            e.addVelocity(last.x * KEEP_SPEED, 0.0, last.z * KEEP_SPEED);
            e.velocityModified = true;
        }
        carried.clear();
        carried.addAll(now);
        lastMove[0] = delta;
    }

    // ---- Loot and old carts ----

    /** A minecart in any loot is a chassis or a body instead (half each; bodies iron or wooden alike). */
    public static ItemStack swapLoot(ItemStack stack, Random random) {
        if (!stack.isOf(Items.MINECART) || CHASSIS_ITEM == null) return stack;
        int roll = random.nextInt(4);
        Item item = roll < 2 ? CHASSIS_ITEM : roll == 2 ? IRON_BODY : WOODEN_BODY;
        ItemStack out = new ItemStack(item, Math.min(stack.getCount(), item.getMaxCount()));
        if (item == WOODEN_BODY) out.setDamage(random.nextInt(WOOD_WEAR / 2));
        return out;
    }

    /** What an old-style minecart gives back when broken: a chassis and an iron body, and its block, or null. */
    public static ItemStack @Nullable [] oldCartParts(ItemStack stack) {
        if (CHASSIS_ITEM == null) return null;
        ItemStack block;
        if (stack.isOf(Items.MINECART)) block = ItemStack.EMPTY;
        else if (stack.isOf(Items.CHEST_MINECART)) block = new ItemStack(Items.CHEST);
        else if (stack.isOf(Items.FURNACE_MINECART)) block = new ItemStack(Items.FURNACE);
        else if (stack.isOf(Items.HOPPER_MINECART)) block = new ItemStack(Items.HOPPER);
        else if (stack.isOf(Items.TNT_MINECART)) block = new ItemStack(Items.TNT);
        else return null;
        return new ItemStack[] {new ItemStack(CHASSIS_ITEM), new ItemStack(IRON_BODY), block};
    }
}
