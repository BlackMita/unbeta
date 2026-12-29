package net.unbeta.content.taser;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.FlyGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.pathing.BirdNavigation;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Taze: a spirit of copper and current that haunts Skyholds (the Freeze's counterpart). It flies after whoever it sees,
 * and within a taser's reach its eyes flash green three times, a second apart, each with a beep; then its darts fly, and
 * it holds them as a taser would. It never hurts anyone. Any blow to it, or by another to the one it holds, breaks its hold.
 */
public class TazeEntity extends HostileEntity {

    public static EntityType<TazeEntity> TYPE;
    public static SoundEvent BEEP, AMBIENT, HURT, DEATH;

    /** Its eyes are green, just now. */
    private static final TrackedData<Boolean> GREEN = DataTracker.registerData(TazeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    private static final int BEEPS = 3, REST = 100, FLAT_REST = 600;
    private static final double CHASE = 0.4, HOVER = 0.2;
    private static final Set<TazeEntity> HOLDING = Collections.newSetFromMap(new WeakHashMap<>());

    private @Nullable LivingEntity held;
    private int battery, rest;

    public TazeEntity(EntityType<? extends TazeEntity> type, World world) {
        super(type, world);
        this.experiencePoints = 10;
        this.moveControl = new Glide(this);
    }

    private static SoundEvent sound(String path) {
        Identifier id = new Identifier("unbeta", path);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }

    public static void register() {
        BEEP = sound("taze_beep");
        AMBIENT = sound("taze_ambient");
        HURT = sound("taze_hurt");
        DEATH = sound("taze_death");
        TYPE = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "taze"), FabricEntityTypeBuilder.<TazeEntity>create(SpawnGroup.MONSTER, TazeEntity::new)
                .dimensions(EntityDimensions.changing(0.6F, 1.8F)).trackRangeChunks(8).build());
        FabricDefaultAttributeRegistry.register(TYPE, attributes());
        Item egg = Registry.register(Registries.ITEM, new Identifier("unbeta", "taze_spawn_egg"), new SpawnEggItem(TYPE, 0xC4683E, 0x6BF07A, new Item.Settings()));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(egg));
        // A blow from anyone frees whoever a Taze holds.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!HOLDING.isEmpty() && source.getAttacker() instanceof LivingEntity by && by != entity) {
                for (TazeEntity t : HOLDING.toArray(new TazeEntity[0])) if (t.held == entity) t.letGo(REST);
            }
            return true;
        });
    }

    private static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.23)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(4, new HuntGoal());
        this.goalSelector.add(7, new FlyGoal(this, 0.2));
        this.goalSelector.add(8, new LookAtEntityGoal(this, PlayerEntity.class, 8));
        this.goalSelector.add(8, new LookAroundGoal(this));
        this.targetSelector.add(1, new RevengeGoal(this));
        this.targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(GREEN, false);
    }

    public boolean isGreen() {
        return this.dataTracker.get(GREEN);
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        BirdNavigation nav = new BirdNavigation(this, world);
        nav.setCanPathThroughDoors(true);
        nav.setCanSwim(true);
        return nav;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return DEATH;
    }

    @Override
    public float getBrightnessAtEyes() {
        return 1;
    }

    @Override
    public boolean handleFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean hasNoGravity() {
        return true;
    }

    /** Lightning is only more of what it's made of. */
    @Override
    public void onStruckByLightning(ServerWorld world, LightningEntity lightning) {}

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.isIn(DamageTypeTags.IS_LIGHTNING)) return false;
        if (this.held != null) this.letGo(REST);
        return super.damage(source, amount);
    }

    @Override
    public void tickMovement() {
        if (this.getWorld().isClient && this.random.nextInt(this.isGreen() ? 1 : 3) == 0) {
            this.getWorld().addParticle(ParticleTypes.ELECTRIC_SPARK, this.getParticleX(0.6), this.getRandomBodyY(), this.getParticleZ(0.6),
                    (this.random.nextDouble() - 0.5) * 0.3, (this.random.nextDouble() - 0.5) * 0.3, (this.random.nextDouble() - 0.5) * 0.3);
        }
        super.tickMovement();
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (this.rest > 0) this.rest--;
        if (this.held == null) return;
        LivingEntity t = this.held;
        if (t != this.getTarget() || !t.isAlive() || t.isRemoved() || t.getWorld() != this.getWorld() || !this.canTarget(t) || this.squaredDistanceTo(t) > Taser.SNAP * Taser.SNAP) this.letGo(REST);
        else if (--this.battery <= 0) this.letGo(FLAT_REST);
        else Taser.hold((ServerWorld) this.getWorld(), this, null, t, null);
    }

    private void letGo(int rest) {
        if (this.held == null) return;
        this.held = null;
        this.rest = rest;
        HOLDING.remove(this);
        this.playSound(SoundEvents.ENTITY_LEASH_KNOT_BREAK, 0.7F, 1.5F);
    }

    private void fire(LivingEntity at) {
        this.playSound(SoundEvents.ENTITY_FISHING_BOBBER_THROW, 0.9F, 1.4F);
        this.held = at;
        this.battery = TaserItem.BATTERY_TICKS;
        HOLDING.add(this);
        at.playSound(SoundEvents.BLOCK_CHAIN_PLACE, 0.8F, 1.4F);
    }

    /** It flies straight and smoothly at whatever speed it's told, in blocks a tick; told nothing, it slows to a hover. */
    private static final class Glide extends MoveControl {
        Glide(TazeEntity taze) {
            super(taze);
        }

        @Override
        public void tick() {
            Vec3d v = this.entity.getVelocity();
            LivingEntity after = this.entity.getTarget();
            if (after != null) {
                // Always face to face with whoever it's after: its eyes are the warning.
                float yaw = (float) (MathHelper.atan2(after.getZ() - this.entity.getZ(), after.getX() - this.entity.getX()) * MathHelper.DEGREES_PER_RADIAN) - 90;
                this.entity.setYaw(this.wrapDegrees(this.entity.getYaw(), yaw, 25));
                this.entity.bodyYaw = this.entity.getYaw();
            }
            if (this.state != State.MOVE_TO) {
                this.entity.setVelocity(v.multiply(0.85));
                return;
            }
            this.state = State.WAIT;
            Vec3d way = new Vec3d(this.targetX - this.entity.getX(), this.targetY - this.entity.getY(), this.targetZ - this.entity.getZ());
            double d = way.length();
            Vec3d want = d < 0.05 ? Vec3d.ZERO : way.multiply(Math.min(this.speed, d * 0.4) / d);
            this.entity.setVelocity(v.add(want.subtract(v).multiply(0.25)));
            if (this.entity.getTarget() == null && way.horizontalLengthSquared() > 0.01) {
                float yaw = (float) (MathHelper.atan2(way.z, way.x) * MathHelper.DEGREES_PER_RADIAN) - 90;
                this.entity.setYaw(this.wrapDegrees(this.entity.getYaw(), yaw, 12));
                this.entity.bodyYaw = this.entity.getYaw();
            }
        }
    }

    /** After its target through the air; near enough, three beeps and the darts. */
    private final class HuntGoal extends Goal {
        private int count, around;
        private float side;

        HuntGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            LivingEntity t = TazeEntity.this.getTarget();
            return t != null && t.isAlive() && TazeEntity.this.canTarget(t);
        }

        @Override
        public boolean shouldRunEveryTick() {
            return true;
        }

        @Override
        public void start() {
            this.count = 0;
        }

        @Override
        public void stop() {
            this.count = 0;
            TazeEntity.this.dataTracker.set(GREEN, false);
            TazeEntity.this.getNavigation().stop();
        }

        @Override
        public void tick() {
            TazeEntity self = TazeEntity.this;
            LivingEntity t = self.getTarget();
            if (t == null) return;
            boolean sees = self.getVisibilityCache().canSee(t);
            double d = self.distanceTo(t);
            self.getLookControl().lookAt(t, 30, 30);
            if (self.held == null && self.rest <= 0 && sees && d <= Taser.REACH - 0.5) {
                int beat = this.count % 20;
                if (this.count == BEEPS * 20) {
                    this.count = 0;
                    self.fire(t);
                } else {
                    if (beat == 0) {
                        self.playSound(BEEP, 1.6F, 0.95F + this.count / 20 * 0.07F);
                        self.playSound(SoundEvents.ENTITY_BLAZE_AMBIENT, 0.5F, 1.7F);
                    }
                    this.count++;
                }
                self.dataTracker.set(GREEN, self.held == null && beat < 10);
            } else {
                // Out of reach or out of sight: it starts its count again, but keeps coming.
                this.count = 0;
                self.dataTracker.set(GREEN, false);
            }
            if (!sees || d > 7) {
                if (self.age % 10 == 0 || self.getNavigation().isIdle()) self.getNavigation().startMovingTo(t, CHASE);
                if (sees && self.getNavigation().isIdle()) self.getMoveControl().moveTo(t.getX(), t.getY() + 1.5, t.getZ(), CHASE);
                return;
            }
            // Near: it hangs about a little above, drifting round.
            self.getNavigation().stop();
            if (this.around-- <= 0) {
                this.around = 30 + self.random.nextInt(50);
                this.side = (self.random.nextFloat() - 0.5F) * 1.6F;
            }
            double a = Math.atan2(self.getZ() - t.getZ(), self.getX() - t.getX()) + this.side * 0.5;
            double bob = Math.sin(self.age * 0.12) * 0.35;
            self.getMoveControl().moveTo(t.getX() + Math.cos(a) * 4.5, t.getY() + 1.6 + bob, t.getZ() + Math.sin(a) * 4.5, HOVER);
        }
    }
}
