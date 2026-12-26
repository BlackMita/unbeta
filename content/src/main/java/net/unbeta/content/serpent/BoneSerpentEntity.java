package net.unbeta.content.serpent;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.RangedWeaponItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.TridentItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Bone Serpent: a long skeletal snake of a skull head, a string of ribcage segments and a tail, each segment its
 * own entity following the one in front. It swims through lava as easily as through water, leaps out to bite (stealing
 * something now and then: armour and weapons first, less likely each time), and dives back in.
 *
 * Hit any part of it: they share its health. As it weakens it sheds segments, down to a head with a short tail. Killed,
 * it leaves only its skull (BoneSerpentSkullBlock), holding what it stole; set that alight and it comes back, leaping
 * for the nearest lava or water and growing its body back in the air. Far from any, it flops about, harmless unless
 * bumped into, until it finds some. It never despawns: it may be someone's strongbox.
 */
public class BoneSerpentEntity extends HostileEntity {

    private static final TrackedData<Integer> SEGMENTS = DataTracker.registerData(BoneSerpentEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> STRANDED = DataTracker.registerData(BoneSerpentEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    /** Ribcage segments at full health (plus the tail). */
    public static final int MAX_BODY = 18;
    public static final double SPACING = 0.78;
    static final double SWIM = 0.32;
    static final double CRUISE = 0.14;
    static final int FIND_LIQUID = 48;

    final List<ItemStack> stolen = new ArrayList<>();
    private final List<BoneSerpentPartEntity> parts = new ArrayList<>();
    private int leapCooldown, biteCooldown, wanderTicks;
    private boolean leaping;
    private @Nullable Vec3d wander;
    /** Hops left before it looks for liquid again. */
    private int looks;
    /** The burnhold it belongs to and its place there (BurnholdLife); slot -1: none. */
    public long burnhold;
    public int burnSlot = -1;
    /** Noticing it has got stuck: where it was a second ago, and how long it's to swim about before hunting again. */
    private Vec3d wasAt = Vec3d.ZERO;
    private int restless;
    /** Back from its skull with only a head and tail: its health (and so its body) is growing back. */
    private boolean regrow;
    /** Health while it's only a head and a tail (stranded): 3 hearts. */
    static final float SHORT_HEALTH = 6.0F;

    public BoneSerpentEntity(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
        this.setPersistent();
        this.experiencePoints = 20;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 60.0)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 5.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32.0)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(SEGMENTS, MAX_BODY);
        this.dataTracker.startTracking(STRANDED, false);
    }

    @Override
    protected void initGoals() {
        // It thinks for itself (tickMovement): no goals.
    }

    // ------------------------------------------------------------------ what can hurt it, and keeping it around

    @Override
    public boolean isFireImmune() {
        return true;
    }

    @Override
    public boolean canBreatheInWater() {
        return true;
    }

