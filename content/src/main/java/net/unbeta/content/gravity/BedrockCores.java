package net.unbeta.content.gravity;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.stat.Stats;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Bedrock gives Heavy Cores. Mined with a diamond pickaxe (twice as long as obsidian, BedrockMiningMixin) it does
 * not break: like stone or obsidian mined with too weak a tool, it is simply still there, but a Heavy Core pops
 * out of it, set to the down of the face that bedrock is on. The core comes out of the side facing the miner
 * (an open side), never out of the bottom, so it can't be lost below. In creative, bedrock breaks as always.
 */
public final class BedrockCores {

    private BedrockCores() {}

    /** Bedrock's hardness for a diamond pickaxe: obsidian's is 50. */
    public static final float HARDNESS = 100.0F;

    public static boolean canMine(PlayerEntity player) {
        ItemStack tool = player.getMainHandStack();
        return tool.isOf(Items.DIAMOND_PICKAXE) || tool.isOf(Items.NETHERITE_PICKAXE);
    }

    static void register() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!state.isOf(Blocks.BEDROCK) || player.getAbilities().creativeMode) return true;
            if (!(world instanceof ServerWorld server) || !canMine(player)) return false;
            ItemStack core = new ItemStack(HeavyCore.ITEM);
            HeavyCore.setDown(core, HeavyCore.downAt(world, pos));
            Direction side = openSide(server, pos, player);
            Vec3d at = Vec3d.ofCenter(pos).add(side.getOffsetX() * 0.75, side.getOffsetY() * 0.75, side.getOffsetZ() * 0.75);
            ItemEntity item = new ItemEntity(server, at.x, at.y - 0.125, at.z, core,
                    side.getOffsetX() * 0.1, side.getOffsetY() * 0.1, side.getOffsetZ() * 0.1);
            item.setToDefaultPickupDelay();
            server.spawnEntity(item);
            server.playSound(null, pos, SoundEvents.BLOCK_NETHERITE_BLOCK_BREAK, SoundCategory.BLOCKS, 1.0F, 0.6F);
            server.playSound(null, pos, SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.4F, 0.5F);
            ItemStack tool = player.getMainHandStack();
            tool.damage(1, player, p -> p.sendToolBreakStatus(Hand.MAIN_HAND));
            player.incrementStat(Stats.MINED.getOrCreateStat(Blocks.BEDROCK));
            player.addExhaustion(0.005F);
            // The bedrock stays: the player's game is told so, and puts it back.
            return false;
        });
    }

    /**
     * The side a core comes out of: the open side most toward the miner's eyes. Never the bottom of the bedrock (in
     * the frame of its face), and if no side is open, the top.
     */
    private static Direction openSide(ServerWorld world, BlockPos pos, PlayerEntity player) {
        Vec3d to = player.getEyePos().subtract(Vec3d.ofCenter(pos));
        Direction best = null;
        double bestDot = -Double.MAX_VALUE;
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN) continue;
            if (world.getBlockState(pos.offset(d)).isSolidBlock(world, pos.offset(d))) continue;
            double dot = to.x * d.getOffsetX() + to.y * d.getOffsetY() + to.z * d.getOffsetZ();
            if (dot > bestDot) {
                bestDot = dot;
                best = d;
            }
        }
        return best == null ? Direction.UP : best;
    }
}
