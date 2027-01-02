package net.unbeta.content.sawdust;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.registry.FuelRegistry;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CocoaBlock;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FireBlock;
import net.minecraft.block.NetherWartBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Property;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Sawdust: what termites leave of the wood they eat, now and then. Worked into a crop it doubles or triples what the
 * crop gives once ripe; it burns in a furnace as long as a stick; and thrown on anything still hot, or on fire, it
 * flares up again.
 */
public final class Sawdust {

    private Sawdust() {}

    public static Item ITEM;
    /** How often a termite leaves some of a block. */
    public static final float FROM_TERMITE = 0.35F;
    /** How long a creature burns afresh (as long as from standing in fire). */
    private static final int BURN_SECONDS = 8;

    public static void register() {
        ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta", "sawdust"), new Item(new Item.Settings()));
        Integer stick = FuelRegistry.INSTANCE.get(Items.STICK);
        FuelRegistry.INSTANCE.add(ITEM, stick == null ? 100 : stick);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.INGREDIENTS).register(e -> e.add(ITEM));

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (!stack.isOf(ITEM) || player.isSpectator() || !player.getAbilities().allowModifyWorld) return ActionResult.PASS;
            BlockPos pos = hit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (crop(state)) {
                if (!(world instanceof ServerWorld sw)) return ActionResult.SUCCESS;
                if (!Dusted.get(sw).add(pos, sw.random.nextBoolean() ? 2 : 3)) return ActionResult.FAIL;
                puff(sw, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 0.25);
                sw.playSound(null, pos, SoundEvents.BLOCK_SAND_PLACE, SoundCategory.BLOCKS, 0.6F, 1.5F);
                use(player, stack);
                return ActionResult.SUCCESS;
            }
            // The fire itself, if that is what is under the hand or right against the face.
            BlockPos at = hot(state) ? pos : world.getBlockState(pos.offset(hit.getSide())).getBlock() instanceof AbstractFireBlock ? pos.offset(hit.getSide()) : null;
            if (at == null) return ActionResult.PASS;
            if (!(world instanceof ServerWorld sw)) return ActionResult.SUCCESS;
            rekindle(sw, at, hit.getSide());
            use(player, stack);
            return ActionResult.SUCCESS;
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (!stack.isOf(ITEM) || player.isSpectator() || !entity.isOnFire()) return ActionResult.PASS;
            if (!(world instanceof ServerWorld sw)) return ActionResult.SUCCESS;
            feed(sw, entity);
            use(player, stack);
            return ActionResult.SUCCESS;
        });
    }

    private static void use(PlayerEntity player, ItemStack stack) {
        if (!player.getAbilities().creativeMode) stack.decrement(1);
    }

    private static void puff(ServerWorld world, double x, double y, double z, double spread) {
        world.spawnParticles(new ItemStackParticleEffect(ParticleTypes.ITEM, new ItemStack(ITEM)), x, y, z, 20, spread, spread, spread, 0.04);
    }

    // ------------------------------------------------------------------ crops

    public static boolean crop(BlockState s) {
        Block b = s.getBlock();
        return b instanceof CropBlock || b instanceof NetherWartBlock || b instanceof CocoaBlock;
    }

    private static boolean ripe(BlockState s) {
        if (s.getBlock() instanceof CropBlock c) return c.isMature(s);
        if (s.getBlock() instanceof NetherWartBlock) return s.get(NetherWartBlock.AGE) >= 3;
        return s.get(CocoaBlock.AGE) >= CocoaBlock.MAX_AGE;
    }

    /** A crop gives up what it had: twice or three times that, if it was dusted and is ripe. */
    public static void harvest(ServerWorld world, BlockPos pos, BlockState state, List<ItemStack> drops) {
        int times = Dusted.get(world).take(pos);
        if (times < 2 || !ripe(state)) return;
        for (ItemStack s : drops) s.setCount(s.getCount() * times);
    }

    /** A crop newly planted here: whatever was dusted here before is no more. */
    public static void planted(ServerWorld world, BlockPos pos) {
        Dusted.get(world).take(pos);
    }

    /** The crops that have been dusted, and how many times over each will give. */
    static final class Dusted extends PersistentState {
        private final Long2IntOpenHashMap crops = new Long2IntOpenHashMap();

        static Dusted get(ServerWorld world) {
            return world.getPersistentStateManager().getOrCreate(Dusted::read, Dusted::new, "unbeta_sawdust");
        }

        boolean add(BlockPos pos, int times) {
            if (this.crops.containsKey(pos.asLong())) return false;
            this.crops.put(pos.asLong(), times);
            this.markDirty();
            return true;
        }

        int take(BlockPos pos) {
            if (this.crops.isEmpty() || !this.crops.containsKey(pos.asLong())) return 0;
            this.markDirty();
            return this.crops.remove(pos.asLong());
        }

        private static Dusted read(NbtCompound nbt) {
            Dusted d = new Dusted();
            long[] at = nbt.getLongArray("At");
            byte[] times = nbt.getByteArray("Times");
            for (int i = 0; i < at.length && i < times.length; i++) d.crops.put(at[i], times[i]);
            return d;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            long[] at = new long[this.crops.size()];
            byte[] times = new byte[at.length];
            int i = 0;
            for (var e : this.crops.long2IntEntrySet()) {
                at[i] = e.getLongKey();
                times[i++] = (byte) e.getIntValue();
            }
            nbt.putLongArray("At", at);
            nbt.putByteArray("Times", times);
            return nbt;
        }
    }

    // ------------------------------------------------------------------ fire

    /** Burning, or one of Burnt's blocks with any heat left in it (ablaze, smouldering, in embers, or sooty but still hot). */
    public static boolean hot(BlockState s) {
        if (s.getBlock() instanceof AbstractFireBlock) return true;
        Identifier id = Registries.BLOCK.getId(s.getBlock());
        if (!id.getNamespace().equals("burnt")) return false;
        String p = id.getPath();
        if (p.contains("smoldering") || p.contains("blazing_") || p.startsWith("ember_") || p.contains("_ember_") || p.contains("_fire")
                && !p.startsWith("fire_barrel") || p.contains("flames") || p.startsWith("burning_")) return true;
        return s.getBlock().getStateManager().getProperty("hot") instanceof BooleanProperty hot && s.get(hot);
    }

    /** It catches again: a fire of its own on it, and its cooling starts over. */
    static void rekindle(ServerWorld world, BlockPos pos, Direction side) {
        BlockState s = world.getBlockState(pos);
        world.playSound(null, pos, SoundEvents.ITEM_FIRECHARGE_USE, SoundCategory.BLOCKS, 0.5F, 1.3F);
        world.spawnParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 14, 0.3, 0.3, 0.3, 0.03);
        if (s.getBlock() instanceof FireBlock) {
            world.setBlockState(pos, s.with(FireBlock.AGE, 0), Block.NOTIFY_ALL);
            return;
        }
        if (s.getBlock() instanceof AbstractFireBlock) return;
        BlockState lit = again(s);
        if (lit != s) world.setBlockState(pos, lit, Block.NOTIFY_ALL);
        // One of Burnt's flames: it's the fire itself, and needs none beside it.
        if (!s.isSolidBlock(world, pos) && s.getCollisionShape(world, pos).isEmpty()) return;
        burntFlames(world, pos);
        for (Direction d : Direction.values()) if (flame(world.getBlockState(pos.offset(d)))) return;
        for (Direction d : new Direction[] {side, Direction.UP}) {
            BlockPos at = pos.offset(d);
            BlockState fire = AbstractFireBlock.getState(world, at);
            if (!world.getBlockState(at).isAir() || !fire.canPlaceAt(world, at)) continue;
            world.setBlockState(at, fire, Block.NOTIFY_ALL | Block.REDRAW_ON_MAIN_THREAD);
            return;
        }
    }

    private static boolean flame(BlockState s) {
        return s.getBlock() instanceof AbstractFireBlock || hot(s) && Registries.BLOCK.getId(s.getBlock()).getPath().contains("fire");
    }

    /** The same block at the start of its burning: embers ablaze once more, a smouldering block at its first stage. */
    private static BlockState again(BlockState s) {
        Identifier id = Registries.BLOCK.getId(s.getBlock());
        BlockState out = s;
        if (id.getPath().startsWith("ember_")) {
            Block ablaze = Registries.BLOCK.get(new Identifier(id.getNamespace(), "blazing_" + id.getPath().substring(6)));
            if (ablaze != Blocks.AIR) out = ablaze.getStateWithProperties(s);
        }
        if (out.getBlock().getStateManager().getProperty("hot") instanceof BooleanProperty hot) out = out.with(hot, true);
        for (String name : new String[] {"stage", "age"}) {
            Property<?> p = out.getBlock().getStateManager().getProperty(name);
            if (p instanceof IntProperty n) out = out.with(n, Collections.min(n.getValues()));
        }
        return out;
    }

    /** A burning creature burns on, as if only just set alight. */
    public static void feed(ServerWorld world, Entity entity) {
        entity.setFireTicks(Math.max(entity.getFireTicks(), BURN_SECONDS * 20));
        world.playSound(null, entity.getBlockPos(), SoundEvents.ITEM_FIRECHARGE_USE, SoundCategory.PLAYERS, 0.5F, 1.3F);
        world.spawnParticles(ParticleTypes.FLAME, entity.getX(), entity.getBodyY(0.5), entity.getZ(), 14, entity.getWidth() / 2, 0.4, entity.getWidth() / 2, 0.03);
    }

    private static Method flames;
    private static boolean looked;

    /** Burnt's own flames on every open side, so its fires go on as they should. */
    private static void burntFlames(World world, BlockPos pos) {
        if (!looked) {
            looked = true;
            try {
                flames = Class.forName("net.pixelbank.burnt.procedures.AnyFlamesPlacementProcedure")
                        .getMethod("execute", WorldAccess.class, double.class, double.class, double.class);
            } catch (Throwable ignored) {
                flames = null;
            }
        }
        if (flames == null) return;
        try {
            flames.invoke(null, world, (double) pos.getX(), (double) pos.getY(), (double) pos.getZ());
        } catch (Throwable ignored) {
            // Then the game's own fire will do.
        }
    }
}
