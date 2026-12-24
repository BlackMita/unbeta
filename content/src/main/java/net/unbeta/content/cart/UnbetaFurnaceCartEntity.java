package net.unbeta.content.cart;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.FurnaceMinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

/**
 * A furnace minecart: a Minecart Body with a furnace in it, on a Minecart Chassis. An engine: give it coal.
 */
public class UnbetaFurnaceCartEntity extends FurnaceMinecartEntity implements CartBody {

    private static final TrackedData<Byte> MATERIAL = DataTracker.registerData(UnbetaFurnaceCartEntity.class, TrackedDataHandlerRegistry.BYTE);
    private int wear;
    private double travelled;

    public UnbetaFurnaceCartEntity(EntityType<? extends UnbetaFurnaceCartEntity> type, World world) {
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
        Carts.dropParts(this, this.unbeta$material(), this.wear, Cargo.FURNACE);
        this.dropStack(this.engine.removeStack(1));
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putByte("UnbetaBody", (byte) this.unbeta$material());
        nbt.putInt("UnbetaWear", this.wear);
        nbt.putDouble("UnbetaTravelled", this.travelled);
        nbt.put("UnbetaEngine", CartFuel.save(this.engine));
        nbt.putInt("UnbetaLastFuel", this.lastFuel);
        nbt.putBoolean("UnbetaRunning", this.wasRunning);
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        this.unbeta$setMaterial(nbt.getByte("UnbetaBody"));
        this.wear = nbt.getInt("UnbetaWear");
        this.travelled = nbt.getDouble("UnbetaTravelled");
        CartFuel.load(this.engine, nbt.getList("UnbetaEngine", 10));
        this.lastFuel = Math.max(1, nbt.getInt("UnbetaLastFuel"));
        this.wasRunning = nbt.getBoolean("UnbetaRunning");
    }

    // ---- The engine ----
    // A furnace in a body on a chassis is an engine. Its fuel goes in its fuel slot (the engine's screen opens when
    // it has gone out). It doesn't start by itself: light it (a lit torch or jack o'lantern, or flint and steel) and
    // it sets off the way you face, feeding itself from the slot as it goes. Running, a click stops it, and the next
    // sets it off again the way you face. It burns on while stopped, and goes out when the fuel is gone.

    private final net.minecraft.inventory.SimpleInventory engine = new net.minecraft.inventory.SimpleInventory(3) {
        @Override
        public boolean isValid(int slot, ItemStack stack) {
            return slot == 1 && CartFuel.engineTicks(stack) > 0;
        }

        @Override
        public boolean canPlayerUse(net.minecraft.entity.player.PlayerEntity player) {
            return !UnbetaFurnaceCartEntity.this.isRemoved() && player.squaredDistanceTo(UnbetaFurnaceCartEntity.this) < 64.0;
        }
    };
    /** How long the last fuel burns, for the screen's flame. */
    private int lastFuel = 1;
    private boolean wasRunning;

