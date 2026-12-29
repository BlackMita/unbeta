package net.unbeta.content.icehold;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.thrown.ThrownEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.unbeta.content.snowball.Snowballs;
import org.joml.Vector3f;

/**
 * A gust of ghostly cold: what a Freeze breathes (straight), and what a Freeze Rod breaks into when thrown (falling, as
 * a snowball). It chills whoever it meets, freezes a patch of water and snuffs a flame.
 */
public class GustEntity extends ThrownEntity {

    public static EntityType<GustEntity> TYPE;
    private static final DustParticleEffect PALE = new DustParticleEffect(new Vector3f(0.72F, 0.88F, 1.0F), 1.3F);
    private static final float DAMAGE = 3;          // thrown from a Freeze Rod
    private static final float BREATHED = 1;        // a Freeze's own: the freezing is what hurts

    public GustEntity(EntityType<? extends GustEntity> type, World world) {
        super(type, world);
    }

    GustEntity(World world, LivingEntity from) {
        super(TYPE, from, world);
    }

    @Override
    protected void initDataTracker() {}

    @Override
    public void tick() {
        World world = this.getWorld();
        if (world.isClient) {
            Vec3d v = this.getVelocity();
            for (int i = 0; i < 4; i++) {
                double t = i / 4.0, s = 0.18;
                double x = this.getX() + v.x * t + this.random.nextGaussian() * s, y = this.getBodyY(0.5) + v.y * t + this.random.nextGaussian() * s, z = this.getZ() + v.z * t + this.random.nextGaussian() * s;
                world.addParticle(i % 2 == 0 ? ParticleTypes.SNOWFLAKE : PALE, x, y, z, v.x * 0.25, v.y * 0.25, v.z * 0.25);
            }
            if (this.age % 2 == 0) world.addParticle(ParticleTypes.CLOUD, this.getX(), this.getBodyY(0.5), this.getZ(), v.x * 0.15, v.y * 0.15 + 0.01, v.z * 0.15);
        } else {
            if (this.age > 100) {
                this.discard();
                return;
            }
            Vec3d from = this.getPos();
            BlockPos wet = Frost.fluid(this, from, from.add(this.getVelocity()));
            if (wet != null) {
                this.freezePatch((ServerWorld) world, wet);
                this.end();
                return;
            }
        }
        super.tick();
    }

    /** The water's skin where it lands and all round it; lava only right there. */
    private void freezePatch(ServerWorld world, BlockPos at) {
        FluidState f = world.getFluidState(at);
        Frost.freeze(world, at, false);
        if (!f.isIn(FluidTags.WATER)) return;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos p = at.add(dx, 0, dz);
            if (world.getFluidState(p).isIn(FluidTags.WATER) && world.getBlockState(p.up()).isAir()) Frost.freeze(world, p, false);
        }
    }

    @Override
    protected boolean canHit(Entity e) {
        return super.canHit(e) && !(e instanceof FreezeEntity && this.getOwner() instanceof FreezeEntity);
    }

    @Override
    protected void onEntityHit(EntityHitResult hit) {
        super.onEntityHit(hit);
        Entity e = hit.getEntity();
        e.damage(this.getDamageSources().mobProjectile(this, this.getOwner() instanceof LivingEntity l ? l : null), this.getOwner() instanceof FreezeEntity ? BREATHED : DAMAGE);
        if (e instanceof LivingEntity living) {
            Frost.chill(living);
            Vec3d v = this.getVelocity().multiply(1, 0, 1).normalize();
            living.takeKnockback(0.4, -v.x, -v.z);
        }
    }

    @Override
    protected void onBlockHit(BlockHitResult hit) {
        super.onBlockHit(hit);
        if (!(this.getWorld() instanceof ServerWorld world)) return;
        if (!Snowballs.snuff(world, hit.getBlockPos())) Snowballs.snuff(world, hit.getBlockPos().offset(hit.getSide()));
    }

    @Override
    protected void onCollision(HitResult hit) {
        super.onCollision(hit);
        this.end();
    }

    private void end() {
        if (!(this.getWorld() instanceof ServerWorld world)) return;
        Frost.burst(world, this.getPos(), 12);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), IceItems.SHATTER, SoundCategory.NEUTRAL, 0.5F, 1.2F + this.random.nextFloat() * 0.3F);
        this.discard();
    }

    @Override
    protected float getGravity() {
        return this.getOwner() instanceof FreezeEntity ? 0 : 0.03F;
    }
}
