package net.unbeta.content.icehold;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.GoToWalkTargetGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;

/**
 * Freeze: a spirit of cold that haunts Iceholds. It floats and circles as Blazes did, and breathes gusts of freezing
 * wind, three at a time (GustEntity). Fire hurts it twice over. It drops Freeze Rods.
 */
public class FreezeEntity extends HostileEntity {

    public static EntityType<FreezeEntity> TYPE;

    private float above = 0.5F;
    private int aboveFor;

    public FreezeEntity(EntityType<? extends FreezeEntity> type, World world) {
        super(type, world);
        this.experiencePoints = 10;
    }

    static void register() {
        Identifier id = new Identifier("unbeta", "freeze");
        TYPE = Registry.register(Registries.ENTITY_TYPE, id, FabricEntityTypeBuilder.<FreezeEntity>create(SpawnGroup.MONSTER, FreezeEntity::new)
                .dimensions(EntityDimensions.changing(0.6F, 1.8F)).trackRangeChunks(8).build());
        FabricDefaultAttributeRegistry.register(TYPE, attributes());
        Item egg = Registry.register(Registries.ITEM, new Identifier("unbeta", "freeze_spawn_egg"), new SpawnEggItem(TYPE, 0x9CC8F5, 0xF4FBFF, new Item.Settings()));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(egg));
    }

    private static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 4)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.23)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(4, new BreatheGoal());
        this.goalSelector.add(5, new GoToWalkTargetGoal(this, 1));
        this.goalSelector.add(7, new WanderAroundFarGoal(this, 1, 0));
        this.goalSelector.add(8, new LookAtEntityGoal(this, PlayerEntity.class, 8));
        this.goalSelector.add(8, new LookAroundGoal(this));
        this.targetSelector.add(1, new RevengeGoal(this).setGroupRevenge());
        this.targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return IceItems.AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return IceItems.HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return IceItems.DEATH;
    }

    @Override
    public float getBrightnessAtEyes() {
        return 1;
    }

    @Override
    public boolean canFreeze() {
        return false;
    }

    @Override
    public boolean handleFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        return super.damage(source, source.isIn(DamageTypeTags.IS_FIRE) ? amount * 2 : amount);
    }

    @Override
    public void tickMovement() {
        if (!this.isOnGround() && this.getVelocity().y < 0) this.setVelocity(this.getVelocity().multiply(1, 0.6, 1));
        if (this.getWorld().isClient) {
            for (int i = 0; i < 2; i++) this.getWorld().addParticle(ParticleTypes.SNOWFLAKE, this.getParticleX(0.6), this.getRandomBodyY(), this.getParticleZ(0.6), 0, -0.02, 0);
            if (this.random.nextInt(4) == 0) this.getWorld().addParticle(ParticleTypes.CLOUD, this.getParticleX(0.5), this.getY() + 0.2, this.getParticleZ(0.5), 0, -0.02, 0);
        }
        super.tickMovement();
    }

    @Override
    protected void mobTick() {
        if (--this.aboveFor <= 0) {
            this.aboveFor = 100;
            this.above = (float) this.random.nextTriangular(0.5, 6.891);
        }
        LivingEntity target = this.getTarget();
        if (target != null && target.getEyeY() > this.getEyeY() + this.above && this.canTarget(target)) {
            Vec3d v = this.getVelocity();
            this.setVelocity(v.add(0, (0.3 - v.y) * 0.3, 0));
            this.velocityDirty = true;
        }
        super.mobTick();
    }

    /** Three seconds' breath drawn in, three gusts, a rest; up close, it strikes. */
    private final class BreatheGoal extends Goal {
        private int breaths, wait, unseen;

        BreatheGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            LivingEntity t = FreezeEntity.this.getTarget();
            return t != null && t.isAlive() && FreezeEntity.this.canTarget(t);
        }

        @Override
        public void start() {
            this.breaths = 0;
        }

        @Override
        public boolean shouldRunEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            this.wait--;
            FreezeEntity self = FreezeEntity.this;
            LivingEntity t = self.getTarget();
            if (t == null) return;
            boolean sees = self.getVisibilityCache().canSee(t);
            this.unseen = sees ? 0 : this.unseen + 1;
            double d = self.squaredDistanceTo(t), range = self.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE);
            if (d < 4) {
                if (!sees) return;
                if (this.wait <= 0) {
                    this.wait = 20;
                    if (self.tryAttack(t)) Frost.chill(t);
                }
                self.getMoveControl().moveTo(t.getX(), t.getY(), t.getZ(), 1);
            } else if (d < range * range && sees) {
                self.getLookControl().lookAt(t, 10, 10);
                if (this.wait > 0) return;
                this.breaths++;
                if (this.breaths == 1) {
                    this.wait = 50;
                    self.playSound(IceItems.AMBIENT, 1.2F, 1.4F);
                    return;
                }
                this.wait = this.breaths <= 4 ? 7 : 90;
                if (this.breaths > 4) {
                    this.breaths = 0;
                    return;
                }
                GustEntity gust = new GustEntity(self.getWorld(), self);
                gust.setPosition(self.getX(), self.getBodyY(0.6), self.getZ());
                gust.setVelocity(t.getX() - self.getX(), t.getBodyY(0.5) - gust.getY(), t.getZ() - self.getZ(), 0.95F, 5);
                self.getWorld().spawnEntity(gust);
                self.playSound(IceItems.GUST, 1.5F, 0.9F + self.random.nextFloat() * 0.2F);
            } else if (this.unseen < 5) {
                self.getMoveControl().moveTo(t.getX(), t.getY(), t.getZ(), 1);
            }
        }
    }
}
