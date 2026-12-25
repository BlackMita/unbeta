package net.unbeta.content.serpent;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * One ribcage segment (or the tail) of a Bone Serpent: it goes where its head pulls it, and hitting it hurts the
 * whole serpent. Not saved: the head grows its body back when it loads.
 */
public class BoneSerpentPartEntity extends Entity {

    private static final TrackedData<Integer> HEAD = DataTracker.registerData(BoneSerpentPartEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> INDEX = DataTracker.registerData(BoneSerpentPartEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> TAIL = DataTracker.registerData(BoneSerpentPartEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    private @Nullable BoneSerpentEntity head;

    public BoneSerpentPartEntity(EntityType<?> type, World world) {
        super(type, world);
        this.noClip = true;
        this.setNoGravity(true);
    }

    @Override
    protected void initDataTracker() {
        this.dataTracker.startTracking(HEAD, -1);
        this.dataTracker.startTracking(INDEX, 0);
        this.dataTracker.startTracking(TAIL, false);
    }

    void attach(BoneSerpentEntity head, boolean tail) {
        this.head = head;
        this.dataTracker.set(HEAD, head.getId());
        this.dataTracker.set(TAIL, tail);
    }

    void setIndex(int i) {
        if (this.dataTracker.get(INDEX) != i) this.dataTracker.set(INDEX, i);
    }

    public int index() {
        return this.dataTracker.get(INDEX);
    }

    public boolean isTail() {
        return this.dataTracker.get(TAIL);
    }

    /** Its head (on either side), or null. */
    public @Nullable BoneSerpentEntity head() {
        if (this.head == null || this.head.isRemoved()) {
            Entity e = this.getWorld().getEntityById(this.dataTracker.get(HEAD));
            this.head = e instanceof BoneSerpentEntity s ? s : null;
        }
        return this.head;
    }

    /** Moves to its place in the chain, facing the segment in front. */
    void follow(Vec3d at, Vec3d front) {
        Vec3d d = front.subtract(at);
        float yaw = (float) (MathHelper.atan2(d.z, d.x) * MathHelper.DEGREES_PER_RADIAN) - 90.0F;
        float pitch = (float) (-MathHelper.atan2(d.y, d.horizontalLength()) * MathHelper.DEGREES_PER_RADIAN);
        this.updatePositionAndAngles(at.x, at.y, at.z, yaw, pitch);
        this.setVelocity(Vec3d.ZERO);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.getWorld().isClient) {
            BoneSerpentEntity h = this.head();
            if (h == null || !h.isAlive() || !h.parts().contains(this)) this.discard();   // a body without a head
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        BoneSerpentEntity h = this.head();
        if (h == null || this.isInvulnerableTo(source)) return false;
        return h.damage(source, amount);
    }

    @Override
    public boolean canHit() {
        return true;
    }

    @Override
    public boolean isAttackable() {
        return true;
    }

    @Override
    public boolean isFireImmune() {
        return true;
    }

    @Override
    public boolean shouldSave() {
        return false;
    }

    @Override
    public boolean isPartOf(Entity entity) {
        return this == entity || this.head() == entity;
    }

    @Override
    public boolean handleAttack(Entity attacker) {
        return false;
    }

    /** Players punch through to the serpent (so its health bar and hurt flash are the head's). */
    public boolean isCollidable() {
        return false;
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
    }

}
