package net.unbeta.content.honey;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PistonBlock;
import net.minecraft.block.PistonExtensionBlock;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * What a Slimy Piston pushes is slimed: once the push is done, the whole lot it pushed keeps sliding the same way,
 * a block at a time, until something stops it: a block or a creature in the way, or the edge of the floor (it
 * stops short of any spot with nothing solid under it, rather than slide off). Only sideways pushes slide.
 */
public final class SlimySlide {

    private SlimySlide() {}

    /** Ticks between steps: a piston's own move takes two. */
    private static final int STEP_TICKS = 3;
    /** A slide stops after this many blocks, whatever the floor. */
    private static final int MAX_STEPS = 64;

    private record Slide(ServerWorld world, Direction dir, List<BlockPos> blocks, int[] delay, int[] steps) {}

    private static final List<Slide> SLIDES = new ArrayList<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (Iterator<Slide> it = SLIDES.iterator(); it.hasNext(); ) {
                Slide s = it.next();
                if (--s.delay[0] > 0) continue;
                if (!step(s)) it.remove();
                else s.delay[0] = STEP_TICKS;
            }
        });
    }

    /** A slimy piston has just pushed these blocks (where they were) this way: once they arrive, they slide on. */
    public static void pushed(ServerWorld world, Direction dir, List<BlockPos> from) {
        if (dir.getAxis().isVertical() || from.isEmpty()) return;
        List<BlockPos> at = new ArrayList<>();
        for (BlockPos p : from) at.add(p.offset(dir));
        SLIDES.add(new Slide(world, dir, at, new int[] {STEP_TICKS}, new int[] {0}));
    }

    /** One block further, if nothing stops it; false when the slide is over. */
    private static boolean step(Slide s) {
        ServerWorld world = s.world;
        if (s.steps[0]++ >= MAX_STEPS) return false;
        Set<BlockPos> group = new HashSet<>(s.blocks);
        List<BlockState> states = new ArrayList<>();
        for (BlockPos p : s.blocks) {
            BlockState state = world.getBlockState(p);
            // Still arriving: try again in a moment.
            if (state.isOf(Blocks.MOVING_PISTON)) return true;
            // Taken away, or something no piston can move: the slide is over.
            if (state.isAir() || state.getPistonBehavior() == PistonBehavior.BLOCK || state.hasBlockEntity()) return false;
            states.add(state);
        }
        for (BlockPos p : s.blocks) {
            BlockPos to = p.offset(s.dir);
            if (!group.contains(to)) {
                BlockState there = world.getBlockState(to);
                if (!there.isAir() && !there.isReplaceable()) return false;
                if (!world.isInBuildLimit(to) || !world.getWorldBorder().contains(to)) return false;
                if (!world.getOtherEntities(null, new Box(to), SlimySlide::blocks).isEmpty()) return false;
            }
            // Something solid must be under where each block would go (or one of the slid blocks itself).
            BlockPos under = to.down();
            if (!group.contains(under) && !world.getBlockState(under).isSideSolidFullSquare(world, under, Direction.UP)) return false;
        }
        // Clear the way (grass and flowers in the path break, as before a piston), then move every block one on.
        for (BlockPos p : s.blocks) {
            BlockPos to = p.offset(s.dir);
            if (!group.contains(to) && !world.getBlockState(to).isAir()) world.breakBlock(to, true);
        }
        for (BlockPos p : s.blocks) world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.MOVED);
        List<BlockPos> moved = new ArrayList<>();
        for (int i = 0; i < s.blocks.size(); i++) {
            BlockPos to = s.blocks.get(i).offset(s.dir);
            BlockState moving = Blocks.MOVING_PISTON.getDefaultState().with(PistonBlock.FACING, s.dir);
            world.setBlockState(to, moving, Block.NO_REDRAW | Block.MOVED);
            world.addBlockEntity(PistonExtensionBlock.createBlockEntityPiston(to, moving, states.get(i), s.dir, true, false));
            moved.add(to);
        }
        for (BlockPos p : s.blocks) {
            if (!moved.contains(p)) Blocks.AIR.getDefaultState().updateNeighbors(world, p, Block.NOTIFY_LISTENERS);
            world.updateNeighbors(p, Blocks.AIR);
        }
        BlockPos front = moved.get(0);
        world.playSound(null, front, BlockSoundGroup.SLIME.getStepSound(), SoundCategory.BLOCKS, 0.5F, 0.9F + world.random.nextFloat() * 0.2F);
        s.blocks.clear();
        s.blocks.addAll(moved);
        return true;
    }

    /** Things that stop a sliding block: anything solid or alive, not loose items or experience. */
    private static boolean blocks(Entity e) {
        return !(e instanceof ItemEntity) && !(e instanceof ExperienceOrbEntity) && !e.isSpectator() && e.isAlive();
    }
}
