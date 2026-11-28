package net.unbeta.content.torch;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.List;

/**
 * THE single implementation for all Unbeta torch behaviour.
 * Both floor and wall torches delegate here - they can never drift apart.
 */
public final class TorchLogic {

    public static final BooleanProperty LIT = Properties.LIT;

    private TorchLogic() {}

    // ---------------------------------------------------- placed torch

    public static void lightPlaced(World world, BlockPos pos, BlockState state) {
        if (state.get(LIT)) return;
        world.setBlockState(pos, state.with(LIT, true), Block.NOTIFY_ALL);
        if (world.getBlockEntity(pos) instanceof UnbetaTorchBlockEntity be) {
            be.light(world, pos);
        }
        world.playSound(null, pos, SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.BLOCKS, 0.6F, 1.1F);
    }

    public static void extinguishPlaced(World world, BlockPos pos, BlockState state) {
        if (!state.get(LIT)) return;
        world.setBlockState(pos, state.with(LIT, false), Block.NOTIFY_ALL);
        if (world.getBlockEntity(pos) instanceof UnbetaTorchBlockEntity be) {
            be.extinguish();
        }
        world.playSound(null, pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.4F, 1.4F);
    }

    // ---------------------------------------------------- lava

    /** Any lava, still or flowing. */
    public static boolean isLava(net.minecraft.world.WorldView world, BlockPos pos) {
        return world.getFluidState(pos).isIn(net.minecraft.registry.tag.FluidTags.LAVA);
    }

    /** How far (in every direction, corners included) lava or a lit torch's heat reaches. */
    public static final int HEAT_REACH = 1;
    /** Each second within reach of the heat: 1 chance in this many to catch (about 15 s on average). */
    public static final int HEAT_CHANCE = 15;

    /** Is there lava within HEAT_REACH blocks of this spot, in any direction? */
    public static boolean nearLava(World world, BlockPos pos) {
        for (BlockPos p : BlockPos.iterate(pos.add(-HEAT_REACH, -HEAT_REACH, -HEAT_REACH), pos.add(HEAT_REACH, HEAT_REACH, HEAT_REACH))) {
            if (isLava(world, p)) return true;
        }
        return false;
    }

    /** One second's roll of the dice for something sitting in the heat. */
    public static boolean heatCatches(World world) {
        return world.random.nextInt(HEAT_CHANCE) == 0;
    }

    public static boolean isUnbetaTorch(BlockState s) {
        return s.getBlock() instanceof UnbetaTorchBlock || s.getBlock() instanceof UnbetaWallTorchBlock;
    }

    /**
     * Once a second, a lit torch's heat may light what sits right beside it (corners included):
     * an unlit Unbeta torch, or a piece of gunpowder fuse - each a 1 in HEAT_CHANCE roll.
     */
    public static void warmNeighbours(ServerWorld world, BlockPos pos) {
        for (BlockPos p : BlockPos.iterate(pos.add(-HEAT_REACH, -HEAT_REACH, -HEAT_REACH), pos.add(HEAT_REACH, HEAT_REACH, HEAT_REACH))) {
            if (p.equals(pos)) continue;
            BlockState s = world.getBlockState(p);
            if (isUnbetaTorch(s) && !s.get(LIT)) {
                if (world.getFluidState(p).isEmpty() && heatCatches(world)) lightPlaced(world, p.toImmutable(), s);
            } else if (net.unbeta.content.gunpowder.Gunpowder.TRAIL != null && s.isOf(net.unbeta.content.gunpowder.Gunpowder.TRAIL)) {
                if (heatCatches(world)) net.unbeta.content.gunpowder.Gunpowder.ignite(world, p.toImmutable());
            }
        }
    }

    // ---------------------------------------------------- right-click matrix

    /** Right-click rules: shared with every other placed light - see HeldLight. */
    public static ActionResult onUse(BlockState state, World world, BlockPos pos,
                                     PlayerEntity player, Hand hand) {
        return net.unbeta.content.light.HeldLight.onUse(state.get(LIT), world, pos, player, hand,
                () -> lightPlaced(world, pos, state),
                () -> extinguishPlaced(world, pos, state));
    }

    // ---------------------------------------------------- place / mine

    /** Place: adopt item's state verbatim, no re-anchoring. */
    public static void onPlaced(World world, BlockPos pos, BlockState state, ItemStack itemStack) {
        boolean lit = TorchItems.isLitTorch(itemStack);
        long burnoutAt = TorchItems.getBurnoutAt(itemStack);
        long full = TorchItems.getFull(itemStack);

        if (world.getBlockEntity(pos) instanceof UnbetaTorchBlockEntity be) {
            be.adopt(lit, burnoutAt, full);
        }
        if (lit && !state.get(LIT)) {
            world.setBlockState(pos, state.with(LIT, true), Block.NOTIFY_ALL);
            if (world instanceof ServerWorld sw
                    && world.getBlockEntity(pos) instanceof UnbetaTorchBlockEntity be2) {
                long remaining = be2.getRemainingTicks();
                if (remaining > 0) {
                    net.unbeta.core.sched.UnbetaScheduler.schedule(
                            sw, pos, remaining, TorchBurnout.HANDLER_ID);
                }
            }
        }
    }

    /** Mine: replace loot-table drop with the correct item for the current state. */
    public static void stampDrops(List<ItemStack> drops, BlockState state, BlockEntity be) {
        boolean lit = state.get(LIT);
        for (int i = 0; i < drops.size(); i++) {
            ItemStack drop = drops.get(i);
            if (!drop.isOf(UnbetaTorchRegistry.TORCH_ITEM)) continue;
            if (lit && be instanceof UnbetaTorchBlockEntity tbe) {
                drops.set(i, TorchItems.createLitFromBlock(tbe.getBurnoutAt(), tbe.getFull()));
            }
            // unlit → loot table already produced TORCH_ITEM, nothing to do
        }
    }
}
