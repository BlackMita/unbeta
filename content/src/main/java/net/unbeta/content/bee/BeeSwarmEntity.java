package net.unbeta.content.bee;

import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.CobwebBlock;
import net.minecraft.block.CropBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.StemBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.TridentItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Bees: a swarm of 3 to 5 tiny bees, one block across, that moves as one. Each bee is one point of health, so you can
 * count what's left of a swarm by eye.
 *
 * They drift through anything that isn't a solid block (leaves, fences, ladders), but not through solid blocks, glass
 * or liquids. Water and lava kill a swarm outright, the cold kills one bee every half second, and only spiders can
 * otherwise hurt them (one bee a bite). Nothing a player does hurts them; it only makes them angry.
 *
 * Angry, they dive at you, past your head, stinging as they go (a heart and some poison), until you get away: under
 * water, behind solid walls, far off, or into the cold. Wearing a lit jack o'lantern makes them leave you alone, and
 * they won't fly near open flames. Once you're dead or gone they turn on whatever else is near. Their anger isn't
 * saved, so a swarm that gets unloaded comes back calm.
 *
 * Calm, they fly between their hive and the flowers and crops near it, helping crops grow and filling the hive with
 * honey (only to look at: a hive always drops the honey it was made with).
 */
public class BeeSwarmEntity extends PathAwareEntity {

