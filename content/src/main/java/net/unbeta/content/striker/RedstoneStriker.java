package net.unbeta.content.striker;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Redstone Striker: a handheld redstone pulse. Used on a block, it acts for 1 second as if a button had been
 * pressed on that side of the block: the block is strongly powered, and so is everything a button there would
 * power. Nothing is placed: the spot in front of the block is a power source until the pulse ends (see
 * StrikerPowerMixin). Gold is fragile: 32 uses.
 */
public final class RedstoneStriker {

    private RedstoneStriker() {}

    public static Item ITEM;
    /** How long a strike powers, in ticks (a stone button's press). */
    public static final int PULSE = 20;

    /** A pulse: the spot the "button" is at, the side of the target it is on, and when it ends. */
    private record Pulse(ServerWorld world, BlockPos at, Direction side, long until) {}

    /** Pulses by world and spot. Read on every redstone check, so kept as small as can be. */
    private static final Map<ServerWorld, Map<Long, Pulse>> PULSES = new ConcurrentHashMap<>();
    private static volatile boolean any;

    public static void register() {
        ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta-content", "redstone_striker"),
                new RedstoneStrikerItem(new Item.Settings().maxDamage(32)));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.REDSTONE).register(entries -> entries.add(ITEM));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(ITEM));
        ServerTickEvents.END_WORLD_TICK.register(RedstoneStriker::tick);
    }

    /** Strikes the {@code side} of the block at {@code target}: powered as by a button there, for 1 second. */
    static void strike(ServerWorld world, BlockPos target, Direction side) {
        BlockPos at = target.offset(side);
        Map<Long, Pulse> map = PULSES.computeIfAbsent(world, w -> new ConcurrentHashMap<>());
        boolean fresh = !map.containsKey(at.asLong());
        map.put(at.asLong(), new Pulse(world, at.toImmutable(), side, world.getTime() + PULSE));
        any = true;
        if (fresh) {
            world.playSound(null, at, SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, SoundCategory.BLOCKS, 0.3F, 0.6F);
            changed(world, at, side);
        }
    }

    private static void tick(ServerWorld world) {
        if (!any) return;
        Map<Long, Pulse> map = PULSES.get(world);
        if (map == null || map.isEmpty()) return;
        long now = world.getTime();
        for (Iterator<Pulse> it = map.values().iterator(); it.hasNext(); ) {
            Pulse p = it.next();
            if (p.until() > now) continue;
            it.remove();
            world.playSound(null, p.at(), SoundEvents.BLOCK_STONE_BUTTON_CLICK_OFF, SoundCategory.BLOCKS, 0.3F, 0.5F);
            changed(world, p.at(), p.side());
        }
        boolean left = false;
        for (Map<Long, Pulse> m : PULSES.values()) left |= !m.isEmpty();
        any = left;
    }

    /** Tells the blocks around, as a button does when pressed or let go. */
    private static void changed(ServerWorld world, BlockPos at, Direction side) {
        world.updateNeighborsAlways(at, Blocks.STONE_BUTTON);
        world.updateNeighborsAlways(at.offset(side.getOpposite()), Blocks.STONE_BUTTON);
    }

    /** Weak power at a spot (to any side), or -1 when no pulse is there. */
    public static int weak(BlockView view, BlockPos pos) {
        Pulse p = find(view, pos);
        return p == null ? -1 : 15;
    }

    /** Strong power at a spot toward a side, or -1: only into the struck block, as a button does. */
    public static int strong(BlockView view, BlockPos pos, Direction direction) {
        Pulse p = find(view, pos);
        if (p == null) return -1;
        return p.side() == direction ? 15 : 0;
    }

    private static Pulse find(BlockView view, BlockPos pos) {
        if (!any || !(view instanceof ServerWorld world)) return null;
        Map<Long, Pulse> map = PULSES.get(world);
        return map == null ? null : map.get(pos.asLong());
    }
}
