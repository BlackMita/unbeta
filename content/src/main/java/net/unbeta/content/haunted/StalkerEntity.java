package net.unbeta.content.haunted;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.LongDoorInteractGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Stalker: what haunts a Haunted Village. It looks like a player, darker, with empty white eyes; one in five lacks an
 * arm, a leg or its head. It wanders in and out of the houses, opening and closing the doors, at times keeping away from
 * the others; it stops and stares at a player, not moving again until they look away or are far off; it lies in a bed
 * for some minutes. And now and then it sprints at a player and takes hold of them (StalkerGrip). It never hurts anyone,
 * nor leaves the village. Struck, it is gone. Very rarely one is seen elsewhere (StalkerSightings).
 */
public class StalkerEntity extends PathAwareEntity {

    public static EntityType<StalkerEntity> TYPE;

    /** What it lacks. */
    public static final int WHOLE = 0, NO_HEAD = 1, NO_RIGHT_ARM = 2, NO_LEFT_ARM = 3, NO_RIGHT_LEG = 4, NO_LEFT_LEG = 5;
    private static final TrackedData<Byte> MISSING = DataTracker.registerData(StalkerEntity.class, TrackedDataHandlerRegistry.BYTE);

    /** It notices a player this close, and is content once they are this far. */
    private static final double NOTICE = 28, FAR = 40;

    private StructureStart village;
    private HauntedArea area;
    private final Set<UUID> noticed = new HashSet<>();

    public StalkerEntity(EntityType<? extends StalkerEntity> type, World world) {
        super(type, world);
        this.experiencePoints = 0;
        if (this.getNavigation() instanceof MobNavigation nav) {
            nav.setCanPathThroughDoors(true);
            nav.setCanEnterOpenDoors(true);
        }
        if (!world.isClient && this.random.nextInt(5) == 0) this.dataTracker.set(MISSING, (byte) (1 + this.random.nextInt(5)));
    }