    private static final TrackedData<Boolean> ANGRY = DataTracker.registerData(BeeSwarmEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> NECTAR = DataTracker.registerData(BeeSwarmEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    /** Top speed when angry: a little faster than a baby zombie. */
    static final double FAST = 0.30;
    static final double CALM = 0.10;
    static final int FLAME_REACH = 4;

    private @Nullable BlockPos home;
    private @Nullable LivingEntity target;
    private @Nullable UUID targetId;
    private @Nullable BlockPos flower;
    private int flowerTicks, diveTicks, stingCooldown, idleTicks;
    private Vec3d drift = Vec3d.ZERO;
    private final List<BlockPos> flames = new ArrayList<>();

    public BeeSwarmEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        this.noClip = true;
        this.setNoGravity(true);
        this.setPersistent();   // they belong to their hive: never despawn
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 5.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, FAST)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 24.0);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(ANGRY, false);
        this.dataTracker.startTracking(NECTAR, false);
    }

    @Override
    public @Nullable EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, @Nullable EntityData data, @Nullable NbtCompound nbt) {
        this.setHealth(3 + this.random.nextInt(3));
        return super.initialize(world, difficulty, reason, data, nbt);
    }

    public boolean isAngry() {
        return this.dataTracker.get(ANGRY);
    }

    public boolean hasNectar() {
        return this.dataTracker.get(NECTAR);
    }

    /** How many bees are left: one per point of health. */
    public int bees() {
        return Math.max(1, MathHelper.ceil(this.getHealth()));
    }

    public @Nullable BlockPos home() {
        return this.home;
    }

    public void setHome(@Nullable BlockPos home) {
        this.home = home == null ? null : home.toImmutable();
    }

    // ------------------------------------------------------------------ what can and can't touch them

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushAway(Entity entity) {
    }

    @Override
    public boolean isCollidable() {
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isFireImmune() {
        return true;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (this.getWorld().isClient || this.isRemoved()) return false;
        if (source.isOf(DamageTypes.OUT_OF_WORLD) || source.isOf(DamageTypes.GENERIC_KILL)) return super.damage(source, amount);
        Entity attacker = source.getAttacker();
        if (attacker instanceof SpiderEntity spider && isSpider(spider)) {
            // Spiders are the only ones that can hurt bees: a bee a bite.
            this.loseBees(1);
            if (this.isAlive()) this.angerAt(spider);
            return true;
        }
        if (attacker instanceof LivingEntity living && !(attacker instanceof BeeSwarmEntity)) this.angerAt(living);
        return false;
    }

    /** Real spiders (big or cave), not the mobs built on them (termites, Endersnails). */
    static boolean isSpider(Entity e) {
        return e.getType() == EntityType.SPIDER || e.getType() == EntityType.CAVE_SPIDER;
    }

    /** Loses bees: none left, and the swarm is gone. */
    public void loseBees(int n) {
        if (Boolean.getBoolean("unbeta.beedebug")) org.slf4j.LoggerFactory.getLogger("unbeta-bees").info("swarm {} loses {} at {} biome {}", this.getId(), n,
                this.getBlockPos(), this.getWorld().getBiome(this.getBlockPos()).getKey().map(k -> k.getValue().toString()).orElse("?"));
        float left = this.getHealth() - n;
        if (this.getWorld() instanceof ServerWorld world) {
            world.spawnParticles(ParticleTypes.POOF, this.getX(), this.getY() + 0.45, this.getZ(), 2 * n, 0.2, 0.2, 0.2, 0.01);
        }
        if (left <= 0.01F) {
            this.playSound(SoundEvents.ENTITY_BEE_DEATH, 0.6F, 1.6F);
            this.discard();
        } else {
            this.setHealth(left);
            this.playSound(SoundEvents.ENTITY_BEE_HURT, 0.5F, 1.6F);
        }
    }

    /** Makes the swarm go after this one (not players in creative, and not anyone wearing a lit jack o'lantern). */
    public void angerAt(LivingEntity who) {
        if (Boolean.getBoolean("unbeta.beedebug")) org.slf4j.LoggerFactory.getLogger("unbeta-bees").info("swarm {} anger at {} ok {}", this.getId(), who.getName().getString(), canChase(who));
        if (!canChase(who)) return;
        this.target = who;
        this.targetId = who.getUuid();
        this.dataTracker.set(ANGRY, true);
        this.flower = null;
    }

    static boolean canChase(LivingEntity e) {
        if (!e.isAlive() || e instanceof BeeSwarmEntity || e instanceof ArmorStandEntity) return false;
        if (e instanceof PlayerEntity p) {
            if (p.isCreative() || p.isSpectator()) return false;
            if (net.unbeta.content.jackolantern.JackOLanternItems.isLit(p.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD))) return false;
        }
        return !e.isSubmergedInWater();
    }

    // ------------------------------------------------------------------ sounds

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return this.isAngry() ? BeeSwarms.ANGRY_SOUND : BeeSwarms.BUZZ_SOUND;
    }

    @Override
    public int getMinAmbientSoundDelay() {
        return 30;
    }

    @Override
    protected float getSoundVolume() {
        return this.isAngry() ? 0.9F : 0.5F;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_BEE_HURT;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_BEE_DEATH;
    }

    // ------------------------------------------------------------------ moving

    @Override
    public void tickMovement() {
        if (this.getWorld().isClient) {
            super.tickMovement();
            return;
        }
        ServerWorld world = (ServerWorld) this.getWorld();
        this.noClip = true;
        if (this.hazards(world)) return;
        if (this.age % 10 == 0) this.findFlames(world);
        this.watchForTrouble(world);
        Vec3d goal = this.isAngry() ? this.chase(world) : this.wander(world);
        this.steer(world, goal);
        this.updateLimbs(false);
    }

    /** Water, lava and the cold. True if the swarm is gone. */
    private boolean hazards(ServerWorld world) {
        Box box = this.getBoundingBox();
        for (BlockPos p : BlockPos.iterate(BlockPos.ofFloored(box.minX, box.minY, box.minZ), BlockPos.ofFloored(box.maxX - 1.0E-4, box.maxY - 1.0E-4, box.maxZ - 1.0E-4))) {
            if (!world.getFluidState(p).isEmpty()) {
                // Water or lava finishes a swarm off.
                if (Boolean.getBoolean("unbeta.beedebug")) org.slf4j.LoggerFactory.getLogger("unbeta-bees").info("swarm {} drowned at {}", this.getId(), p);
                world.spawnParticles(ParticleTypes.BUBBLE, this.getX(), this.getY() + 0.4, this.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
                this.playSound(SoundEvents.ENTITY_BEE_DEATH, 0.6F, 1.6F);
                this.discard();
                return true;
            }
        }
        if (this.age % 10 == 0 && world.getBiome(this.getBlockPos()).value().isCold(this.getBlockPos())) {
            world.spawnParticles(ParticleTypes.SNOWFLAKE, this.getX(), this.getY() + 0.4, this.getZ(), 4, 0.3, 0.3, 0.3, 0.01);
            this.loseBees(1);
            return this.isRemoved();
        }
        return false;
    }

    /** Swings and shots close by, and someone rushing through the swarm. */
    private void watchForTrouble(ServerWorld world) {
        Box near = new Box(this.getBlockPos()).expand(1.0);
        for (PlayerEntity p : world.getEntitiesByClass(PlayerEntity.class, near, e -> canChase(e))) {
            if (this.isAngry() && this.target == p) continue;
            Hand hand = p.preferredHand == null ? Hand.MAIN_HAND : p.preferredHand;
            ItemStack held = p.getStackInHand(hand);
            boolean weapon = held.getItem() instanceof SwordItem || held.getItem() instanceof AxeItem || held.getItem() instanceof TridentItem;
            if (p.handSwinging && p.handSwingTicks <= 1 && weapon) {
                this.angerAll(world, p);
                continue;
            }
            if (p.getBoundingBox().intersects(this.getBoundingBox()) && rushing(p)) this.angerAll(world, p);
        }
        for (ProjectileEntity shot : world.getEntitiesByClass(ProjectileEntity.class, near, e -> true)) {
            if (shot.getOwner() instanceof LivingEntity owner && !(this.isAngry() && this.target == owner)) this.angerAll(world, owner);
        }
    }

    private static boolean rushing(PlayerEntity p) {
        if (p.isSprinting() || p.isFallFlying()) return true;
        Entity v = p.getVehicle();
        return v != null && v.getVelocity().horizontalLength() > 0.2;
    }

    /** This swarm and the others right around it. */
    private void angerAll(ServerWorld world, LivingEntity who) {
        for (BeeSwarmEntity s : world.getEntitiesByClass(BeeSwarmEntity.class, this.getBoundingBox().expand(6.0), e -> true)) s.angerAt(who);
    }

    /** Open flames close by: fire of any kind, Burnt's burning blocks, lit torches and jack o'lanterns set down. */
    private void findFlames(ServerWorld world) {
        this.flames.clear();
        BlockPos c = this.getBlockPos();
        int r = FLAME_REACH + 2;
        for (BlockPos p : BlockPos.iterate(c.add(-r, -r, -r), c.add(r, r, r))) {
            if (BeeSwarms.isFlame(world.getBlockState(p))) this.flames.add(p.toImmutable());
        }
    }

    private Vec3d chase(ServerWorld world) {
        if (this.target == null && this.targetId != null && world.getEntity(this.targetId) instanceof LivingEntity l) this.target = l;
        if (this.target == null || !canChase(this.target) || this.target.getWorld() != world
                || this.target.squaredDistanceTo(this) > 40 * 40 || this.nearFlame(this.target.getPos(), 0)) {
            this.target = null;
            this.targetId = null;
            // Still angry: anything else close by will do.
            LivingEntity next = world.getClosestEntity(LivingEntity.class, net.minecraft.entity.ai.TargetPredicate.createNonAttackable()
                    .setBaseMaxDistance(16).setPredicate(e -> canChase(e) && !this.nearFlame(e.getPos(), 0)), this, this.getX(), this.getY(), this.getZ(),
                    this.getBoundingBox().expand(16));
            if (next != null) {
                this.target = next;
                this.targetId = next.getUuid();
            }
        }
        if (this.target == null) {
            // Nobody to go after: buzz about, still angry, until something comes by (or they're unloaded and forget).
            return this.getPos().add(this.drift(0.05));
        }
        this.idleTicks = 0;
        if (this.stingCooldown > 0) this.stingCooldown--;
        Vec3d head = this.target.getEyePos().subtract(0, 0.45, 0);
        if (this.diveTicks > 0) {
            // Diving on past the head after a sting, then round again.
            this.diveTicks--;
            return this.getPos().add(this.getVelocity().normalize().multiply(2.0));
        }
        if (this.stingCooldown == 0 && this.getBoundingBox().expand(0.35).intersects(this.target.getBoundingBox())) {
            this.sting(this.target);
            this.stingCooldown = 25;
            this.diveTicks = 10;
        }
        return head;
    }

    private void sting(LivingEntity who) {
        float amount = who instanceof SpiderEntity s && isSpider(s) ? 0.25F : 2.0F;   // spiders shrug most of it off
        boolean hurt = who.damage(this.getDamageSources().mobAttack(this), amount);
        if (Boolean.getBoolean("unbeta.beedebug")) org.slf4j.LoggerFactory.getLogger("unbeta-bees").info("swarm {} stings {} hurt {}", this.getId(), who.getName().getString(), hurt);
        if (hurt) {
            who.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 140, 0), this);
            this.playSound(SoundEvents.ENTITY_BEE_STING, 1.0F, 1.2F);
        }
    }

    private Vec3d wander(ServerWorld world) {
        boolean home = this.home != null && world.isChunkLoaded(this.home) && world.getBlockState(this.home).getBlock() instanceof BeehiveBlock;
        if (this.home != null && world.isChunkLoaded(this.home) && !home) this.home = null;
        if (this.age % 1200 == 0 && this.random.nextInt(this.home == null ? 8 : 40) == 0) BeeSwarms.tryNewNest(world, this);
        if (this.home == null) return this.getPos().add(this.drift(0.06));
        Vec3d front = frontOf(world, this.home);
        boolean out = world.isDay() && !world.isRaining();
        if (!out) {
            this.flower = null;
            return front.add(this.drift(0.03).multiply(0.3));
        }
        if (this.flower == null) {
            if (this.hasNectar()) {
                // Home with it.
                if (this.getPos().squaredDistanceTo(front) < 1.5) {
                    BeeSwarms.addHoney(world, this.home);
                    this.dataTracker.set(NECTAR, false);
                }
                return front;
            }
            if (this.random.nextInt(60) == 0) {
                this.flower = this.findFlower(world);
                this.flowerTicks = 0;
            }
            return front.add(this.drift(0.04).multiply(2.0));
        }
        BlockState state = world.getBlockState(this.flower);
        if (!isFlower(state)) {
            this.flower = null;
            return front;
        }
        Vec3d at = Vec3d.ofBottomCenter(this.flower).add(0, 0.6, 0);
        if (this.getPos().squaredDistanceTo(at) < 1.0) {
            if (++this.flowerTicks > 100) {
                this.flower = null;
                this.dataTracker.set(NECTAR, true);
            } else if (this.flowerTicks % 20 == 0 && this.random.nextInt(3) == 0) {
                this.helpGrow(world);
            }
        }
        return at.add(this.drift(0.02).multiply(0.4));
    }

    private static Vec3d frontOf(ServerWorld world, BlockPos hive) {
        BlockState s = world.getBlockState(hive);
        Direction facing = s.contains(Properties.HORIZONTAL_FACING) ? s.get(Properties.HORIZONTAL_FACING) : Direction.NORTH;
        return Vec3d.ofBottomCenter(hive.offset(facing)).add(0, 0.05, 0);
    }

    static boolean isFlower(BlockState state) {
        return state.isIn(BlockTags.FLOWERS) || state.getBlock() instanceof CropBlock || state.getBlock() instanceof StemBlock
                || state.getBlock() instanceof SweetBerryBushBlock;
    }

    private @Nullable BlockPos findFlower(ServerWorld world) {
        BlockPos c = this.home != null ? this.home : this.getBlockPos();
        for (int i = 0; i < 40; i++) {
            BlockPos p = c.add(this.random.nextInt(25) - 12, this.random.nextInt(9) - 5, this.random.nextInt(25) - 12);
            if (world.isChunkLoaded(p) && isFlower(world.getBlockState(p)) && !this.nearFlame(Vec3d.ofCenter(p), 0)) return p;
        }
        return null;
    }

    /** Pollinating: a crop close by grows a step. */
    private void helpGrow(ServerWorld world) {
        BlockPos c = this.getBlockPos();
        for (BlockPos p : BlockPos.iterate(c.add(-2, -2, -2), c.add(2, 1, 2))) {
            BlockState s = world.getBlockState(p);
            net.minecraft.state.property.IntProperty age = null;
            int max = 0;
            if (s.getBlock() instanceof CropBlock crop) {
                if (crop.isMature(s)) continue;
                world.setBlockState(p, crop.withAge(crop.getAge(s) + 1), 2);
                world.syncWorldEvent(net.minecraft.world.WorldEvents.PLANT_FERTILIZED, p, 0);
                return;
            }
            if (s.getBlock() instanceof StemBlock) { age = StemBlock.AGE; max = StemBlock.MAX_AGE; }
            else if (s.getBlock() instanceof SweetBerryBushBlock) { age = SweetBerryBushBlock.AGE; max = 3; }
            if (age != null && s.get(age) < max) {
                world.setBlockState(p, s.with(age, s.get(age) + 1), 2);
                world.syncWorldEvent(net.minecraft.world.WorldEvents.PLANT_FERTILIZED, p, 0);
                return;
            }
        }
    }

    /** A slowly changing wobble, so the swarm never sits quite still. */
    private Vec3d drift(double size) {
        if (this.age % 20 == 0 || this.drift == Vec3d.ZERO) {
            this.drift = new Vec3d(this.random.nextDouble() - 0.5, (this.random.nextDouble() - 0.5) * 0.6, this.random.nextDouble() - 0.5).multiply(size * 40);
        }
        return this.drift;
    }

    private boolean nearFlame(Vec3d at, double extra) {
        for (BlockPos f : this.flames) if (at.squaredDistanceTo(Vec3d.ofCenter(f)) < (FLAME_REACH + extra) * (FLAME_REACH + extra)) return true;
        return false;
    }

    /** Flies toward the goal, around flames, through what it can go through, and stuck in cobwebs. */
    private void steer(ServerWorld world, Vec3d goal) {
        double top = this.isAngry() ? FAST : CALM;
        Vec3d to = goal.subtract(this.getPos());
        Vec3d want = to.lengthSquared() > top * top ? to.normalize().multiply(top) : to;
        Vec3d v = this.getVelocity().multiply(0.8).add(want.multiply(0.2 + (this.isAngry() ? 0.25 : 0.1)));
        if (v.length() > top) v = v.normalize().multiply(top);
        // Keep clear of flames: never closer to one inside its reach.
        Vec3d next = this.getPos().add(v);
        for (BlockPos f : this.flames) {
            Vec3d fc = Vec3d.ofCenter(f);
            double r = FLAME_REACH;
            if (next.squaredDistanceTo(fc) < r * r && next.squaredDistanceTo(fc) < this.getPos().squaredDistanceTo(fc) + 1.0E-3) {
                Vec3d away = this.getPos().subtract(fc);
                if (away.lengthSquared() < 1.0E-4) away = new Vec3d(1, 0, 0);
                v = away.normalize().multiply(top);
                break;
            }
        }
        if (this.inWeb(world)) v = v.multiply(0.03);
        this.setVelocity(v);
        Vec3d pos = this.getPos();
        double x = pos.x, y = pos.y, z = pos.z;
        if (this.clear(world, x + v.x, y, z)) x += v.x;
        else if (this.clear(world, x, y + top * 0.7, z)) y += top * 0.7;   // over the top of what's in the way
        if (this.clear(world, x, y + v.y, z)) y += v.y;
        if (this.clear(world, x, y, z + v.z)) z += v.z;
        else if (this.clear(world, x, y + top * 0.7, z)) y += top * 0.7;
        this.setPosition(x, y, z);
        if (v.horizontalLengthSquared() > 1.0E-5) this.setYaw((float) (MathHelper.atan2(v.z, v.x) * 180.0 / Math.PI) - 90.0F);
        this.bodyYaw = this.getYaw();
        this.headYaw = this.getYaw();
    }

    /** Whether a swarm can be here: nothing solid (leaves don't count), no liquid, all loaded. */
    private boolean clear(ServerWorld world, double x, double y, double z) {
        Box box = this.getDimensions(this.getPose()).getBoxAt(x, y, z);
        for (BlockPos p : BlockPos.iterate(BlockPos.ofFloored(box.minX, box.minY, box.minZ), BlockPos.ofFloored(box.maxX - 1.0E-4, box.maxY - 1.0E-4, box.maxZ - 1.0E-4))) {
            if (!world.isChunkLoaded(p)) return false;
            if (blocks(world, p)) return false;
            if (!world.getFluidState(p).isEmpty()) return false;
        }
        return y > world.getBottomY() && y < world.getTopY();
    }

    static boolean blocks(World world, BlockPos p) {
        BlockState s = world.getBlockState(p);
        if (s.isAir() || s.getBlock() instanceof LeavesBlock) return false;
        return s.isFullCube(world, p);
    }

    private boolean inWeb(ServerWorld world) {
        Box box = this.getBoundingBox().contract(0.15);
        for (BlockPos p : BlockPos.iterate(BlockPos.ofFloored(box.minX, box.minY, box.minZ), BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ))) {
            if (world.getBlockState(p).getBlock() instanceof CobwebBlock) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ saving (but never the anger)

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (this.home != null) nbt.put("Home", NbtHelper.fromBlockPos(this.home));
        nbt.putBoolean("Nectar", this.hasNectar());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        this.home = nbt.contains("Home") ? NbtHelper.toBlockPos(nbt.getCompound("Home")) : null;
        this.dataTracker.set(NECTAR, nbt.getBoolean("Nectar"));
    }
}
