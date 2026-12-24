package net.unbeta.content.spider;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** A gob of web a big spider spits, like a llama: where it lands, a web (which melts away in about 30 seconds). */
public class SpiderSpitEntity extends ThrownItemEntity {

    public SpiderSpitEntity(EntityType<? extends SpiderSpitEntity> type, World world) {
        super(type, world);
    }

    public SpiderSpitEntity(World world, LivingEntity owner) {
        super(Spiders.SPIT, owner, world);
    }

    @Override
    protected Item getDefaultItem() {
        return Items.COBWEB;
    }

    @Override
    protected float getGravity() {
        return 0.03F;
    }

    @Override
    protected void onCollision(HitResult hit) {
        super.onCollision(hit);
        if (!(this.getWorld() instanceof ServerWorld world)) return;
        BlockPos at;
        if (hit instanceof EntityHitResult e) at = e.getEntity().getBlockPos();
        else if (hit instanceof BlockHitResult b) at = b.getBlockPos().offset(b.getSide());
        else at = this.getBlockPos();
        boolean ok = spin(world, at) || spin(world, at.up());
        if (Boolean.getBoolean("unbeta.beedebug")) org.slf4j.LoggerFactory.getLogger("unbeta-spider").info("spit landed {} web {}", at, ok);
        world.spawnParticles(new ItemStackParticleEffect(ParticleTypes.ITEM, this.getStack()), this.getX(), this.getY(), this.getZ(), 8, 0.2, 0.2, 0.2, 0.05);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENTITY_SLIME_SQUISH_SMALL, SoundCategory.HOSTILE, 0.8F, 1.4F);
        this.discard();
    }

    private static boolean spin(ServerWorld world, BlockPos at) {
        var state = world.getBlockState(at);
        if (!(state.isAir() || (state.isReplaceable() && state.getFluidState().isEmpty()))) return false;
        world.setBlockState(at, Spiders.SPIT_WEB.getDefaultState());
        return true;
    }
}
