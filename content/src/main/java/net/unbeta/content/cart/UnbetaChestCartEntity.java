package net.unbeta.content.cart;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.ChestMinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

/**
 * A chest minecart: a Minecart Body with a chest in it, on a Minecart Chassis.
 */
public class UnbetaChestCartEntity extends ChestMinecartEntity implements CartBody {

    private static final TrackedData<Byte> MATERIAL = DataTracker.registerData(UnbetaChestCartEntity.class, TrackedDataHandlerRegistry.BYTE);
    private int wear;
    private double travelled;

    public UnbetaChestCartEntity(EntityType<? extends UnbetaChestCartEntity> type, World world) {
        super(type, world);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(MATERIAL, (byte) Carts.IRON);
    }

    @Override
    public int unbeta$material() {
        return this.dataTracker.get(MATERIAL);
    }

    @Override
    public void unbeta$setMaterial(int material) {
        this.dataTracker.set(MATERIAL, (byte) material);
    }

    @Override
    public int unbeta$wear() {
        return this.wear;
    }

    @Override
    public void unbeta$setWear(int wear) {
        this.wear = wear;
    }

    @Override
    public double unbeta$travelled() {
        return this.travelled;
    }

    @Override
    public void unbeta$setTravelled(double travelled) {
        this.travelled = travelled;
    }

    @Override
    protected Item getItem() {
        return Carts.bodyItem(this.unbeta$material());
    }

    @Override
    public ItemStack getPickBlockStack() {
        return new ItemStack(Carts.bodyItem(this.unbeta$material()));
    }

    @Override
    public void dropItems(DamageSource source) {
        this.kill();
        Carts.dropParts(this, this.unbeta$material(), this.wear, Cargo.CHEST);
        this.onBroken(source, this.getWorld(), this);
    }

    @Override
    public void tick() {
        super.tick();
        Carts.wearByTravel(this, this, Cargo.CHEST);
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putByte("UnbetaBody", (byte) this.unbeta$material());
        nbt.putInt("UnbetaWear", this.wear);
        nbt.putDouble("UnbetaTravelled", this.travelled);
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        this.unbeta$setMaterial(nbt.getByte("UnbetaBody"));
        this.wear = nbt.getInt("UnbetaWear");
        this.travelled = nbt.getDouble("UnbetaTravelled");
    }
}