    public static void register() {
        TYPE = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "stalker"),
                FabricEntityTypeBuilder.<StalkerEntity>create(SpawnGroup.MISC, StalkerEntity::new)
                        .dimensions(EntityDimensions.changing(0.6F, 1.8F)).trackRangeChunks(8).disableSaving().build());
        FabricDefaultAttributeRegistry.register(TYPE, attributes());
    }

    private static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.25)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48);
    }

    // ------------------------------------------------------------------ one seen far from any village

    private StalkerSightings.Kind sighting;
    private ServerPlayerEntity seer;
    private boolean seen;

    /** It is here only to be seen by this player: it does nothing else it does in a village. */
    void sighting(StalkerSightings.Kind kind, ServerPlayerEntity by) {
        this.sighting = kind;
        this.seer = by;
        this.goalSelector.clear(g -> true);
        if (kind == StalkerSightings.Kind.FAR) this.goalSelector.add(0, new SwimGoal(this));
    }

    boolean wasSeen() {
        return this.seen;
    }

    /** How near to the middle of their view it has to be for it to know it is being looked at (about 14 degrees). */
    private static final double LOOKED_AT = 0.97;
    private int since, hiding = -1;

    private void sightingTick(ServerWorld world) {
        ServerPlayerEntity p = this.seer;
        if (p.isRemoved() || !p.isAlive() || p.getWorld() != world) {
            this.discard();
            return;
        }
        double facing = StalkerSightings.facing(p, this.getEyePos()), d = this.distanceTo(p);
        if (this.sighting == StalkerSightings.Kind.BEHIND) {
            if (this.seen) {
                // Half a second, and it's gone.
                if (++this.since >= 10) this.vanish();
            } else if (facing > 0.6 && StalkerSightings.sees(world, p, this.getPos())) {
                this.seen = true;
                this.caveSound(p);
            } else if (this.age > 20 * 40 || d > 12) {
                this.discard();
            }
            return;
        }
        if (d < 10) {
            this.vanish();
            return;
        }
        boolean inView = StalkerSightings.watched(world, this.getPos());
        if (this.hiding >= 0) {
            // Walking off, for cover: gone the moment nobody can see it.
            if (!inView) {
                this.discard();
                return;
            }
            if (++this.hiding > 20 * 60) this.vanish();
            else if (this.getNavigation().isIdle() && this.hiding % 10 == 1) this.hide(world, p);
            return;
        }
        if (!this.seen) {
            if (facing > LOOKED_AT && StalkerSightings.sees(world, p, this.getPos())) {
                this.seen = true;
                this.getNavigation().stop();
            } else if (this.age > 20 * 90 && !inView) {
                this.discard();
            } else if (this.getNavigation().isIdle() && this.random.nextInt(30) == 0) {
                // About its business, out where it can be seen.
                BlockPos to = StalkerSightings.ground(world, this.getBlockX() + this.random.nextInt(21) - 10, this.getBlockZ() + this.random.nextInt(21) - 10);
                if (to != null && to.getSquaredDistance(p.getPos()) > 40 * 40 && StalkerSightings.clear(world, p, to.toCenterPos().add(0, 1, 0))) {
                    this.getNavigation().startMovingTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.8);
                }
            }
            return;
        }
        // It looks back, for three seconds.
        this.getNavigation().stop();
        this.getLookControl().lookAt(p, 30, 60);
        if (++this.since >= 60) {
            this.hiding = 0;
            this.hide(world, p);
        }
    }

    /** Makes for the nearest spot they can't see; or if there is none, straight away from them. */
    private void hide(ServerWorld world, ServerPlayerEntity p) {
        List<BlockPos> spots = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) {
            BlockPos to = StalkerSightings.ground(world, this.getBlockX() + this.random.nextInt(49) - 24, this.getBlockZ() + this.random.nextInt(49) - 24);
            if (to == null || to.getSquaredDistance(p.getPos()) < 24 * 24) continue;
            Vec3d at = Vec3d.ofBottomCenter(to);
            if (!StalkerSightings.clear(world, p, at.add(0, 1.7, 0)) && !StalkerSightings.clear(world, p, at.add(0, 0.4, 0))) spots.add(to);
        }
        spots.sort(java.util.Comparator.comparingDouble(s -> s.getSquaredDistance(this.getPos())));
        for (int i = 0; i < Math.min(5, spots.size()); i++) {
            Path path = this.getNavigation().findPathTo(spots.get(i), 0);
            if (path != null && path.reachesTarget() && this.getNavigation().startMovingAlong(path, 1)) return;
        }
        Vec3d away = this.getPos().subtract(p.getPos()).multiply(1, 0, 1).normalize().multiply(14);
        BlockPos to = StalkerSightings.ground(world, MathHelper.floor(this.getX() + away.x), MathHelper.floor(this.getZ() + away.z));
        if (to != null) this.getNavigation().startMovingTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1);
    }

    private void caveSound(ServerPlayerEntity p) {
        p.networkHandler.sendPacket(new PlaySoundS2CPacket(SoundEvents.AMBIENT_CAVE, SoundCategory.AMBIENT, this.getX(), this.getEyeY(), this.getZ(),
                2.0F, 1.0F, this.random.nextLong()));
    }

    /** Drawn from farther off than other things its size. */
    @Override
    public boolean shouldRender(double distance) {
        return distance < 128 * 128;
    }

    void home(StructureStart start) {
        this.village = start;
        this.area = HauntedArea.of(start);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(MISSING, (byte) WHOLE);
    }

    public int missing() {
        return this.dataTracker.get(MISSING);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putByte("Missing", (byte) this.missing());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("Missing")) this.dataTracker.set(MISSING, nbt.getByte("Missing"));
    }

    // ------------------------------------------------------------------ its name

    private static final String LETTERS = "ABCDEFGHJKLMNOPQRSTUVWXYZabcdefghkmnopqrsuvwxyz0123456789#%&@?";

    /** Six to eight letters that make no sense and never stop changing (nor do they where the game shows them plain). */
    @Override
    public Text getName() {
        java.util.Random r = new java.util.Random((this.age / 3) * 31L + this.getUuid().hashCode());
        StringBuilder name = new StringBuilder();
        for (int i = 6 + r.nextInt(3); i > 0; i--) name.append(LETTERS.charAt(r.nextInt(LETTERS.length())));
        return Text.literal(name.toString()).formatted(Formatting.OBFUSCATED);
    }

    @Override
    public Text getDisplayName() {
        return this.getName();
    }

    // ------------------------------------------------------------------ gone when struck

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (this.getWorld().isClient) return false;
        if (source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            this.discard();
            return true;
        }
        // Falls, fire and the like do nothing to it.
        if (source.getAttacker() == null && source.getSource() == null) return false;
        ServerWorld world = (ServerWorld) this.getWorld();
        ServerPlayerEntity had = StalkerGrip.heldBy(this);
        StructureStart where = this.village;
        this.vanish();
        // Struck by the one it held: free, but somewhere else.
        if (had != null && source.getAttacker() == had && where != null) StalkerSpawns.dragOff(world, where, had);
        return true;
    }

    /** Gone in a puff. */
    void vanish() {
        if (this.isRemoved() || !(this.getWorld() instanceof ServerWorld world)) return;
        StalkerGrip.letGo(this);
        world.spawnParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.9, this.getZ(), 24, 0.2, 0.5, 0.2, 0.01);
        if (this.village != null) StalkerSpawns.struck(world, this.village.getPos());
        this.discard();
    }

    /** Pulled out of bed, it is gone. */
    @Override
    protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (!this.isSleeping()) return super.interactMob(player, hand);
        if (!this.getWorld().isClient) this.vanish();
        return ActionResult.success(this.getWorld().isClient);
    }

    @Override
    public boolean isPushable() {
        return !this.isSleeping() && !this.holding();
    }

    private boolean holding() {
        return !this.getWorld().isClient && StalkerGrip.heldBy(this) != null;
    }

    /** It never leaves the village: pushed or carried out of it, it is gone. */
    @Override
    public void tick() {
        super.tick();
        if (this.sighting != null) {
            if (!this.isRemoved() && this.getWorld() instanceof ServerWorld world) this.sightingTick(world);
            return;
        }
        // Summoned in a village: it is that village's.
        if (this.village == null && this.age == 5 && this.getWorld() instanceof ServerWorld world) {
            StructureStart here = HauntedVillages.nearest(world, this.getBlockPos(), 0);
            if (here != null) this.home(here);
        }
        if (!this.getWorld().isClient && this.village != null && this.area.outside(this.getX(), this.getZ()) > 1.5) this.vanish();
    }

    @Override
    public boolean canBeLeashedBy(PlayerEntity player) {
        return false;
    }

    @Override
    public void slowMovement(BlockState state, Vec3d multiplier) {
        // Cobwebs don't hold it.
    }

    /** It stays while there is anyone in or by the village. */
    @Override
    public void checkDespawn() {
        PlayerEntity near = this.getWorld().getClosestPlayer(this, -1);
        if (near == null || near.squaredDistanceTo(this) > 96 * 96) this.discard();
        else if (this.area != null && this.age % 40 == 0 && this.getWorld().getPlayers().stream().noneMatch(p -> this.area.strength(p.getX(), p.getY(), p.getZ()) > 0)) this.discard();
    }

    // ------------------------------------------------------------------ what it does

    /** Sprinting (on top of the 30% the game adds): a little faster than a player does; and faster still after one who leaps along. */
    private static final double SPRINT = 1.13, FASTEST = 1.4;
    /** One in this many times it sets off, it goes to bed; or keeps away from the others for a while. */
    private static final int BED_ODDS = Integer.getInteger("unbeta.stalker.beds", 7), APART_ODDS = 6;

    private HuntGoal hunt;

    @Override
    protected void initGoals() {
        this.hunt = new HuntGoal();
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(1, this.hunt);
        this.goalSelector.add(2, new BedGoal());
        this.goalSelector.add(3, new StareGoal());
        this.goalSelector.add(4, new LongDoorInteractGoal(this, true));
        this.goalSelector.add(5, new RoamGoal());
    }

    /** Goes for this player, now. */
    void goFor(ServerPlayerEntity p) {
        this.noticed.add(p.getUuid());
        this.hunt.prey = p;
    }

    boolean busy() {
        return this.hunt.prey != null || this.isSleeping() || this.holding();
    }

    /** A way there that never leaves the village; or null. */
    private Path pathInside(BlockPos to) {
        Path path = this.getNavigation().findPathTo(to, 0);
        if (path == null || !path.reachesTarget()) return null;
        if (this.village != null) {
            for (int i = 0; i < path.getLength(); i++) {
                PathNode n = path.getNode(i);
                if (this.area.outside(n.x + 0.5, n.z + 0.5) > 0) return null;
            }
        }
        return path;
    }

    private void doors(boolean opens) {
        if (this.getNavigation() instanceof MobNavigation nav) nav.setCanPathThroughDoors(opens);
    }

    /** Sprints at a player and takes hold. Doors stop it: shut one, and in a few seconds it gives up. */
    private final class HuntGoal extends Goal {
        private ServerPlayerEntity prey;
        private int lost, left, asked;
        private Vec3d was;
        private double pace;

        HuntGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
        }

        @Override
        public boolean canStart() {
            StalkerEntity self = StalkerEntity.this;
            if (self.isSleeping()) return false;
            if (this.prey != null) return true;
            if (self.village == null || ++this.asked % 10 != 0 || !StalkerAmbush.huntDue(self.getWorld(), self.village.getPos())) return false;
            PlayerEntity p = self.getWorld().getClosestPlayer(self.getX(), self.getY(), self.getZ(), 24, e -> e instanceof PlayerEntity q && StalkerGrip.canGrab(q)
                    && !StalkerGrip.held(q) && self.area.contains(q.getX(), q.getY(), q.getZ()));
            if (!(p instanceof ServerPlayerEntity sp)) return false;
            self.doors(false);
            Path path = self.getNavigation().findPathTo(sp, 0);
            self.doors(true);
            if (path == null || !path.reachesTarget()) return false;
            StalkerAmbush.hunted(self.getWorld(), self.village.getPos());
            this.prey = sp;
            return true;
        }

        @Override
        public void start() {
            StalkerEntity.this.doors(false);
            StalkerEntity.this.setSprinting(true);
            this.lost = 0;
            this.left = 20 * 25;
            this.was = null;
            this.pace = 0;
        }

        @Override
        public boolean shouldContinue() {
            StalkerEntity self = StalkerEntity.this;
            if (this.prey == null) return false;
            if (self.holding()) return true;
            return StalkerGrip.canGrab(this.prey) && !StalkerGrip.held(this.prey) && this.prey.getWorld() == self.getWorld() && this.lost < 60 && this.left > 0
                    && (self.area == null || self.area.contains(this.prey.getX(), this.prey.getY(), this.prey.getZ()));
        }

        @Override
        public boolean shouldRunEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            StalkerEntity self = StalkerEntity.this;
            self.getLookControl().lookAt(this.prey, 60, 60);
            if (self.holding()) {
                self.getNavigation().stop();
                self.setSprinting(false);
                return;
            }
            this.left--;
            // How fast they are going (blocks a tick), so as to be a little faster.
            Vec3d at = this.prey.getPos();
            if (this.was != null) this.pace += (Math.min(1, at.subtract(this.was).horizontalLength()) - this.pace) * 0.15;
            this.was = at;
            double speed = MathHelper.clamp(Math.sqrt(this.pace * 1.06 / 2.2) / 0.325, SPRINT, FASTEST);
            boolean sees = self.canSee(this.prey);
            if (sees && self.squaredDistanceTo(this.prey) < 1.7 * 1.7) {
                if (!StalkerGrip.grab(self, this.prey)) this.lost = 1000;
                return;
            }
            if (this.left % 5 == 0) {
                Path path = self.getNavigation().findPathTo(this.prey, 0);
                boolean way = path != null && path.reachesTarget();
                if (way || path != null && sees) self.getNavigation().startMovingAlong(path, speed);
                this.lost = way ? 0 : this.lost + 5;
            }
            self.getNavigation().setSpeed(speed);
        }

        @Override
        public void stop() {
            this.prey = null;
            StalkerEntity.this.setSprinting(false);
            StalkerEntity.this.doors(true);
            StalkerEntity.this.getNavigation().stop();
        }
    }

    /** Lies in a bed for 4 to 9 minutes. Come close enough to touch it, and half the time it is up and off, sprinting. */
    private final class BedGoal extends Goal {
        private BlockPos bed;
        private int left, walk, flee, asked;
        private boolean bolts;

        BedGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
        }

        @Override
        public boolean canStart() {
            StalkerEntity self = StalkerEntity.this;
            if (self.village == null || ++this.asked % 50 != 0 || self.random.nextInt(BED_ODDS) != 0 || !(self.getWorld() instanceof ServerWorld world)) return false;
            this.bed = StalkerSpawns.bed(world, self.village, self.random, self.getBlockPos());
            if (this.bed == null) return false;
            Path path = self.getNavigation().findPathTo(this.bed, 1);
            return path != null && path.reachesTarget() && self.getNavigation().startMovingAlong(path, 0.9);
        }

        @Override
        public void start() {
            StalkerEntity self = StalkerEntity.this;
            this.walk = 20 * 30;
            this.flee = 0;
            this.left = 20 * (240 + self.random.nextInt(301));
            this.bolts = self.random.nextBoolean();
        }

        @Override
        public boolean canStop() {
            return !StalkerEntity.this.isSleeping() && this.flee <= 0;
        }

        @Override
        public boolean shouldContinue() {
            return this.left > 0 && this.walk > 0;
        }

        @Override
        public boolean shouldRunEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            StalkerEntity self = StalkerEntity.this;
            if (this.flee > 0) {
                if (--this.flee == 0 || self.getNavigation().isIdle()) this.left = 0;
                return;
            }
            if (!self.isSleeping()) {
                this.walk--;
                if (self.getBlockPos().isWithinDistance(this.bed, 2.3)) {
                    if (!StalkerSpawns.freeBed(self.getWorld(), this.bed)) {
                        this.left = 0;
                        return;
                    }
                    self.getNavigation().stop();
                    self.sleep(this.bed);
                    // (Not marked as taken: nothing would clear that if the village were left while it lay there.)
                    var state = self.getWorld().getBlockState(this.bed);
                    self.getWorld().setBlockState(this.bed, state.with(BedBlock.OCCUPIED, false), 3);
                } else if (self.getNavigation().isIdle()) {
                    this.walk = 0;
                }
                return;
            }
            this.left--;
            self.getNavigation().stop();
            if (!this.bolts) return;
            PlayerEntity p = self.getWorld().getClosestPlayer(self.getX(), self.getY(), self.getZ(), 4.5, e -> !e.isSpectator() && self.canSee(e));
            if (p == null) return;
            // Up, and off to somewhere far from them.
            self.wakeUp();
            BlockPos best = null;
            for (int i = 0; i < 12; i++) {
                BlockPos to = self.somewhere(28);
                if (to != null && (best == null || p.squaredDistanceTo(to.toCenterPos()) > p.squaredDistanceTo(best.toCenterPos())) && self.pathInside(to) != null) best = to;
            }
            if (best == null || !self.getNavigation().startMovingAlong(self.pathInside(best), SPRINT)) {
                this.left = 0;
                return;
            }
            self.setSprinting(true);
            this.flee = 20 * 8;
        }

        @Override
        public void stop() {
            StalkerEntity self = StalkerEntity.this;
            if (self.isSleeping()) self.wakeUp();
            self.setSprinting(false);
            self.getNavigation().stop();
        }
    }

    /** Somewhere to go: inside a house more often than not, else on the ground outside; or null. */
    private BlockPos somewhere(int within) {
        if (!(this.getWorld() instanceof ServerWorld world)) return null;
        if (this.village != null && this.random.nextInt(5) < 3) return StalkerSpawns.inHouse(world, this.village, this.random, this.getBlockPos(), within * 2);
        int x = this.getBlockX() + this.random.nextInt(within * 2 + 1) - within, z = this.getBlockZ() + this.random.nextInt(within * 2 + 1) - within;
        return StalkerSpawns.ground(world, this.area != null ? this.area : HauntedArea.square(this.getBlockX(), this.getBlockZ(), 64), x, z);
    }

    /** The player is looking its way, with nothing in between. */
    private boolean watchedBy(PlayerEntity p) {
        Vec3d to = this.getEyePos().subtract(p.getEyePos());
        return to.normalize().dotProduct(p.getRotationVec(1)) > 0.6 && p.canSee(this);
    }

    private final class StareGoal extends Goal {
        private PlayerEntity at;
        private boolean watched;
        private int unwatched, quiet, asked;

        StareGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
        }

        @Override
        public boolean canStart() {
            StalkerEntity self = StalkerEntity.this;
            if (this.quiet > 0) this.quiet--;
            if (++this.asked % 3 != 0) return false;
            PlayerEntity p = self.getWorld().getClosestPlayer(self.getX(), self.getY(), self.getZ(), NOTICE, e -> !e.isSpectator() && self.canSee(e));
            if (p == null) return false;
            boolean first = self.noticed.add(p.getUuid());
            if (first && p instanceof ServerPlayerEntity sp) {
                sp.networkHandler.sendPacket(new PlaySoundS2CPacket(SoundEvents.AMBIENT_CAVE, SoundCategory.AMBIENT, self.getX(), self.getEyeY(), self.getZ(),
                        2.0F, 1.0F, self.random.nextLong()));
            }
            if (!first && (this.quiet > 0 || self.random.nextInt(20) != 0)) return false;
            this.at = p;
            return true;
        }

        @Override
        public void start() {
            StalkerEntity.this.getNavigation().stop();
            this.watched = false;
            this.unwatched = 0;
        }

        @Override
        public boolean shouldContinue() {
            if (!this.at.isAlive() || this.at.isSpectator() || this.at.getWorld() != StalkerEntity.this.getWorld()
                    || StalkerEntity.this.squaredDistanceTo(this.at) > FAR * FAR) return false;
            // Once they have looked: until they look away. If they never do: half a minute.
            return this.unwatched < (this.watched ? 15 : 600);
        }

        @Override
        public boolean shouldRunEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            StalkerEntity self = StalkerEntity.this;
            self.getNavigation().stop();
            self.getLookControl().lookAt(this.at, 30, 60);
            if (self.watchedBy(this.at)) {
                this.watched = true;
                this.unwatched = 0;
            } else {
                this.unwatched++;
            }
        }

        @Override
        public void stop() {
            this.at = null;
            this.quiet = this.getTickCount(120 + StalkerEntity.this.random.nextInt(300));
        }
    }

    /** From house to house, and about the streets, with a rest at each; for a while at a time, away from the others. */
    private final class RoamGoal extends Goal {
        private int rest;
        private long apart;
        /** Times running it found nowhere to go. */
        private int trapped;

        RoamGoal() {
            this.setControls(EnumSet.of(Control.MOVE));
        }

        @Override
        public boolean canStart() {
            if (this.rest > 0) {
                this.rest--;
                return false;
            }
            StalkerEntity self = StalkerEntity.this;
            if (!(self.getWorld() instanceof ServerWorld world)) return false;
            long now = world.getTime();
            if (now > this.apart && self.random.nextInt(APART_ODDS) == 0) this.apart = now + 20 * (60 + self.random.nextInt(90));
            List<StalkerEntity> others = now < this.apart && self.area != null ? StalkerSpawns.in(world, self.area) : List.of();
            Path best = null;
            double far = -1;
            for (int i = 0; i < 6; i++) {
                BlockPos to = self.somewhere(20);
                if (to == null || to.isWithinDistance(self.getBlockPos(), 5)) continue;
                double d = 1e9;
                for (StalkerEntity o : others) if (o != self) d = Math.min(d, o.squaredDistanceTo(to.toCenterPos()));
                if (d <= far) continue;
                Path path = self.pathInside(to);
                if (path == null) continue;
                best = path;
                far = d;
                if (d == 1e9) break;
            }
            if (best != null && self.getNavigation().startMovingAlong(best, 0.9)) {
                this.trapped = 0;
                return true;
            }
            // Down a hole with no way out: gone, once nobody is looking (another will come).
            if (++this.trapped > 30 && world.getPlayers().stream().noneMatch(p -> p.squaredDistanceTo(self) < 64 * 64 && p.canSee(self))) self.discard();
            this.rest = this.getTickCount(20);
            return false;
        }

        @Override
        public boolean shouldContinue() {
            return !StalkerEntity.this.getNavigation().isIdle();
        }

        @Override
        public void stop() {
            StalkerEntity.this.getNavigation().stop();
            this.rest = this.getTickCount(40 + StalkerEntity.this.random.nextInt(160));
        }
    }
}
