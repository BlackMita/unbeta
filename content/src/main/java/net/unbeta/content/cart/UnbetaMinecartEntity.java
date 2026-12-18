package net.unbeta.content.cart;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

/**
 * A minecart: a Minecart Body on a Minecart Chassis. You or a creature can ride in it.
 */
public class UnbetaMinecartEntity extends MinecartEntity implements CartBody {

    private static final TrackedData<Byte> MATERIAL = DataTracker.registerData(UnbetaMinecartEntity.class, TrackedDataHandlerRegistry.BYTE);
    private int wear;
    private double travelled;

    public UnbetaMinecartEntity(EntityType<? extends UnbetaMinecartEntity> type, World world) {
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
        Carts.dropParts(this, this.unbeta$material(), this.wear, Cargo.NONE);
    }

    @Override
    public void tick() {
        super.tick();
        Carts.wearByTravel(this, this, Cargo.NONE);
    }

    /** The body's floor sits on the chassis, higher than an old minecart's. */
    @Override
    public double getMountedHeightOffset() {
        return 0.22;
    }

    /** A chest or furnace put in an empty cart makes it a chest or furnace minecart. */
    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        Cargo cargo = Cargo.of(stack);
        if (cargo != null && !this.hasPassengers() && !player.shouldCancelInteraction()) {
            if (!this.getWorld().isClient) {
                Carts.replace(this, cargo, this.unbeta$material(), this.wear, null);
                if (!player.getAbilities().creativeMode) stack.decrement(1);
            }
            return ActionResult.success(this.getWorld().isClient);
        }
        return super.interact(player, hand);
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
