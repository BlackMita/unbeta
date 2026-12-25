package net.unbeta.content.endersnail;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.SpiderNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.unbeta.content.obsidiandoor.XpHelper;
import net.unbeta.content.xpdrain.XpDrain;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * The Endersnail: a black-shelled snail with one green eye on a stalk, creeping very slowly at you.
 *
 * Look straight at it and it stops and pulls its eye in. Hidden like that nothing hurts it, and hitting it costs you
 * half a heart and a quarter of a level. Look away and it creeps on. Hurt while its eye is out, it hides for at least 2
 * seconds. Its bite does a heart and drinks 3 levels of experience, as an Enderpost's beam does; killed, it gives
 * back all it ever drank, with its shell and some slime. It crawls over walls and ceilings as spiders do (it is built
 * on the spider, so Nyf's Spiders moves it too), slowly, and endermen hunt it.
 */
public class EndersnailEntity extends net.minecraft.entity.mob.SpiderEntity {

    private static final TrackedData<Boolean> HIDDEN = DataTracker.registerData(EndersnailEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    static final int DRAIN_LEVELS = 3;
    /** Ticks it stays hidden after being hurt. */
    static final int HIDE_AFTER_HURT = 40;
    /** How far off a look still counts. */
    static final double SIGHT = 64.0;

    private int hideTicks;
    private int storedXp;
    /** Client: how far its eye is pulled in (0 out, 1 in), and last frame's. */
    public float tuck, lastTuck;

    private final XpDrain.Sink sink = new XpDrain.Sink() {
        @Override
        public Vec3d target() {
            return EndersnailEntity.this.getPos().add(0, 0.5, 0);
        }

        @Override
        public boolean alive() {
            return EndersnailEntity.this.isAlive() && !EndersnailEntity.this.isRemoved();
        }

        @Override
        public void absorb(int points) {
            EndersnailEntity.this.storedXp += points;
        }
    };

    public EndersnailEntity(EntityType<? extends net.minecraft.entity.mob.SpiderEntity> type, World world) {
        super(type, world);
        this.experiencePoints = 5;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 10.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.12)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 2.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 24.0)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.6);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(HIDDEN, false);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SwimGoal(this));
        this.goalSelector.add(2, new MeleeAttackGoal(this, 1.0, false));
        this.goalSelector.add(7, new WanderAroundFarGoal(this, 1.0));
        this.goalSelector.add(8, new LookAroundGoal(this));
        this.targetSelector.add(1, new RevengeGoal(this));
        this.targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    public boolean isHidden() {
        return this.dataTracker.get(HIDDEN);
    }

    // ------------------------------------------------------------------ being looked at

    /** True when some player's crosshair is on it: their line of sight hits it before any block. */
    private boolean watched(ServerWorld world) {
        Box box = this.getBoundingBox().expand(0.1);
        for (PlayerEntity p : world.getPlayers()) {
            if (p.isSpectator() || !p.isAlive() || p.squaredDistanceTo(this) > SIGHT * SIGHT) continue;
            Vec3d eye = p.getEyePos();
            Vec3d end = eye.add(p.getRotationVec(1.0F).multiply(SIGHT));
            Optional<Vec3d> hit = box.raycast(eye, end);
            if (hit.isEmpty()) continue;
            var block = world.raycast(new RaycastContext(eye, hit.get(), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
            if (block.getType() == HitResult.Type.MISS || block.getPos().squaredDistanceTo(eye) >= hit.get().squaredDistanceTo(eye) - 1.0E-4) return true;
        }
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.getWorld() instanceof ServerWorld world) {
            if (this.hideTicks > 0) this.hideTicks--;
            boolean hide = this.hideTicks > 0 || this.watched(world);
            if (hide != this.isHidden()) {
                this.dataTracker.set(HIDDEN, hide);
                this.playSound(hide ? SoundEvents.ENTITY_SLIME_SQUISH_SMALL : SoundEvents.BLOCK_HONEY_BLOCK_SLIDE, 0.5F, hide ? 1.4F : 0.6F);
            }
        } else {
            this.lastTuck = this.tuck;
            this.tuck += ((this.isHidden() ? 1.0F : 0.0F) - this.tuck) * 0.35F;
        }
    }

    /** Hidden: stays put. */
    @Override
    public void travel(Vec3d input) {
        if (this.isHidden()) {
            this.getNavigation().stop();
            this.setVelocity(0, this.getVelocity().y, 0);
            super.travel(Vec3d.ZERO);
            return;
        }
        super.travel(input);
    }

    // ------------------------------------------------------------------ hurting it, and it hurting you

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (this.getWorld().isClient) return false;
        if (source.isOf(DamageTypes.OUT_OF_WORLD) || source.isOf(DamageTypes.GENERIC_KILL)) return super.damage(source, amount);
        if (this.isHidden()) {
            // Tucked in, nothing gets through; a hand that hits it pays for it.
            if (source.getAttacker() instanceof PlayerEntity p && source.getSource() == p && !p.isCreative()
                    && this.getWorld() instanceof ServerWorld world) {
                p.damage(this.getDamageSources().thorns(this), 1.0F);
                int quarter = Math.max(1, XpHelper.pointsToNext(p.experienceLevel) / 4);
                XpDrain.drain(world, p, quarter, this.sink, 0.3, 4, 0.5);
                this.playSound(SoundEvents.ENTITY_SHULKER_HURT_CLOSED, 0.8F, 1.3F);
            } else {
                this.playSound(SoundEvents.ENTITY_SHULKER_HURT_CLOSED, 0.5F, 1.5F);
            }
            return false;
        }
        boolean hurt = super.damage(source, amount);
        if (hurt) {
            this.hideTicks = HIDE_AFTER_HURT;
            this.dataTracker.set(HIDDEN, true);
        }
        return hurt;
    }

    @Override
    public boolean tryAttack(Entity target) {
        if (this.isHidden()) return false;
        boolean bit = super.tryAttack(target);
        if (bit && target instanceof PlayerEntity p && this.getWorld() instanceof ServerWorld world) {
            int level = p.experienceLevel;
            int points = XpHelper.pointsForLevel(level) - XpHelper.pointsForLevel(Math.max(0, level - DRAIN_LEVELS));
            if (points <= 0) points = XpHelper.totalPoints(p);
            XpDrain.drain(world, p, points, this.sink, 0.45, 6, 0.6);
            world.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENTITY_ENDERMAN_SCREAM, SoundCategory.HOSTILE, 0.25F, 1.8F);
        }
        return bit;
    }

    @Override
    public void onDeath(DamageSource source) {
        super.onDeath(source);
        if (this.getWorld() instanceof ServerWorld world && this.storedXp > 0) {
            // Everything it ever drank comes back out.
            ExperienceOrbEntity.spawn(world, this.getPos().add(0, 0.4, 0), this.storedXp);
            this.storedXp = 0;
        }
    }

    /** Not a spider's start: no rider, no effects. */
    @Override
    public @Nullable net.minecraft.entity.EntityData initialize(net.minecraft.world.ServerWorldAccess world, net.minecraft.world.LocalDifficulty difficulty,
                                                                net.minecraft.entity.SpawnReason reason, @Nullable net.minecraft.entity.EntityData data, @Nullable NbtCompound nbt) {
        net.minecraft.entity.EntityData out = super.initialize(world, difficulty, reason, data, nbt);
        for (var rider : this.getPassengerList()) rider.discard();
        this.clearStatusEffects();
        return out;
    }

    // ------------------------------------------------------------------ sounds

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return this.isHidden() ? null : SoundEvents.BLOCK_HONEY_BLOCK_SLIDE;
    }

    @Override
    protected float getSoundVolume() {
        return 0.4F;
    }

    @Override
    public float getSoundPitch() {
        return 0.5F + this.random.nextFloat() * 0.1F;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_SLIME_HURT_SMALL;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_SLIME_DEATH_SMALL;
    }

    @Override
    protected void playStepSound(net.minecraft.util.math.BlockPos pos, net.minecraft.block.BlockState state) {
        this.playSound(SoundEvents.BLOCK_HONEY_BLOCK_STEP, 0.15F, 0.6F);
    }

    // ------------------------------------------------------------------ saving

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("StoredXp", this.storedXp);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        this.storedXp = nbt.getInt("StoredXp");
    }
}
