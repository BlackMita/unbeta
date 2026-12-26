package net.unbeta.content.magnet;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.unbeta.content.mixin.ItemAgeAccess;

import java.util.ArrayList;
import java.util.List;

/**
 * A placed Magnet at work. Metal within reach drifts in; what has gathered within a block of it never ages (so never
 * despawns). Each item gathered shortens the reach: with 48 it's half, with a few hundred it reaches no further than the
 * pile itself, and nothing new comes until the pile is cleared.
 */
public class MagnetBlockEntity extends BlockEntity {

    private List<ItemEntity> near = new ArrayList<>();
    private double reach = Magnets.REACH;

    public MagnetBlockEntity(BlockPos pos, BlockState state) {
        super(Magnets.ENTITY, pos, state);
    }

    /** How far it reaches with this many items gathered round it. */
    static double reach(int gathered) {
        return Math.max(1.2, Magnets.REACH / (1.0 + gathered / 48.0));
    }

    void tick(World world) {
        Vec3d at = Vec3d.ofCenter(this.pos);
        Box close = new Box(this.pos).expand(1.0).stretch(0, 1, 0);
        // Look around now and then (cheap); pull every tick (smooth).
        if (world.getTime() % 5 == Math.floorMod(this.pos.asLong(), 5)) {
            int gathered = 0;
            for (ItemEntity e : world.getEntitiesByClass(ItemEntity.class, close, ItemEntity::isAlive)) gathered += e.getStack().getCount() > 0 ? 1 : 0;
            this.reach = reach(gathered);
            this.near = world.getEntitiesByClass(ItemEntity.class, Box.of(at, this.reach * 2, this.reach * 2, this.reach * 2),
                    e -> e.isAlive() && Magnets.metallic(e.getStack()));
        }
        for (ItemEntity item : this.near) {
            if (!item.isAlive()) continue;
            Magnets.pull(item, at, this.reach);
        }
        // Despawning paused within a block of it (any item, metal or not).
        for (ItemEntity e : world.getEntitiesByClass(ItemEntity.class, close, ItemEntity::isAlive)) {
            ItemAgeAccess a = (ItemAgeAccess) e;
            if (a.unbeta$age() > 0 && a.unbeta$age() != -32768) a.unbeta$setAge(a.unbeta$age() - 1);
        }
    }
}
