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
public class UnbetaMinecartEntity extends MinecartEntity implements CartBody, LoadHolder {

    private static final TrackedData<Byte> MATERIAL = DataTracker.registerData(UnbetaMinecartEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Byte> LIQUID = DataTracker.registerData(UnbetaMinecartEntity.class, TrackedDataHandlerRegistry.BYTE);
    private ItemStack record = ItemStack.EMPTY;
    private int timer;
    private @org.jetbrains.annotations.Nullable net.minecraft.util.math.BlockPos lightPos;
    private int wear;
    private double travelled;

    public UnbetaMinecartEntity(EntityType<? extends UnbetaMinecartEntity> type, World world) {
        super(type, world);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(MATERIAL, (byte) Carts.IRON);
        this.dataTracker.startTracking(LIQUID, (byte) 0);
    }

    // ---- Its load (see CartLoad): the block is kept as the minecart's own display block ----

    @Override
    public net.minecraft.block.BlockState unbeta$block() {
        return this.hasCustomBlock() ? this.getContainedBlock() : net.minecraft.block.Blocks.AIR.getDefaultState();
    }

    @Override
    public void unbeta$setBlock(net.minecraft.block.BlockState state) {
        if (state.isAir()) this.setCustomBlockPresent(false);
        else this.setCustomBlock(state);
    }

    @Override
    public int unbeta$liquid() {
        return this.dataTracker.get(LIQUID);
    }

    @Override
    public void unbeta$setLiquid(int liquid) {
        this.dataTracker.set(LIQUID, (byte) liquid);
    }

    @Override
    public ItemStack unbeta$record() {
        return this.record;
    }

    @Override
    public void unbeta$setRecord(ItemStack record) {
        this.record = record;
    }

    @Override
    public int unbeta$timer() {
        return this.timer;
    }

    @Override
    public void unbeta$setTimer(int ticks) {
        this.timer = ticks;
    }

    @Override
    public net.minecraft.util.math.BlockPos unbeta$lightPos() {
        return this.lightPos;
    }

    @Override
    public void unbeta$setLightPos(net.minecraft.util.math.BlockPos pos) {
        this.lightPos = pos;
    }

    /** Nobody rides in a minecart with a block or a liquid in it. */
    @Override
    protected boolean canAddPassenger(net.minecraft.entity.Entity passenger) {
        return !this.unbeta$loaded() && super.canAddPassenger(passenger);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.getWorld().isClient) {
            CartLoad.clearLight(this.getWorld(), this);
            CartLoad.stopRecord(this, this);
        }
        super.remove(reason);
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
        CartLoad.dropAll(this, this);
        Carts.dropParts(this, this.unbeta$material(), this.wear, Cargo.NONE);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.getWorld().isClient) CartLoad.tick(this, this);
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
        // Its load: knocking a block out, liquids, a jukebox's disc.
        ActionResult used = CartLoad.use(this, this, this.unbeta$material(), player, hand);
        if (used != null) return used;
        if (player.shouldCancelInteraction()) return ActionResult.PASS;
        Cargo cargo = Cargo.of(stack);
        // Any other block that fits goes in an empty cart.
        net.minecraft.block.BlockState block = cargo == null ? CartLoad.blockFor(stack) : null;
        if (block != null && !this.hasPassengers()) {
            if (!this.getWorld().isClient && CartLoad.load(this, this, block) && !player.getAbilities().creativeMode) stack.decrement(1);
            return ActionResult.success(this.getWorld().isClient);
        }
        if (cargo != null && !this.hasPassengers() && !this.unbeta$loaded()) {
            if (!this.getWorld().isClient) {
                Carts.replace(this, cargo, this.unbeta$material(), this.wear, null);
                if (!player.getAbilities().creativeMode) stack.decrement(1);
            }
            return ActionResult.success(this.getWorld().isClient);
        }
        // You climb in with an empty hand (or something that isn't a block): a block in hand goes in instead.
        if (stack.getItem() instanceof net.minecraft.item.BlockItem && !this.hasPassengers()) return CartLoad.wontFit(this.getWorld(), player);
        return super.interact(player, hand);
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putByte("UnbetaBody", (byte) this.unbeta$material());
        nbt.putInt("UnbetaWear", this.wear);
        nbt.putDouble("UnbetaTravelled", this.travelled);
        nbt.putByte("UnbetaLiquid", (byte) this.unbeta$liquid());
        if (!this.record.isEmpty()) nbt.put("UnbetaRecord", this.record.writeNbt(new NbtCompound()));
        nbt.putInt("UnbetaTimer", this.timer);
        if (this.lightPos != null) nbt.putLong("UnbetaLightPos", this.lightPos.asLong());
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        this.unbeta$setMaterial(nbt.getByte("UnbetaBody"));
        this.wear = nbt.getInt("UnbetaWear");
        this.travelled = nbt.getDouble("UnbetaTravelled");
        this.unbeta$setLiquid(nbt.getByte("UnbetaLiquid"));
        this.record = nbt.contains("UnbetaRecord") ? ItemStack.fromNbt(nbt.getCompound("UnbetaRecord")) : ItemStack.EMPTY;
        this.timer = nbt.getInt("UnbetaTimer");
        this.lightPos = nbt.contains("UnbetaLightPos") ? net.minecraft.util.math.BlockPos.fromLong(nbt.getLong("UnbetaLightPos")) : null;
    }
}
