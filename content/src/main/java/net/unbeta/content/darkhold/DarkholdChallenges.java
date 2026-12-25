package net.unbeta.content.darkhold;

import net.minecraft.block.Blocks;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ServerWorldAccess;
import net.unbeta.content.guardianpost.GuardianPostEntity;
import net.unbeta.content.guardianpost.GuardianPostRegistry;

/**
 * What stands at the centre of a Darkhold room (each "challenge" marker): one to three
 * Endersnails or a Guardian Post, about half and half, and now and then nothing at all.
 */
public final class DarkholdChallenges {

    /** Out of 100: below EMPTY nothing, below SPAWNER Endersnails, otherwise a Guardian Post. */
    private static final int EMPTY = 12;
    private static final int SPAWNER = 56;

    private DarkholdChallenges() {}

    public static void place(ServerWorldAccess world, BlockPos pos, BlockBox box) {
        if (!box.contains(pos)) return;   // markers are offered to every chunk; act only in our own
        world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2);
        int roll = (int) Math.floorMod(DarkholdBlocks.mix(world.toServerWorld().getSeed(), pos), 100L);
        if (roll < EMPTY) return;
        if (roll < SPAWNER) snails(world, pos);
        else post(world, pos, (roll * 37) % 360);
    }

    /** One to three Endersnails, there from the start (no spawner: once they're dealt with, the room is clear). */
    public static void snails(ServerWorldAccess world, BlockPos pos) {
        int n = 1 + (int) Math.floorMod(DarkholdBlocks.mix(world.toServerWorld().getSeed() ^ 0x5A11L, pos), 3L);
        for (int i = 0; i < n; i++) {
            var snail = net.unbeta.content.endersnail.Endersnails.SNAIL.create(world.toServerWorld());
            if (snail == null) return;
            double a = i * 2.1;
            snail.refreshPositionAndAngles(pos.getX() + 0.5 + Math.cos(a) * 0.8, pos.getY(), pos.getZ() + 0.5 + Math.sin(a) * 0.8, (float) (a * 57.3), 0.0F);
            snail.setPersistent();
            world.spawnEntity(snail);
        }
    }

    static void post(ServerWorldAccess world, BlockPos pos, float yaw) {
        GuardianPostEntity post = GuardianPostRegistry.GUARDIAN_POST.create(world.toServerWorld());
        if (post == null) return;
        post.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0F);
        post.setHeadYaw(yaw);
        post.setBodyYaw(yaw);
        post.setPersistent();
        world.spawnEntity(post);
    }
}
