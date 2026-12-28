package net.unbeta.content.unmason;

import net.minecraft.registry.tag.StructureTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared "should this be an Unmason instead of a zombie" decision, used by BOTH the
 * global zombie-swap listener (for zombies that spawn some other way) and
 * SulliedChunkTick (for zombies rising out of a sullied chunk).
 */
public final class UnmasonOdds {

    private UnmasonOdds() {}

    /** True if a mob spawning at this position should be an Unmason rather than a zombie. */
    public static boolean rollUnmason(ServerWorld world, BlockPos pos) {
        // Never an Unmason inside a Skyhold - a zombie there stays a zombie.
        if (net.unbeta.content.skyhold.SkyholdSpace.isInside(world, pos) || net.unbeta.content.icehold.IceholdSpace.isInside(world, pos)) return false;
        // Strongholds are never far now, so only close by one does it matter much.
        var near = net.unbeta.content.cube.HoldPlan.nearest(world, net.unbeta.content.cube.HoldPlan.UNDERGROUND, pos.getX(), pos.getZ(), 30);
        double dist = near == null ? Double.MAX_VALUE : Math.hypot(near.pos().getCenterX() - pos.getX(), near.pos().getCenterZ() - pos.getZ());
        // On a cube planet they're far fewer: being near one shows from farther off.
        int reach = net.unbeta.content.cube.Cube.of(world) != null ? 2 : 1;
        int chance = dist < 80 * reach ? 4 : dist < 150 * reach ? 10 : 30;

        return world.getRandom().nextInt(chance) == 0;
    }
}
