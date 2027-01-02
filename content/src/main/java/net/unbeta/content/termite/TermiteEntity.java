package net.unbeta.content.termite;

import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.TemptGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.SpiderNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Termites: a tiny wood pest, harmless to you (it bites back once if you hit it) but hard on wooden builds.
 *
 * It crawls over walls and ceilings as spiders do (it is built on the spider, so Nyf's Spiders moves it too). It gets hungry over half a day, and once it's empty it must eat three wood blocks,
 * one after another, before it does anything else; a termite close by that's less than three quarters full may catch
 * the urge too (half the time). Chests, wooden doors, signs, anything redstone can work (trapdoors, buttons, fence
 * gates, pressure plates), and anything a Lockey'd door protects are never eaten. Wooden tools, sticks and saplings
 * lure it, as wheat lures a cow, and dropped on the ground it eats them (a quarter of its hunger), though not while
 * it's out for wood.
 */
public class TermiteEntity extends net.minecraft.entity.mob.SpiderEntity {

    /** Ticks from full to empty: two and a half minutes. */
    static final int HUNGER_TICKS = 3000;
    static final int WOOD_PER_BINGE = 3;
    static final int REACH = 10;

    /** 1 full, 0 empty. */
    private float hunger;
    /** Wood still to eat in this binge (0: not on one). */
    private int binge;
    /** The wood it's going for (so two termites don't chew the same block). */
    private @Nullable BlockPos eating;
    private @Nullable LivingEntity biteBack;
    private @Nullable UUID biteBackId;

    public TermiteEntity(EntityType<? extends net.minecraft.entity.mob.SpiderEntity> type, World world) {
        super(type, world);
        this.hunger = 0.2F + this.random.nextFloat() * 0.6F;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 4.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.25)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 1.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 16.0);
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

    /** Not a monster: it stays in peaceful, and doesn't seek out the dark. */
    @Override
    protected boolean isDisallowedInPeaceful() {
        return false;
    }

    @Override
    public float getPathfindingFavor(BlockPos pos, net.minecraft.world.WorldView world) {
        return 0.0F;
    }

    /** Termites do get caught in cobwebs (spiders don't). */
    @Override
    public void slowMovement(BlockState state, Vec3d multiplier) {
        this.onLanding();
        this.movementMultiplier = multiplier;
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(1, new BiteBackGoal());
        this.goalSelector.add(2, new EatWoodGoal());
        this.goalSelector.add(3, new EatDroppedGoal());
        this.goalSelector.add(4, new TemptGoal(this, 1.0, lures(), false) {
            @Override
            public boolean canStart() {
                return TermiteEntity.this.binge == 0 && super.canStart();
            }
        });
        this.goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        this.goalSelector.add(6, new LookAroundGoal(this));
    }

    // ------------------------------------------------------------------ what lures them, what they eat

    /** Wooden tools, sticks and saplings. */
    public static boolean isLure(ItemStack stack) {
        return stack.isOf(Items.STICK) || stack.isIn(ItemTags.SAPLINGS) || stack.isOf(Items.WOODEN_SWORD) || stack.isOf(Items.WOODEN_PICKAXE)
                || stack.isOf(Items.WOODEN_AXE) || stack.isOf(Items.WOODEN_SHOVEL) || stack.isOf(Items.WOODEN_HOE);
    }

    private static Ingredient lures() {
        return Ingredient.ofStacks(Registries.ITEM.stream().map(ItemStack::new).filter(TermiteEntity::isLure));
    }

    /**
     * Wood a termite will eat: logs, planks, and wooden stairs, slabs and fences. Never chests, doors, signs, or
     * anything redstone can work (they have block entities or aren't in these groups), nor anything a Lockey'd door
     * protects.
     */
    public static boolean edible(ServerWorld world, BlockPos pos, BlockState state) {
        if (state.hasBlockEntity() || state.getBlock() instanceof AbstractSignBlock) return false;
        boolean wood = state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.PLANKS) || state.isIn(BlockTags.WOODEN_STAIRS)
                || state.isIn(BlockTags.WOODEN_SLABS) || state.isIn(BlockTags.WOODEN_FENCES);
        if (!wood) return false;
        return !net.unbeta.content.lockey.LockeyDoors.isProtected(world, pos);
    }

    // ------------------------------------------------------------------ hunger

    public float hunger() {
        return this.hunger;
    }

    public boolean bingeing() {
        return this.binge > 0;
    }

    /** Out for wood: three blocks. Those close by that are less than three quarters full may catch it (half the time). */
    public void startBinge(boolean spread) {
        if (this.binge > 0) return;
        this.binge = WOOD_PER_BINGE;
        if (!spread || !(this.getWorld() instanceof ServerWorld world)) return;
        for (TermiteEntity other : world.getEntitiesByClass(TermiteEntity.class, this.getBoundingBox().expand(8), t -> t != this)) {
            if (other.binge == 0 && other.hunger < 0.75F && this.random.nextBoolean()) other.startBinge(true);
        }
    }

    void fed(float amount) {
        this.hunger = Math.min(1.0F, this.hunger + amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.getWorld().isClient) {
            if (this.hunger > 0) this.hunger = Math.max(0.0F, this.hunger - 1.0F / HUNGER_TICKS);
            if (this.hunger <= 0 && this.binge == 0) this.startBinge(true);
        }
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    // ------------------------------------------------------------------ biting back (once)

    @Override
    public boolean damage(DamageSource source, float amount) {
        boolean hurt = super.damage(source, amount);
        if (hurt && source.getAttacker() instanceof LivingEntity attacker && attacker != this
                && !(attacker instanceof PlayerEntity p && (p.isCreative() || p.isSpectator()))) {
            this.biteBack = attacker;
            this.biteBackId = attacker.getUuid();
        }
        return hurt;
    }

    // ------------------------------------------------------------------ sounds (small and dry)

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_SILVERFISH_AMBIENT;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_SILVERFISH_HURT;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_SILVERFISH_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        this.playSound(SoundEvents.ENTITY_SILVERFISH_STEP, 0.1F, 1.6F);
    }

    @Override
    public float getSoundPitch() {
        return 1.6F + this.random.nextFloat() * 0.2F;
    }

    @Override
    protected float getSoundVolume() {
        return 0.3F;
    }

    // ------------------------------------------------------------------ saving

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putFloat("Hunger", this.hunger);
        nbt.putInt("Binge", this.binge);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("Hunger")) this.hunger = nbt.getFloat("Hunger");
        this.binge = nbt.getInt("Binge");
    }

    // ------------------------------------------------------------------ goals

    /** Goes after whatever hit it, bites once, and goes back to its business. */
    private class BiteBackGoal extends Goal {
        private int time;

        BiteBackGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            TermiteEntity t = TermiteEntity.this;
            if (t.biteBack == null && t.biteBackId != null && t.getWorld() instanceof ServerWorld w && w.getEntity(t.biteBackId) instanceof LivingEntity l) t.biteBack = l;
            return t.biteBack != null && t.biteBack.isAlive();
        }

        @Override
        public void start() {
            this.time = 0;
        }

        @Override
        public boolean shouldContinue() {
            return TermiteEntity.this.biteBack != null && TermiteEntity.this.biteBack.isAlive() && this.time < 200;
        }

        @Override
        public void stop() {
            TermiteEntity.this.biteBack = null;
            TermiteEntity.this.biteBackId = null;
            TermiteEntity.this.getNavigation().stop();
        }

        @Override
        public void tick() {
            TermiteEntity t = TermiteEntity.this;
            LivingEntity target = t.biteBack;
            if (target == null) return;
            this.time++;
            t.getLookControl().lookAt(target);
            if (this.time % 10 == 1) t.getNavigation().startMovingTo(target, 1.2);
            if (t.squaredDistanceTo(target) < 1.6 && t.getBoundingBox().expand(0.6).intersects(target.getBoundingBox())) {
                t.tryAttack(target);
                t.swingHand(net.minecraft.util.Hand.MAIN_HAND);
                t.biteBack = null;
                t.biteBackId = null;
            }
        }
    }

    /** The binge: three wood blocks, nearest first. */
    private class EatWoodGoal extends Goal {
        private @Nullable BlockPos wood;
        private int chewing, trying, idle;
        private final Set<Long> unreachable = new HashSet<>();

        EatWoodGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            if (TermiteEntity.this.binge <= 0) return false;
            if (this.idle > 0) {
                this.idle--;
                return false;
            }
            this.wood = this.find();
            if (this.wood == null) {
                this.idle = 100;   // nothing to eat: stays hungry, looks again in a while
                this.unreachable.clear();
            }
            return this.wood != null;
        }

        @Override
        public void start() {
            this.chewing = 0;
            this.trying = 0;
            TermiteEntity.this.eating = this.wood;
            this.go();
        }

        @Override
        public boolean shouldContinue() {
            return this.wood != null && TermiteEntity.this.binge > 0;
        }

        @Override
        public void stop() {
            TermiteEntity.this.eating = null;
            if (this.wood != null && this.chewing > 0) TermiteEntity.this.getWorld().setBlockBreakingInfo(TermiteEntity.this.getId(), this.wood, -1);
            this.wood = null;
        }

        @Override
        public void tick() {
            TermiteEntity t = TermiteEntity.this;
            if (!(t.getWorld() instanceof ServerWorld world) || this.wood == null) return;
            BlockState state = world.getBlockState(this.wood);
            if (!edible(world, this.wood, state)) {
                this.wood = null;
                return;
            }
            Vec3d centre = Vec3d.ofCenter(this.wood);
            t.getLookControl().lookAt(centre);
            boolean close = t.getBoundingBox().expand(1.0).intersects(new net.minecraft.util.math.Box(this.wood));
            if (!close) {
                this.chewing = 0;
                if (++this.trying > 240) {
                    this.unreachable.add(this.wood.asLong());
                    this.wood = null;
                } else if (this.trying % 20 == 0 && t.getNavigation().isIdle()) {
                    this.go();
                }
                return;
            }
            t.getNavigation().stop();
            this.chewing++;
            world.setBlockBreakingInfo(t.getId(), this.wood, Math.min(9, this.chewing / 6));
            if (this.chewing % 8 == 0) world.playSound(null, this.wood, SoundEvents.BLOCK_WOOD_HIT, SoundCategory.BLOCKS, 0.5F, 1.4F);
            if (this.chewing >= 60) {
                world.setBlockBreakingInfo(t.getId(), this.wood, -1);
                world.breakBlock(this.wood, false, t);
                if (t.random.nextFloat() < net.unbeta.content.sawdust.Sawdust.FROM_TERMITE) {
                    net.minecraft.block.Block.dropStack(world, this.wood, new ItemStack(net.unbeta.content.sawdust.Sawdust.ITEM));
                }
                Termites.forget(world, this.wood);
                t.fed(1.0F / WOOD_PER_BINGE);
                t.binge--;
                this.wood = null;
                t.eating = null;
            }
        }

        /** Heads for an open spot against the wood (on top, beside, or under it): somewhere it can cling. */
        private void go() {
            TermiteEntity t = TermiteEntity.this;
            if (this.wood == null) return;
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.values()) {
                BlockPos p = this.wood.offset(d);
                if (!t.getWorld().getBlockState(p).getCollisionShape(t.getWorld(), p).isEmpty()) continue;
                double dist = p.getSquaredDistance(t.getPos());
                if (dist < bestD) {
                    bestD = dist;
                    best = p;
                }
            }
            if (best == null) {
                this.unreachable.add(this.wood.asLong());
                this.wood = null;
                return;
            }
            // Right up to it (not "near enough", which can leave it a block short on a wall).
            var path = t.getNavigation().findPathTo(best, 0);
            if (path != null) t.getNavigation().startMovingAlong(path, 1.1);
        }

        private @Nullable BlockPos find() {
            TermiteEntity t = TermiteEntity.this;
            if (!(t.getWorld() instanceof ServerWorld world)) return null;
            BlockPos c = t.getBlockPos();
            Set<Long> taken = new HashSet<>();
            for (TermiteEntity other : world.getEntitiesByClass(TermiteEntity.class, t.getBoundingBox().expand(REACH * 2), o -> o != t && o.eating != null)) {
                taken.add(other.eating.asLong());
            }
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            for (BlockPos p : BlockPos.iterate(c.add(-REACH, -REACH / 2, -REACH), c.add(REACH, REACH / 2, REACH))) {
                double d = p.getSquaredDistance(c);
                if (d >= bestD || this.unreachable.contains(p.asLong()) || taken.contains(p.asLong())) continue;
                if (edible(world, p, world.getBlockState(p))) {
                    best = p.toImmutable();
                    bestD = d;
                }
            }
            return best;
        }
    }

    /** A lure dropped on the ground: goes to it and eats it (a quarter of its hunger). Not while out for wood. */
    private class EatDroppedGoal extends Goal {
        private @Nullable ItemEntity food;

        EatDroppedGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            TermiteEntity t = TermiteEntity.this;
            if (t.binge > 0 || t.hunger > 0.95F || t.age % 10 != 0) return false;
            this.food = null;
            double best = Double.MAX_VALUE;
            for (ItemEntity item : t.getWorld().getEntitiesByClass(ItemEntity.class, t.getBoundingBox().expand(10, 4, 10), i -> isLure(i.getStack()))) {
                double d = item.squaredDistanceTo(t);
                if (d < best) {
                    best = d;
                    this.food = item;
                }
            }
            return this.food != null;
        }

        @Override
        public boolean shouldContinue() {
            return this.food != null && this.food.isAlive() && TermiteEntity.this.binge == 0;
        }

        @Override
        public void tick() {
            TermiteEntity t = TermiteEntity.this;
            if (this.food == null) return;
            t.getLookControl().lookAt(this.food);
            if (t.age % 10 == 0) t.getNavigation().startMovingTo(this.food, 1.0);
            if (t.getBoundingBox().expand(0.5).intersects(this.food.getBoundingBox())) {
                ItemStack stack = this.food.getStack();
                stack.decrement(1);
                if (stack.isEmpty()) this.food.discard();
                else this.food.setStack(stack);
                t.playSound(SoundEvents.ENTITY_GENERIC_EAT, 0.4F, 1.8F);
                t.fed(0.25F);
                this.food = null;
            }
        }

        @Override
        public void stop() {
            this.food = null;
            TermiteEntity.this.getNavigation().stop();
        }
    }
}
