package net.unbeta.content.cart;

import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.AbstractSkullBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.JukeboxBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.LightBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.Waterloggable;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.MusicDiscItem;
import net.minecraft.network.packet.s2c.play.StopSoundS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.World;
import net.unbeta.content.bucket.BucketItems;
import net.unbeta.content.heatediron.HeatedIron;
import net.unbeta.content.lockey.LockeyItem;
import net.unbeta.content.lockey.LockeyMessages;
import net.unbeta.content.lockey.LockeyRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * What a Minecart Body can carry, and what it does while carried.
 *
 * <p>One block: any full-size block, or a sign, slab, stair, lantern or head (not fences, torches, beds, doors,
 * ladders, rails, carpets, plants, buttons and the like; not TNT, which would be a TNT minecart, gone from Unbeta;
 * not blocks that keep things inside them, except chests, furnaces and jukeboxes). Or one bucketful of water, lava
 * (an iron body only) or milk, poured in and taken back out with any bucket.
 *
 * <p>A carried block keeps what it does where that makes sense: it gives light as it goes (a lit Jack o'Lantern,
 * glowstone, lava), a Block of Gold keeps zombies away, a sponge soaks up the water it passes (once, then it's wet),
 * a Block of Iron the lava it passes (once: then it's a Heated Iron Block, cooling back over three minutes), a
 * copper block carries a taser's shock along copper chains to the rest of its train, and a jukebox plays its disc.
 *
 * <p>Sneak and right-click a body with a block in it to knock the block out towards you (with a jukebox's disc, a
 * chest's contents); broken, a body gives them back too. A chest locked with a Lockey stays put: it can't be knocked
 * out or opened (you're told where its key is), and the minecart (or body) can't be broken at all.
 */
public final class CartLoad {

    private CartLoad() {}

    public static final int NONE = 0, WATER = 1, LAVA = 2, MILK = 3;

    // ------------------------------------------------------------------ which blocks

    /** Can this block ride in a body? */
    public static boolean allowed(BlockState state) {
        Block b = state.getBlock();
        if (state.isAir() || b instanceof FluidBlock || b == Blocks.TNT) return false;
        if (b == Blocks.CHEST || b == Blocks.FURNACE || b == Blocks.JUKEBOX || b == Blocks.BELL) return true;
        if (b instanceof AbstractSignBlock || b instanceof AbstractSkullBlock) return true;
        if (state.hasBlockEntity()) return false;
        if (b instanceof SlabBlock || b instanceof StairsBlock || b instanceof LanternBlock) return true;
        net.minecraft.util.Identifier id = Registries.BLOCK.getId(b);
        if (id.getNamespace().equals("unbeta-content") && id.getPath().contains("heavy_core")) return false;
        return state.isFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
    }

    /** The block a held item would put in a body, or null. */
    public static @Nullable BlockState blockFor(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem bi)) return null;
        BlockState state = bi.getBlock().getDefaultState();
        if (state.contains(Properties.WATERLOGGED)) state = state.with(Properties.WATERLOGGED, false);
        return allowed(state) ? state : null;
    }

    // ------------------------------------------------------------------ liquids and buckets

    private static Item[] row(Item empty) {
        if (empty == Items.BUCKET) return new Item[] {Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.MILK_BUCKET};
        if (empty == BucketItems.WOOD_BUCKET) return new Item[] {BucketItems.WOOD_BUCKET, BucketItems.WOOD_WATER_BUCKET, BucketItems.WOOD_LAVA_BUCKET, BucketItems.WOOD_MILK_BUCKET};
        if (empty == BucketItems.COPPER_BUCKET) return new Item[] {BucketItems.COPPER_BUCKET, BucketItems.COPPER_WATER_BUCKET, BucketItems.COPPER_LAVA_BUCKET, BucketItems.COPPER_MILK_BUCKET};
        return null;
    }

    private static Item[][] rows() {
        return new Item[][] {row(Items.BUCKET), row(BucketItems.WOOD_BUCKET), row(BucketItems.COPPER_BUCKET)};
    }

    /** What liquid a full bucket holds (NONE if it isn't one), and the empty bucket it leaves. */
    public static int liquidOf(Item item) {
        for (Item[] r : rows()) for (int l = WATER; l <= MILK; l++) if (r[l] == item) return l;
        return NONE;
    }

    private static @Nullable Item emptyOf(Item full) {
        for (Item[] r : rows()) for (int l = WATER; l <= MILK; l++) if (r[l] == full) return r[0];
        return null;
    }

    private static boolean isEmptyBucket(Item item) {
        return row(item) != null;
    }

    // ------------------------------------------------------------------ using a body

    /**
     * A player's right-click on something holding a load: knocking the block out (sneaking), loading a block or a
     * liquid, taking the liquid out, and a jukebox's discs. Null when none of that applies (the caller goes on).
     */
    public static @Nullable ActionResult use(Entity holder, LoadHolder load, int material, PlayerEntity player, Hand hand) {
        World world = holder.getWorld();
        ItemStack stack = player.getStackInHand(hand);
        boolean creative = player.getAbilities().creativeMode;
        if (player.shouldCancelInteraction()) {
            if (load.unbeta$block().isAir()) return null;
            if (!world.isClient) dislodge(holder, load, player);
            return ActionResult.success(world.isClient);
        }
        // Liquids: pour in from a full bucket, or fill an empty bucket from it.
        int pour = liquidOf(stack.getItem());
        if (pour != NONE && !load.unbeta$loaded() && !holder.hasPassengers()) {
            if (pour == LAVA && material == Carts.WOOD) {
                if (!world.isClient) player.sendMessage(Text.literal("A wooden body would burn.").formatted(Formatting.GOLD), true);
                return ActionResult.FAIL;
            }
            if (!world.isClient) {
                load.unbeta$setLiquid(pour);
                world.playSound(null, holder.getX(), holder.getY(), holder.getZ(),
                        pour == LAVA ? SoundEvents.ITEM_BUCKET_EMPTY_LAVA : SoundEvents.ITEM_BUCKET_EMPTY, SoundCategory.BLOCKS, 1.0F, 1.0F);
                if (!creative) player.setStackInHand(hand, new ItemStack(emptyOf(stack.getItem())));
            }
            return ActionResult.success(world.isClient);
        }
        if (isEmptyBucket(stack.getItem()) && load.unbeta$liquid() != NONE) {
            if (!world.isClient) {
                int liquid = load.unbeta$liquid();
                ItemStack full = new ItemStack(row(stack.getItem())[liquid]);
                load.unbeta$setLiquid(NONE);
                world.playSound(null, holder.getX(), holder.getY(), holder.getZ(),
                        liquid == LAVA ? SoundEvents.ITEM_BUCKET_FILL_LAVA : SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
                if (creative) {
                    if (!player.getInventory().contains(full)) player.getInventory().insertStack(full);
                } else {
                    stack.decrement(1);
                    if (stack.isEmpty()) player.setStackInHand(hand, full);
                    else if (!player.getInventory().insertStack(full)) player.dropItem(full, false);
                }
            }
            return ActionResult.success(world.isClient);
        }
        // A jukebox: a disc in, or the disc out.
        if (load.unbeta$block().isOf(Blocks.JUKEBOX)) {
            if (!load.unbeta$record().isEmpty()) {
                if (!world.isClient) ejectRecord(holder, load, player);
                return ActionResult.success(world.isClient);
            }
            if (stack.getItem() instanceof MusicDiscItem disc) {
                if (!world.isClient) {
                    load.unbeta$setRecord(stack.copyWithCount(1));
                    if (!creative) stack.decrement(1);
                    world.playSoundFromEntity(null, holder, disc.getSound(), SoundCategory.RECORDS, 4.0F, 1.0F);
                    for (PlayerEntity near : world.getPlayers()) {
                        if (near.squaredDistanceTo(holder) < 64 * 64) near.sendMessage(Text.translatable("record.nowPlaying", disc.getDescription()), true);
                    }
                }
                return ActionResult.success(world.isClient);
            }
        }
        return null;
    }

    /** Puts a block in an empty body; true if it went in. */
    public static boolean load(Entity holder, LoadHolder load, BlockState state) {
        if (load.unbeta$loaded() || holder.hasPassengers()) return false;
        load.unbeta$setBlock(state);
        holder.getWorld().playSound(null, holder.getX(), holder.getY(), holder.getZ(), state.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 1.0F, 0.9F);
        return true;
    }

    /** The block, as an item (a heated iron block keeps its heat). */
    private static ItemStack itemOf(World world, LoadHolder load) {
        BlockState state = load.unbeta$block();
        ItemStack stack = new ItemStack(state.getBlock().asItem());
        if (state.isOf(HeatedIron.BLOCK) && load.unbeta$timer() > 0) stack.getOrCreateNbt().putLong(HeatedIron.KEY, world.getTime() + load.unbeta$timer());
        return stack;
    }

    /** Sneak-click: the block (and a jukebox's disc) jumps out towards the player. */
    public static void dislodge(Entity holder, LoadHolder load, PlayerEntity player) {
        World world = holder.getWorld();
        ItemStack block = itemOf(world, load);
        ItemStack record = load.unbeta$record();
        stopRecord(holder, load);
        load.unbeta$setRecord(ItemStack.EMPTY);
        world.playSound(null, holder.getX(), holder.getY(), holder.getZ(), load.unbeta$block().getSoundGroup().getBreakSound(), SoundCategory.BLOCKS, 1.0F, 1.0F);
        load.unbeta$setBlock(Blocks.AIR.getDefaultState());
        load.unbeta$setTimer(0);
        clearLight(world, load);
        toss(holder, player, block);
        toss(holder, player, record);
    }

    /** An item thrown out of a body towards a player. */
    public static void toss(Entity holder, PlayerEntity player, ItemStack stack) {
        if (stack.isEmpty()) return;
        World world = holder.getWorld();
        ItemEntity item = new ItemEntity(world, holder.getX(), holder.getY() + 0.8, holder.getZ(), stack);
        Vec3d to = player.getPos().subtract(holder.getPos());
        Vec3d flat = new Vec3d(to.x, 0, to.z);
        if (flat.lengthSquared() > 1.0E-4) flat = flat.normalize();
        item.setVelocity(flat.x * 0.25, 0.25, flat.z * 0.25);
        item.setToDefaultPickupDelay();
        world.spawnEntity(item);
    }

    private static void ejectRecord(Entity holder, LoadHolder load, PlayerEntity player) {
        ItemStack record = load.unbeta$record();
        stopRecord(holder, load);
        load.unbeta$setRecord(ItemStack.EMPTY);
        toss(holder, player, record);
    }

    /** Stops a jukebox's music for everyone near. */
    public static void stopRecord(Entity holder, LoadHolder load) {
        if (!(load.unbeta$record().getItem() instanceof MusicDiscItem disc) || !(holder.getWorld() instanceof ServerWorld world)) return;
        StopSoundS2CPacket stop = new StopSoundS2CPacket(disc.getSound().getId(), SoundCategory.RECORDS);
        for (ServerPlayerEntity p : world.getPlayers()) if (p.squaredDistanceTo(holder) < 96 * 96) p.networkHandler.sendPacket(stop);
    }

    /** Broken: what it held comes back (the block, a disc). The liquid is lost. */
    public static void dropAll(Entity holder, LoadHolder load) {
        World world = holder.getWorld();
        stopRecord(holder, load);
        clearLight(world, load);
        if (!load.unbeta$block().isAir()) holder.dropStack(itemOf(world, load));
        if (!load.unbeta$record().isEmpty()) holder.dropStack(load.unbeta$record());
        load.unbeta$setRecord(ItemStack.EMPTY);
        load.unbeta$setBlock(Blocks.AIR.getDefaultState());
    }

    /** Copies a load from one holder to another (a body put on a chassis, a cart swapped for another). */
    public static void copy(LoadHolder from, LoadHolder to) {
        to.unbeta$setBlock(from.unbeta$block());
        to.unbeta$setLiquid(from.unbeta$liquid());
        to.unbeta$setRecord(from.unbeta$record());
        to.unbeta$setTimer(from.unbeta$timer());
        from.unbeta$setRecord(ItemStack.EMPTY);
    }

    // ------------------------------------------------------------------ while carried

    /** Bodies and carts carrying a Block of Gold (the gold ward checks these as well as placed gold). */
    public static final Set<Entity> GOLD = Collections.newSetFromMap(new WeakHashMap<>());

    /** Each tick on the server: light, gold, soaking things up, cooling. */
    /** For a bell riding along: [ticks spent falling, 1 if a plain rail has re-armed it]. */
    private static final java.util.Map<Entity, int[]> BELLS = new java.util.WeakHashMap<>();

    /**
     * A bell in a body or minecart rings when it lands after a fall, and (on a chassis) once as it runs over any rail
     * that isn't a plain one, such as a powered rail. It rings again only after a plain rail.
     */
    private static void bell(ServerWorld world, Entity holder) {
        int[] b = BELLS.computeIfAbsent(holder, h -> new int[] {0, 1});
        BlockState rail = Blocks.AIR.getDefaultState();
        if (holder instanceof net.minecraft.entity.vehicle.AbstractMinecartEntity) {
            rail = world.getBlockState(holder.getBlockPos());
            if (!(rail.getBlock() instanceof net.minecraft.block.AbstractRailBlock)) rail = world.getBlockState(holder.getBlockPos().down());
        }
        boolean onRail = rail.getBlock() instanceof net.minecraft.block.AbstractRailBlock;
        boolean down = holder.isOnGround() || onRail;
        if (!down && holder.getVelocity().y < -0.08) b[0]++;
        else if (down) {
            if (b[0] >= 4) ring(world, holder);
            b[0] = 0;
        }
        if (onRail) {
            if (rail.isOf(Blocks.RAIL)) b[1] = 1;
            else if (b[1] == 1) {
                b[1] = 0;
                ring(world, holder);
            }
        }
    }

    private static void ring(ServerWorld world, Entity holder) {
        world.playSound(null, holder.getX(), holder.getY() + 0.6, holder.getZ(), SoundEvents.BLOCK_BELL_USE, SoundCategory.BLOCKS, 2.0F, 1.0F);
        world.emitGameEvent(holder, net.minecraft.world.event.GameEvent.BLOCK_CHANGE, holder.getPos());
    }

    public static void tick(Entity holder, LoadHolder load) {
        if (!(holder.getWorld() instanceof ServerWorld world)) return;
        BlockState state = load.unbeta$block();
        if (state.isOf(Blocks.BELL)) bell(world, holder);
        else BELLS.remove(holder);
        if (state.isOf(Blocks.GOLD_BLOCK)) GOLD.add(holder);
        else GOLD.remove(holder);
        if (state.isOf(Blocks.SPONGE) && holder.age % 2 == 0 && near(world, holder, true) && soak(world, holder, true, 6, 64)) {
            load.unbeta$setBlock(Blocks.WET_SPONGE.getDefaultState());
            world.playSound(null, holder.getBlockPos(), SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1.0F, 0.8F);
        }
        if (state.isOf(Blocks.IRON_BLOCK) && holder.age % 2 == 0 && near(world, holder, false) && soak(world, holder, false, 5, 65)) {
            load.unbeta$setBlock(HeatedIron.BLOCK.getDefaultState());
            load.unbeta$setTimer((int) HeatedIron.MAX_HEAT);
            world.playSound(null, holder.getBlockPos(), SoundEvents.BLOCK_LAVA_EXTINGUISH, SoundCategory.BLOCKS, 1.0F, 0.8F);
        }
        if (state.isOf(HeatedIron.BLOCK)) {
            int t = load.unbeta$timer() - 1;
            load.unbeta$setTimer(Math.max(0, t));
            if (t <= 0) load.unbeta$setBlock(Blocks.IRON_BLOCK.getDefaultState());
        }
        glow(world, holder, load);
    }

    /** Is there water (or lava) right beside it? */
    private static boolean near(ServerWorld world, Entity holder, boolean water) {
        BlockPos c = holder.getBlockPos();
        for (BlockPos p : BlockPos.iterate(c.add(-1, -1, -1), c.add(1, 1, 1))) {
            if (world.getFluidState(p).isIn(water ? FluidTags.WATER : FluidTags.LAVA)) return true;
        }
        return false;
    }

    /** Soaks up the water (or lava) joined to it, as a placed sponge (or iron block) would. True if it took any. */
    private static boolean soak(ServerWorld world, Entity holder, boolean water, int reach, int most) {
        BlockPos c = holder.getBlockPos();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos p : BlockPos.iterate(c.add(-1, -1, -1), c.add(1, 1, 1))) {
            if (world.getFluidState(p).isIn(water ? FluidTags.WATER : FluidTags.LAVA) && seen.add(p.toImmutable())) q.add(p.toImmutable());
        }
        int taken = 0;
        while (!q.isEmpty() && taken < most) {
            BlockPos p = q.poll();
            if (p.getManhattanDistance(c) > reach) continue;
            BlockState st = world.getBlockState(p);
            if (st.getBlock() instanceof Waterloggable && st.contains(Properties.WATERLOGGED) && st.get(Properties.WATERLOGGED)) {
                world.setBlockState(p, st.with(Properties.WATERLOGGED, false), Block.NOTIFY_ALL);
            } else if (world.getFluidState(p).isIn(water ? FluidTags.WATER : FluidTags.LAVA)) {
                world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
            } else {
                continue;
            }
            taken++;
            for (Direction d : Direction.values()) {
                BlockPos n = p.offset(d);
                if (seen.add(n) && world.getFluidState(n).isIn(water ? FluidTags.WATER : FluidTags.LAVA)) q.add(n);
            }
        }
        return taken > 0;
    }

    /** How bright what it carries is. */
    public static int light(LoadHolder load) {
        int l = load.unbeta$block().getLuminance();
        if (load.unbeta$liquid() == LAVA) l = 15;
        return l;
    }

    /** Keeps an invisible light block where it is, as bright as its load, following it about. */
    private static void glow(ServerWorld world, Entity holder, LoadHolder load) {
        int level = light(load);
        BlockPos old = load.unbeta$lightPos();
        if (level <= 0) {
            clearLight(world, load);
            return;
        }
        BlockPos at = null;
        for (BlockPos p : new BlockPos[] {holder.getBlockPos(), holder.getBlockPos().up()}) {
            BlockState st = world.getBlockState(p);
            if (p.equals(old) || st.isAir()) {
                at = p;
                break;
            }
        }
        if (at != null && at.equals(old) && world.getBlockState(at).isOf(Blocks.LIGHT) && world.getBlockState(at).get(LightBlock.LEVEL_15) == level) return;
        clearLight(world, load);
        if (at == null) return;
        world.setBlockState(at, Blocks.LIGHT.getDefaultState().with(LightBlock.LEVEL_15, level), Block.NOTIFY_ALL);
        load.unbeta$setLightPos(at.toImmutable());
    }

    /** Takes its light block away. */
    public static void clearLight(World world, LoadHolder load) {
        BlockPos old = load.unbeta$lightPos();
        if (old == null) return;
        if (!world.isClient && world.isChunkLoaded(old) && world.getBlockState(old).isOf(Blocks.LIGHT)) {
            world.setBlockState(old, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        }
        load.unbeta$setLightPos(null);
    }

    /** A copper block in it: a taser's charge passes through. */
    public static boolean conducts(Entity e) {
        return e instanceof LoadHolder load && load.unbeta$block().isIn(net.unbeta.content.taser.Taser.CONDUCTS);
    }

    // ------------------------------------------------------------------ Lockey

    private static final String LOCK_PREFIX = "unbeta_cart_lock:";

    /** The Lockey that locked the chest in this body or minecart, or null. */
    public static @Nullable UUID lockOf(Entity e) {
        for (String tag : e.getCommandTags()) {
            if (!tag.startsWith(LOCK_PREFIX)) continue;
            try {
                return UUID.fromString(tag.substring(LOCK_PREFIX.length()));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * A right-click on something with a chest in it, before it opens: a fresh Lockey locks it, its own Lockey
     * unlocks it, and anyone else is refused and told where the key is. Null if it may open.
     */
    public static @Nullable ActionResult chestUse(Entity holder, PlayerEntity player, Hand hand) {
        World world = holder.getWorld();
        ItemStack held = player.getStackInHand(hand);
        UUID owner = lockOf(holder);
        boolean lockey = LockeyItem.isLockey(held);
        if (world.isClient) return lockey || owner != null ? ActionResult.SUCCESS : null;
        ServerWorld sw = (ServerWorld) world;
        if (owner == null) {
            if (!lockey || LockeyItem.isBound(held)) return null;
            UUID id = LockeyItem.getOrCreateId(held);
            holder.addCommandTag(LOCK_PREFIX + id);
            LockeyItem.bind(held, holder.getBlockPos());
            sw.playSound(null, holder.getBlockPos(), LockeyRegistry.CHEST_LOCKED, SoundCategory.BLOCKS, 0.8F, 1.0F);
            return ActionResult.SUCCESS;
        }
        if (lockey && owner.equals(LockeyItem.getId(held))) {
            holder.removeScoreboardTag(LOCK_PREFIX + owner);
            LockeyItem.unbind(held);
            sw.playSound(null, holder.getBlockPos(), LockeyRegistry.CHEST_UNLOCKED, SoundCategory.BLOCKS, 0.8F, 1.0F);
            return ActionResult.SUCCESS;
        }
        LockeyMessages.deny(sw, player, holder.getBlockPos(), owner);
        return ActionResult.SUCCESS;
    }

    /** Moves a lock from one entity to its replacement. */
    public static void moveLock(Entity from, Entity to) {
        UUID owner = lockOf(from);
        if (owner != null) to.addCommandTag(LOCK_PREFIX + owner);
    }
}