    private final net.minecraft.screen.PropertyDelegate properties = new net.minecraft.screen.PropertyDelegate() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> fuel();
                case 1 -> Math.max(1, UnbetaFurnaceCartEntity.this.lastFuel);
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int size() {
            return 4;
        }
    };

    private int fuel() {
        return ((net.unbeta.content.mixin.FurnaceMinecartAccessor) this).unbeta_fuel();
    }

    private void setFuel(int fuel) {
        ((net.unbeta.content.mixin.FurnaceMinecartAccessor) this).unbeta_setFuel(fuel);
    }

    /** What's in the fuel slot (moved over from a body put on a chassis). */
    public void setFuelStack(ItemStack stack) {
        this.engine.setStack(1, stack);
    }

    public ItemStack fuelStack() {
        return this.engine.getStack(1);
    }

    /** Burns the next fuel from the slot; false if there is none. */
    private boolean refuel() {
        ItemStack stack = this.engine.getStack(1);
        int ticks = CartFuel.engineTicks(stack);
        if (ticks <= 0) return false;
        this.engine.setStack(1, CartFuel.burnOne(stack));
        this.setFuel(ticks);
        this.lastFuel = ticks;
        return true;
    }

    private void headTowards(net.minecraft.entity.player.PlayerEntity player) {
        net.minecraft.util.math.Vec3d look = player.getRotationVector();
        net.minecraft.util.math.Vec3d flat = new net.minecraft.util.math.Vec3d(look.x, 0, look.z);
        if (flat.lengthSquared() < 1.0E-6) flat = new net.minecraft.util.math.Vec3d(this.getX() - player.getX(), 0, this.getZ() - player.getZ());
        if (flat.lengthSquared() < 1.0E-6) return;
        flat = flat.normalize();
        this.pushX = flat.x;
        this.pushZ = flat.z;
        if (this.getWorld() instanceof net.minecraft.server.world.ServerWorld world) net.unbeta.content.train.Trains.pointFurnaces(world, this);
    }

    @Override
    public void tick() {
        double px = this.pushX, pz = this.pushZ;
        super.tick();
        if (!this.getWorld().isClient) {
            // Out of fuel while running: it feeds itself the next, and runs on the way it was going.
            if (this.wasRunning && this.fuel() <= 0 && this.refuel()) {
                this.pushX = px;
                this.pushZ = pz;
                this.setLit(true);
            }
            this.wasRunning = this.fuel() > 0;
            Carts.wearByTravel(this, this, Cargo.FURNACE);
        } else if (this.isLit() && this.age % 3 == 0) {
            // Smoke puffs from the stack.
            this.getWorld().addParticle(net.minecraft.particle.ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.62, this.getZ(),
                    (this.random.nextDouble() - 0.5) * 0.02, 0.07, (this.random.nextDouble() - 0.5) * 0.02);
        }
    }

    /** It looks like a blast furnace (lit while it runs), with a smoke stack on top. */
    @Override
    public net.minecraft.block.BlockState getDefaultContainedBlock() {
        return net.minecraft.block.Blocks.BLAST_FURNACE.getDefaultState()
                .with(net.minecraft.block.AbstractFurnaceBlock.FACING, net.minecraft.util.math.Direction.NORTH)
                .with(net.minecraft.block.AbstractFurnaceBlock.LIT, this.isLit());
    }

    // ---- Knocking the furnace out ----

    @Override
    public net.minecraft.util.ActionResult interact(net.minecraft.entity.player.PlayerEntity player, net.minecraft.util.Hand hand) {
        net.minecraft.world.World world = this.getWorld();
        if (player.shouldCancelInteraction()) {
            if (!world.isClient) {
                CartLoad.toss(this, player, new ItemStack(net.minecraft.item.Items.FURNACE));
                CartLoad.toss(this, player, this.engine.removeStack(1));
                Carts.replace(this, Cargo.NONE, this.unbeta$material(), this.wear, null);
            }
            return net.minecraft.util.ActionResult.success(world.isClient);
        }
        if (world.isClient) return net.minecraft.util.ActionResult.SUCCESS;
        ItemStack held = player.getStackInHand(hand);
        if (Boolean.getBoolean("unbeta.cartdebug")) org.slf4j.LoggerFactory.getLogger("unbeta-cart").info("engine interact {} fuel {} slot {} igniter {}",
                held, this.fuel(), this.engine.getStack(1), net.unbeta.content.light.HeldLight.isIgniter(held));
        if (this.fuel() > 0) {
            // Running: stop it, or set it off again the way you face.
            if (this.pushX * this.pushX + this.pushZ * this.pushZ > 1.0E-4) {
                this.pushX = 0;
                this.pushZ = 0;
                this.setVelocity(0, this.getVelocity().y, 0);
            } else {
                this.headTowards(player);
            }
            return net.minecraft.util.ActionResult.CONSUME;
        }
        // Cold: light it (if there's fuel), or open it to put fuel in.
        if (net.unbeta.content.light.HeldLight.isIgniter(held) && this.refuel()) {
            this.setLit(true);
            this.wasRunning = true;
            this.headTowards(player);
            if (held.isOf(net.minecraft.item.Items.FLINT_AND_STEEL)) held.damage(1, player, p -> p.sendToolBreakStatus(hand));
            world.playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sound.SoundEvents.ITEM_FLINTANDSTEEL_USE,
                    net.minecraft.sound.SoundCategory.NEUTRAL, 1.0F, 1.0F);
            return net.minecraft.util.ActionResult.CONSUME;
        }
        player.openHandledScreen(new net.minecraft.screen.SimpleNamedScreenHandlerFactory(
                (syncId, inv, p) -> new EngineScreenHandler(syncId, inv, this.engine, this.properties),
                net.minecraft.text.Text.translatable("container.unbeta-content.engine")));
        return net.minecraft.util.ActionResult.CONSUME;
    }
}
