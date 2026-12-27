package net.unbeta.content.haunted;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.LongDoorInteractGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.pathing.MobNavigation;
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
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Stalker: what haunts a Haunted Village. It looks like a player, darker, with empty white eyes; one in five lacks an
 * arm, a leg or its head. It wanders in and out of the houses, opening and closing the doors, and at times stops and
 * stares at a player, not moving again until they look away or are far off. It never attacks. Struck, it is gone.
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

    void home(StructureStart start) {
        this.village = start;
        this.area = HauntedArea.of(start.getBoundingBox());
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
        this.vanish();
        return true;
    }

    private void vanish() {
        ServerWorld world = (ServerWorld) this.getWorld();
        world.spawnParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.9, this.getZ(), 24, 0.2, 0.5, 0.2, 0.01);
        if (this.village != null) StalkerSpawns.struck(world, this.village.getPos());
        this.discard();
    }

    @Override
    public boolean isPushable() {
        return true;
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

    @Override
    protected void initGoals() {
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(1, new StareGoal());
        this.goalSelector.add(2, new LongDoorInteractGoal(this, true));
        this.goalSelector.add(3, new RoamGoal());
    }

    /** The player is looking its way, with nothing in between. */
    private boolean watchedBy(PlayerEntity p) {
        Vec3d to = this.getEyePos().subtract(p.getEyePos());
        return to.normalize().dotProduct(p.getRotationVec(1)) > 0.6 && p.canSee(this);
    }

    private final class StareGoal extends Goal {
        private PlayerEntity at;
        private boolean watched;
        private int unwatched, quiet;

        StareGoal() {
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
        }

        @Override
        public boolean canStart() {
            StalkerEntity self = StalkerEntity.this;
            if (this.quiet > 0) this.quiet--;
            if (self.age % 5 != 0) return false;
            PlayerEntity p = self.getWorld().getClosestPlayer(self.getX(), self.getY(), self.getZ(), NOTICE, e -> !e.isSpectator() && self.canSee(e));
            if (p == null) return false;
            boolean first = self.noticed.add(p.getUuid());
            if (first && p instanceof ServerPlayerEntity sp) {
                sp.networkHandler.sendPacket(new PlaySoundS2CPacket(SoundEvents.AMBIENT_CAVE, SoundCategory.AMBIENT, self.getX(), self.getEyeY(), self.getZ(),
                        2.0F, 1.0F, self.random.nextLong()));
            }
            if (!first && (this.quiet > 0 || self.random.nextInt(24) != 0)) return false;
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

    /** From house to house, and about the streets, with a rest at each. */
    private final class RoamGoal extends Goal {
        private int rest;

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
            for (int i = 0; i < 6; i++) {
                BlockPos to = null;
                if (self.village != null && self.random.nextInt(5) < 3) {
                    to = StalkerSpawns.inHouse(world, self.village, self.random, self.getBlockPos(), 40);
                } else {
                    int x = self.getBlockX() + self.random.nextInt(41) - 20, z = self.getBlockZ() + self.random.nextInt(41) - 20;
                    HauntedArea a = self.area != null ? self.area : new HauntedArea(x - 1, 0, z - 1, x + 2, 0, z + 2);
                    to = StalkerSpawns.ground(world, a, x, z);
                }
                if (to == null || to.isWithinDistance(self.getBlockPos(), 5)) continue;
                var path = self.getNavigation().findPathTo(to, 0);
                if (path != null && path.reachesTarget() && self.getNavigation().startMovingAlong(path, 0.9)) return true;
            }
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
