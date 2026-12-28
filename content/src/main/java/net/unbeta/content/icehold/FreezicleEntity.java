package net.unbeta.content.icehold;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * A Freezicle in flight: an arrow of ice. It chills whoever it hits; on anything else it shatters, so it is never picked
 * up again. Water or lava it meets, it freezes (Frost.freeze).
 */
public class FreezicleEntity extends PersistentProjectileEntity {

    public static EntityType<FreezicleEntity> TYPE;

    public FreezicleEntity(EntityType<? extends FreezicleEntity> type, World world) {
        super(type, world);
        this.pickupType = PickupPermission.DISALLOWED;
    }

    FreezicleEntity(World world, LivingEntity from) {
        super(TYPE, from, world);
        this.pickupType = PickupPermission.DISALLOWED;
    }

    @Override
    public void tick() {
        if (this.getWorld() instanceof ServerWorld world) {
            Vec3d from = this.getPos();
            BlockPos wet = Frost.fluid(this, from, from.add(this.getVelocity()));
            if (wet != null) {
                Frost.freeze(world, wet, true);
                Frost.shatter(world, Vec3d.ofCenter(wet), 1);
                this.discard();
                return;
            }
        } else if (this.age % 2 == 0) {
            this.getWorld().addParticle(ParticleTypes.SNOWFLAKE, this.getX(), this.getY(), this.getZ(), 0, -0.02, 0);
        }
        super.tick();
    }

    @Override
    protected void onHit(LivingEntity target) {
        super.onHit(target);
        Frost.chill(target);
        // Ice, not an arrow: nothing is left sticking out of them.
        target.setStuckArrowCount(Math.max(0, target.getStuckArrowCount() - 1));
    }

    @Override
    protected void onBlockHit(BlockHitResult hit) {
        super.onBlockHit(hit);
        if (!(this.getWorld() instanceof ServerWorld world)) return;
        Frost.burst(world, hit.getPos(), 10);
        Frost.shatter(world, hit.getPos(), 1);
        this.discard();
    }

    @Override
    public void setOnFireFor(int seconds) {}

    @Override
    protected ItemStack asItemStack() {
        return new ItemStack(IceItems.FREEZICLE);
    }
}