    /** Not even in peaceful (it only stops hunting): it may be holding someone's things. */
    @Override
    protected boolean isDisallowedInPeaceful() {
        return false;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushAway(Entity entity) {
    }

    public boolean isStranded() {
        return this.dataTracker.get(STRANDED);
    }

    /** How many ribcage segments it has now: fewer as it weakens. Stranded: none (just the tail). */
    public int segments() {
        return this.dataTracker.get(SEGMENTS);
    }

    private int wantedSegments() {
        if (this.isStranded()) return 0;
        return MathHelper.clamp(MathHelper.ceil(MAX_BODY * this.getHealth() / this.getMaxHealth()) - 1, 0, MAX_BODY);
    }

    // ------------------------------------------------------------------ its body

    List<BoneSerpentPartEntity> parts() {
        return this.parts;
    }

    /** Grows or sheds segments to match its health; the tail is always last. */
    private void keepBody(ServerWorld world) {
        int want = this.wantedSegments();
        this.dataTracker.set(SEGMENTS, want);
        this.parts.removeIf(p -> p.isRemoved());
        // Shed: drop body segments from the back (before the tail).
        while (this.bodyCount() > want) {
            BoneSerpentPartEntity gone = this.parts.remove(this.parts.size() - 2);
            world.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.BONE_BLOCK.getDefaultState()),
                    gone.getX(), gone.getY() + 0.4, gone.getZ(), 12, 0.3, 0.3, 0.3, 0.05);
            gone.discard();
        }
        // Grow: add segments (and the tail, if missing) from where the last one is.
        boolean hasTail = !this.parts.isEmpty() && this.parts.get(this.parts.size() - 1).isTail();
        if (!hasTail) {
            BoneSerpentPartEntity tail = BoneSerpents.PART.create(world);
            if (tail == null) return;
            tail.attach(this, true);
            Vec3d at = this.parts.isEmpty() ? this.getPos() : this.parts.get(this.parts.size() - 1).getPos();
            tail.refreshPositionAndAngles(at.x, at.y, at.z, this.getYaw(), 0);
            world.spawnEntity(tail);
            this.parts.add(tail);
        }
        while (this.bodyCount() < want) {
            BoneSerpentPartEntity seg = BoneSerpents.PART.create(world);
            if (seg == null) return;
            seg.attach(this, false);
            BoneSerpentPartEntity tail = this.parts.get(this.parts.size() - 1);
            seg.refreshPositionAndAngles(tail.getX(), tail.getY(), tail.getZ(), tail.getYaw(), 0);
            world.spawnEntity(seg);
            this.parts.add(this.parts.size() - 1, seg);
        }
        for (int i = 0; i < this.parts.size(); i++) this.parts.get(i).setIndex(i);
    }

    private int bodyCount() {
        int n = 0;
        for (BoneSerpentPartEntity p : this.parts) if (!p.isTail()) n++;
        return n;
    }

    /** Each segment keeps its distance from the one in front, and faces it. */
    private void pullBody() {
        Entity front = this;
        for (BoneSerpentPartEntity p : this.parts) {
            Vec3d f = front.getPos();
            Vec3d d = p.getPos().subtract(f);
            double len = d.length();
            double gap = front == this ? SPACING * 1.1 : SPACING;
            Vec3d at = len < 1.0E-4 ? f.add(0, 0, gap) : f.add(d.multiply(gap / len));
            p.follow(at, f);
            front = p;
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!this.getWorld().isClient) for (BoneSerpentPartEntity p : this.parts) p.discard();
    }

    // ------------------------------------------------------------------ moving

    private boolean inLiquid(Vec3d at) {
        FluidState f = this.getWorld().getFluidState(BlockPos.ofFloored(at));
        return f.isIn(FluidTags.LAVA) || f.isIn(FluidTags.WATER);
    }

    private boolean inLiquid() {
        return this.inLiquid(this.getPos().add(0, 0.4, 0));
    }

    @Override
    public void tickMovement() {
        if (this.getWorld().isClient) {
            super.tickMovement();
            return;
        }
        ServerWorld world = (ServerWorld) this.getWorld();
        if (this.leapCooldown > 0) this.leapCooldown--;
        if (this.biteCooldown > 0) this.biteCooldown--;
        boolean wet = this.inLiquid();
        if (wet && this.isStranded()) {
            this.dataTracker.set(STRANDED, false);   // home: the body grows back, and the hunt is on
            this.regrow = true;
            this.playSound(SoundEvents.ENTITY_SKELETON_HORSE_AMBIENT, 1.0F, 0.5F);
        }
        if (this.leaping) {
            this.leap(world, wet);
        } else if (wet) {
            this.swim(world);
        } else {
            this.flop(world);
        }
        // Short means weak: stranded, it has only a head and tail's worth of health. Regrowing, it heals fast, a segment at a time.
        if (this.isStranded() && this.getHealth() > SHORT_HEALTH) this.setHealth(SHORT_HEALTH);
        if (this.regrow && !this.isStranded()) {
            this.heal(1.5F);
            if (this.getHealth() >= this.getMaxHealth()) this.regrow = false;
        }
        this.keepBody(world);
        this.pullBody();
        this.updateLimbs(false);
    }

    /** In lava or water: swims through it as through air, after its prey or about the lake. */
    private void swim(ServerWorld world) {
        this.setNoGravity(true);
        // Hardly moved in the last second (nosing against rock, or under someone it can't reach): off somewhere else.
        if (this.restless > 0) this.restless--;
        if (this.age % 20 == 0) {
            if (this.getPos().squaredDistanceTo(this.wasAt) < 0.6) {
                this.restless = 40 + this.random.nextInt(30);
                this.pickWander(world);
            }
            this.wasAt = this.getPos();
        }
        PlayerEntity prey = this.prey(world);
        if (prey != null && this.restless > 0 && this.getPos().squaredDistanceTo(prey.getPos()) > 16) prey = null;
        Vec3d goal;
        double speed = CRUISE;
        if (prey != null) {
            speed = SWIM;
            goal = prey.getPos().add(0, prey.getHeight() * 0.6, 0);
            double flat = Math.hypot(goal.x - this.getX(), goal.z - this.getZ());
            boolean nearTop = !this.inLiquid(this.getPos().add(0, 1.6, 0));
            if (this.inLiquid(goal)) {
                if (this.getBoundingBox().expand(0.6).intersects(prey.getBoundingBox())) this.bite(prey, true);
            } else if (nearTop && flat < 11 && this.leapCooldown == 0) {
                this.launch(goal, 1.5);   // out it comes
                return;
            } else {
                // Prey is out of reach above: round and round beneath it, at the top of the liquid, until it can leap.
                double a = this.age * 0.06 + this.getId();
                goal = new Vec3d(goal.x + Math.cos(a) * 5, this.getY() + (nearTop ? 0 : 1.5), goal.z + Math.sin(a) * 5);
            }
        } else {
            if (this.wander == null || --this.wanderTicks <= 0 || this.getPos().squaredDistanceTo(this.wander) < 2) this.pickWander(world);
            goal = this.wander != null ? this.wander : this.getPos();
            // Now and then: a leap up into another lake close by.
            if (this.leapCooldown == 0 && this.random.nextInt(900) == 0) {
                Vec3d up = this.findLiquid(world, 24, -4, 24, 1500);
                if (up != null) {
                    this.launch(up, 2.5);
                    return;
                }
            }
        }
        Vec3d to = goal.subtract(this.getPos());
        Vec3d want = to.lengthSquared() > speed * speed ? to.normalize().multiply(speed) : to;
        Vec3d v = this.getVelocity().multiply(0.75).add(want.multiply(0.35));
        if (v.length() > speed) v = v.normalize().multiply(speed);
        // Stay in the liquid: never swim out of it (unless leaping).
        if (!this.inLiquid(this.getPos().add(v).add(0, 0.4, 0))) {
            if (this.inLiquid(this.getPos().add(v.x, 0.4, v.z))) {
                v = new Vec3d(v.x, 0, v.z);                              // only too high (or too low): along it, then
            } else {
                v = new Vec3d(v.x * 0.3, 0, v.z * 0.3);                  // the shore: turn back
                this.wander = null;
            }
        }
        this.setVelocity(v);
        this.move(MovementType.SELF, v);
        if (this.horizontalCollision) this.wander = null;
        this.face(v);
    }

    /** Through the air: a leap, ballistic, biting whatever it meets; it lands back in liquid (or on the ground). */
    private void leap(ServerWorld world, boolean wet) {
        this.setNoGravity(false);
        Vec3d v = this.getVelocity().add(0, -0.08, 0).multiply(0.985, 0.98, 0.985);
        this.setVelocity(v);
        this.move(MovementType.SELF, v);
        this.face(v);
        PlayerEntity prey = this.prey(world);
        if (prey != null && this.getBoundingBox().expand(0.5).intersects(prey.getBoundingBox())) this.bite(prey, true);
        if (this.age % 2 == 0) world.spawnParticles(this.wasInLava() ? ParticleTypes.LAVA : ParticleTypes.SPLASH, this.getX(), this.getY(), this.getZ(), 1, 0.1, 0.1, 0.1, 0);
        boolean falling = v.y < 0;
        if ((wet && falling) || this.isOnGround()) {
            this.leaping = false;
            this.leapCooldown = 50 + this.random.nextInt(30);
            if (wet) this.playSound(this.isInLava() ? SoundEvents.ENTITY_GENERIC_BURN : SoundEvents.ENTITY_GENERIC_SPLASH, 1.0F, 0.7F);
        }
    }

    private boolean wasInLava() {
        return this.isInLava() || this.getWorld().getFluidState(this.getBlockPos().down()).isIn(FluidTags.LAVA);
    }

    /** Out of any liquid: flops about. Stranded (revived far from any), it hops toward liquid if it knows of some. */
    private void flop(ServerWorld world) {
        this.setNoGravity(false);
        Vec3d v = this.getVelocity().add(0, -0.08, 0).multiply(0.9, 0.98, 0.9);
        if (this.isOnGround() && this.random.nextInt(this.isStranded() ? 12 : 6) == 0) {
            if (--this.looks <= 0) {
                this.looks = 5;
                Vec3d near = this.findLiquid(world, FIND_LIQUID / 2, 12, 6, 1500);
                if (near != null) {
                    // Found some: up it leaps, its body growing back on the way.
                    this.dataTracker.set(STRANDED, false);
                    this.regrow = true;
                    this.launch(near, 2.5);
                    return;
                }
            }
            Vec3d dir = new Vec3d(this.random.nextDouble() - 0.5, 0, this.random.nextDouble() - 0.5).normalize();
            v = new Vec3d(dir.x * 0.3, 0.42, dir.z * 0.3);
            this.playSound(SoundEvents.BLOCK_BONE_BLOCK_STEP, 1.0F, 0.6F);
        }
        this.setVelocity(v);
        this.move(MovementType.SELF, v);
        this.face(new Vec3d(v.x, 0, v.z));
        // Harmless unless you bump into it.
        for (PlayerEntity p : world.getEntitiesByClass(PlayerEntity.class, this.getBoundingBox().expand(0.1), p -> !p.isCreative() && !p.isSpectator())) {
            this.bite(p, false);
        }
    }

    /** A leap toward a point, high enough to clear the edge, landing about there. */
    private void launch(Vec3d target, double above) {
        Vec3d from = this.getPos();
        double dx = target.x - from.x, dz = target.z - from.z, dy = target.y - from.y;
        double flat = Math.hypot(dx, dz);
        double peak = Math.max(above, dy + above) + flat * 0.12;   // farther: higher
        // Flown ahead of time, with the same pull and drag as leap(): the least push up that clears the peak, and how long
        // it takes to come down to the target.
        double vy = 0.3;
        int ticks = 1;
        for (; vy < 3.5; vy += 0.05) {
            double y = 0, w = vy, top = 0;
            ticks = 0;
            while (ticks < 200) {
                w = (w - 0.08) * 0.98;
                y += w;
                top = Math.max(top, y);
                ticks++;
                if (w < 0 && y <= dy) break;
            }
            if (top >= peak) break;
        }
        double vh = Math.min(2.4, flat * (1 - 0.985) / (0.985 * (1 - Math.pow(0.985, ticks))));
        Vec3d v = flat < 1.0E-3 ? new Vec3d(0, vy, 0) : new Vec3d(dx / flat * vh, vy, dz / flat * vh);
        this.setVelocity(v);
        this.leaping = true;
        this.playSound(SoundEvents.ENTITY_SKELETON_HORSE_AMBIENT_WATER, 1.2F, 0.6F);
        if (this.getWorld() instanceof ServerWorld w) {
            w.spawnParticles(this.isInLava() ? ParticleTypes.LAVA : ParticleTypes.SPLASH, this.getX(), this.getY() + 0.5, this.getZ(), 12, 0.4, 0.2, 0.4, 0.1);
        }
    }

    private void face(Vec3d v) {
        if (v.horizontalLengthSquared() > 1.0E-5) {
            this.setYaw((float) (MathHelper.atan2(v.z, v.x) * MathHelper.DEGREES_PER_RADIAN) - 90.0F);
            this.bodyYaw = this.headYaw = this.getYaw();
        }
        double h = v.horizontalLength();
        if (h > 1.0E-4 || Math.abs(v.y) > 1.0E-4) this.setPitch((float) (-MathHelper.atan2(v.y, h) * MathHelper.DEGREES_PER_RADIAN));
    }

    private void pickWander(ServerWorld world) {
        this.wanderTicks = 60 + this.random.nextInt(80);
        for (int i = 0; i < 40; i++) {
            // Far off first, then closer and closer (small lakes, tight corners).
            double reach = 24 - i * 0.5, deep = i < 20 ? 6 : 1.5;
            Vec3d p = this.getPos().add((this.random.nextDouble() - 0.5) * reach, (this.random.nextDouble() - 0.5) * deep, (this.random.nextDouble() - 0.5) * reach);
            if (this.inLiquid(p.add(0, 0.4, 0)) && this.inLiquid(this.getPos().add(p).multiply(0.5).add(0, 0.4, 0))) {
                this.wander = p;
                return;
            }
        }
        this.wander = null;
    }

    /** The nearest open liquid (lava or water, with room to swim) within reach, or null. */
    private @Nullable Vec3d findLiquid(ServerWorld world, int across, int below, int above, int looks) {
        BlockPos c = this.getBlockPos();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < looks; i++) {
            BlockPos p = c.add(this.random.nextInt(across * 2 + 1) - across, this.random.nextInt(below + above + 1) - below,
                    this.random.nextInt(across * 2 + 1) - across);
            if (!world.isChunkLoaded(p)) continue;
            FluidState f = world.getFluidState(p);
            if (!(f.isIn(FluidTags.LAVA) || f.isIn(FluidTags.WATER)) || !f.isStill()) continue;
            if (!world.getFluidState(p.down()).isIn(f.isIn(FluidTags.LAVA) ? FluidTags.LAVA : FluidTags.WATER)) continue;   // deep enough
            double d = p.getSquaredDistance(c);
            if (d < bestD && d > 4) {
                bestD = d;
                best = p;
            }
        }
        return best == null ? null : Vec3d.ofCenter(best);
    }

    /** A player to go after: close, alive, not in creative; never while stranded. */
    private @Nullable PlayerEntity prey(ServerWorld world) {
        if (this.isStranded() || world.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) return null;
        PlayerEntity p = world.getClosestPlayer(this.getX(), this.getY(), this.getZ(), 24, e -> e instanceof PlayerEntity pl
                && !pl.isCreative() && !pl.isSpectator() && pl.isAlive());
        return p;
    }

    // ------------------------------------------------------------------ biting and stealing

    private void bite(PlayerEntity player, boolean steal) {
        if (this.biteCooldown > 0) return;
        this.biteCooldown = 20;
        if (!this.tryAttack(player)) return;
        this.playSound(SoundEvents.ENTITY_SKELETON_HORSE_DEATH, 1.0F, 1.4F);
        if (steal) this.steal(player);
    }

    /** Takes one thing now and then: armour and weapons first, then anything. Each theft makes the next less likely. */
    private void steal(PlayerEntity player) {
        double chance = 0.6 * Math.pow(0.6, this.stolen.size());
        if (this.random.nextDouble() >= chance) return;
        List<ItemStack> prized = new ArrayList<>();
        List<ItemStack> any = new ArrayList<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty()) continue;
            any.add(s);
            if (s.getItem() instanceof ArmorItem || s.getItem() instanceof SwordItem || s.getItem() instanceof AxeItem
                    || s.getItem() instanceof TridentItem || s.getItem() instanceof RangedWeaponItem) prized.add(s);
        }
        List<ItemStack> from = prized.isEmpty() ? any : prized;
        if (from.isEmpty()) return;
        ItemStack take = from.get(this.random.nextInt(from.size()));
        this.stolen.add(take.copy());
        String name = take.getName().getString();
        take.setCount(0);
        this.playSound(SoundEvents.ENTITY_ITEM_PICKUP, 1.0F, 0.5F);
        net.unbeta.content.unlikelike.UnlikeLikeTheft.sendMessage(player, name + " has been stolen!");
    }

    // ------------------------------------------------------------------ dying: only the skull is left

    @Override
    public void onDeath(DamageSource source) {
        super.onDeath(source);
        if (this.getWorld() instanceof ServerWorld world) {
            if (this.burnSlot >= 0) net.unbeta.content.burnhold.BurnholdLife.serpentDied(world, this.burnhold, this.burnSlot);
            BoneSerpentSkullBlock.leave(world, this, this.stolen);
            this.stolen.clear();
            for (BoneSerpentPartEntity p : this.parts) p.discard();
            this.discard();
        }
    }

    @Override
    protected void dropLoot(DamageSource source, boolean causedByPlayer) {
        // Nothing but the skull.
    }

    /** Back from its skull: leaps for the nearest liquid, regrowing in the air; with none near, it's stranded. */
    void revive(ServerWorld world) {
        this.setHealth(SHORT_HEALTH);
        this.regrow = true;
        Vec3d to = this.findLiquid(world, FIND_LIQUID / 3, 12, 8, 1500);
        if (to == null) to = this.findLiquid(world, FIND_LIQUID, 16, 8, 6000);
        if (to != null) {
            this.dataTracker.set(STRANDED, false);
            this.launch(to, 3.0);
        } else {
            this.dataTracker.set(STRANDED, true);
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.isOf(DamageTypes.IN_WALL) || source.isOf(DamageTypes.DROWN)) return false;
        return super.damage(source, amount);
    }

    // ------------------------------------------------------------------ sounds

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_SKELETON_HORSE_AMBIENT;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_SKELETON_HORSE_HURT;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_SKELETON_HORSE_DEATH;
    }

    @Override
    public float getSoundPitch() {
        return 0.5F + this.random.nextFloat() * 0.1F;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
    }

    // ------------------------------------------------------------------ saving

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        NbtList list = new NbtList();
        for (ItemStack s : this.stolen) list.add(s.writeNbt(new NbtCompound()));
        nbt.put("Stolen", list);
        nbt.putBoolean("Stranded", this.isStranded());
        if (this.regrow) nbt.putBoolean("Regrow", true);
        if (this.burnSlot >= 0) {
            nbt.putLong("Burnhold", this.burnhold);
            nbt.putInt("BurnSlot", this.burnSlot);
        }
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        this.stolen.clear();
        NbtList list = nbt.getList("Stolen", 10);
        for (int i = 0; i < list.size(); i++) this.stolen.add(ItemStack.fromNbt(list.getCompound(i)));
        this.dataTracker.set(STRANDED, nbt.getBoolean("Stranded"));
        this.regrow = nbt.getBoolean("Regrow");
        this.burnhold = nbt.getLong("Burnhold");
        this.burnSlot = nbt.contains("BurnSlot") ? nbt.getInt("BurnSlot") : -1;
    }
}
