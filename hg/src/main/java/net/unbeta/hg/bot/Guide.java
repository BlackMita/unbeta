package net.unbeta.hg.bot;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeNavigator;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Never spawned: it only works out a bot's way, as the game does for a zombie, but for one thing. The
 * game will send a zombie up a step with a ceiling right over its head, where there's no room to jump;
 * in a low cave a bot would stand there hopping at it. This one goes round.
 */
final class Guide extends ZombieEntity {

    Guide(World world) {
        super(EntityType.ZOMBIE, world);
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        return new MobNavigation(this, world) {
            @Override
            protected PathNodeNavigator createPathNodeNavigator(int range) {
                this.nodeMaker = new Steps();
                this.nodeMaker.setCanEnterOpenDoors(true);
                return new PathNodeNavigator(this.nodeMaker, range);
            }
        };
    }

    private static final class Steps extends LandPathNodeMaker {
        @Override
        public int getSuccessors(PathNode[] successors, PathNode node) {
            int n = super.getSuccessors(successors, node);
            BlockPos over = new BlockPos(node.x, node.y + 2, node.z);
            if (this.cachedWorld.getBlockState(over).getCollisionShape(this.cachedWorld, over).isEmpty()) return n;
            int kept = 0;
            for (int i = 0; i < n; i++) if (successors[i].y <= node.y) successors[kept++] = successors[i];
            return kept;
        }
    }
}
