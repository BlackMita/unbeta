package net.unbeta.content.cart;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/**
 * A Minecart Body set down on its own: a box that stays where it is put (it falls if nothing is under it). You can
 * climb in and sit, a creature that wanders into it gets stuck in it, and a chest or furnace can be put in it. Set
 * on a rail, a Minecart Chassis used on it slides under it and makes a minecart. Hit it to pick it up.
 */
public class MinecartBodyEntity extends Entity implements LoadHolder {

    private static final TrackedData<Byte> MATERIAL = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Byte> CARGO = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Integer> WOBBLE_TICKS = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> WOBBLE_SIDE = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> WOBBLE_STRENGTH = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<java.util.Optional<BlockState>> BLOCK = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.OPTIONAL_BLOCK_STATE);
    private static final TrackedData<Byte> LIQUID = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Boolean> BURNING = DataTracker.registerData(MinecartBodyEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    // ---- A furnace in a body on its own: a furnace, cooking as a placed one does (and lit the same way) ----
    private final SimpleInventory furnace = new SimpleInventory(3) {
        @Override
        public boolean canPlayerUse(PlayerEntity player) {
            return !MinecartBodyEntity.this.isRemoved() && MinecartBodyEntity.this.getCargo() == Cargo.FURNACE
                    && player.squaredDistanceTo(MinecartBodyEntity.this) < 64.0;
        }
    };
    private int burnTime, fuelTime, cookTime, cookTotal = 200;
    /** Ticks since it was last falling: landing on a chassis counts for a moment after. */
    private int falling;
    /** Lit: it burns on through its fuel while there's something to cook. Goes out when it runs dry. */
    private boolean lit;
    private final net.minecraft.screen.PropertyDelegate furnaceProps = new net.minecraft.screen.PropertyDelegate() {
        @Override
        public int get(int i) {
            return switch (i) {
                case 0 -> MinecartBodyEntity.this.burnTime;
                case 1 -> MinecartBodyEntity.this.fuelTime;
                case 2 -> MinecartBodyEntity.this.cookTime;
                default -> MinecartBodyEntity.this.cookTotal;
            };
        }

        @Override
        public void set(int i, int v) {
        }

        @Override
        public int size() {
            return 4;
        }
    };

    /** What a chest in it holds. */
    public SimpleInventory chestItems() {
        return this.items;
    }

    /** The furnace's slots: cooking (0), fuel (1), done (2). */
    public SimpleInventory furnace() {
        return this.furnace;
    }

    private void smelt() {
        World world = this.getWorld();
        if (this.burnTime > 0) this.burnTime--;
        ItemStack input = this.furnace.getStack(0);
        net.minecraft.recipe.SmeltingRecipe recipe = input.isEmpty() ? null
                : world.getRecipeManager().getFirstMatch(net.minecraft.recipe.RecipeType.SMELTING, this.furnace, world).orElse(null);
        ItemStack result = recipe == null ? ItemStack.EMPTY : recipe.getOutput(world.getRegistryManager());
        ItemStack out = this.furnace.getStack(2);
        boolean fits = !result.isEmpty() && (out.isEmpty() || (ItemStack.canCombine(out, result) && out.getCount() + result.getCount() <= out.getMaxCount()));
        // Lava lights a furnace by itself; anything else needs lighting.
        if (!this.lit && fits && net.unbeta.content.furnace.LavaFuel.burnTime(this.furnace.getStack(1)) > 0) this.lit = true;
        if (this.burnTime <= 0) {
            int t = CartFuel.furnaceTicks(this.furnace.getStack(1));
            if (this.lit && fits && t > 0) {
                this.furnace.setStack(1, CartFuel.burnOne(this.furnace.getStack(1)));
                this.burnTime = this.fuelTime = t;
            } else {
                this.lit = false;
            }
        }
        if (recipe != null) this.cookTotal = recipe.getCookTime();
        if (this.burnTime > 0 && fits) {
            if (++this.cookTime >= this.cookTotal) {
                this.cookTime = 0;
                if (out.isEmpty()) this.furnace.setStack(2, result.copy());
                else out.increment(result.getCount());
                input.decrement(1);
            }
        } else if (this.cookTime > 0) {
            this.cookTime = Math.max(0, this.cookTime - 2);
        }
        this.dataTracker.set(BURNING, this.burnTime > 0);
    }

    /** Lights it, if there's fuel in it: true if it caught. */
    private boolean light() {
        int t = CartFuel.furnaceTicks(this.furnace.getStack(1));
        if (this.burnTime > 0 || t <= 0) return false;
        this.furnace.setStack(1, CartFuel.burnOne(this.furnace.getStack(1)));
        this.burnTime = this.fuelTime = t;
        this.lit = true;
        this.dataTracker.set(BURNING, true);
        return true;
    }
    private ItemStack record = ItemStack.EMPTY;
    private int timer;
    private @org.jetbrains.annotations.Nullable net.minecraft.util.math.BlockPos lightPos;

    private int wear;
    /** What a body with a chest holds (closes when its body goes, or the player walks away). */
    private final SimpleInventory items = new SimpleInventory(27) {
        @Override
        public boolean canPlayerUse(PlayerEntity player) {
            return !MinecartBodyEntity.this.isRemoved() && MinecartBodyEntity.this.getCargo() == Cargo.CHEST
                    && player.squaredDistanceTo(MinecartBodyEntity.this) < 64.0;
        }
    };

    public MinecartBodyEntity(EntityType<?> type, World world) {
        super(type, world);
        this.intersectionChecked = true;
    }

    @Override
    protected void initDataTracker() {
        this.dataTracker.startTracking(MATERIAL, (byte) Carts.IRON);
        this.dataTracker.startTracking(CARGO, (byte) 0);
        this.dataTracker.startTracking(WOBBLE_TICKS, 0);
        this.dataTracker.startTracking(WOBBLE_SIDE, 1);
        this.dataTracker.startTracking(WOBBLE_STRENGTH, 0.0F);
        this.dataTracker.startTracking(BLOCK, java.util.Optional.empty());
        this.dataTracker.startTracking(LIQUID, (byte) 0);
        this.dataTracker.startTracking(BURNING, false);
    }

    // ---- Its load (see CartLoad) ----

    @Override
    public BlockState unbeta$block() {
        return this.dataTracker.get(BLOCK).orElse(net.minecraft.block.Blocks.AIR.getDefaultState());
    }

    @Override
    public void unbeta$setBlock(BlockState state) {
        this.dataTracker.set(BLOCK, state.isAir() ? java.util.Optional.empty() : java.util.Optional.of(state));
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

    /** What is drawn inside it: its block, or its chest or furnace. */
    public BlockState displayState() {
        BlockState block = this.unbeta$block();
        if (block.isAir() && this.getCargo() == Cargo.FURNACE) return Cargo.FURNACE.look().with(net.minecraft.block.FurnaceBlock.LIT, this.dataTracker.get(BURNING));
        return block.isAir() ? this.getCargo().look() : block;
    }

    private boolean locked() {
        return this.getCargo() == Cargo.CHEST && CartLoad.lockOf(this) != null;
    }

    public int getMaterial() {
        return this.dataTracker.get(MATERIAL);
    }

    public void setMaterial(int material) {
        this.dataTracker.set(MATERIAL, (byte) material);
    }

    public Cargo getCargo() {
        return Cargo.byId(this.dataTracker.get(CARGO));
    }

    public void setCargo(Cargo cargo) {
        this.dataTracker.set(CARGO, (byte) cargo.ordinal());
    }

    public int getWear() {
        return this.wear;
    }

    public void setWear(int wear) {
        this.wear = wear;
    }

    public int getWobbleTicks() {
        return this.dataTracker.get(WOBBLE_TICKS);
    }

    public int getWobbleSide() {
        return this.dataTracker.get(WOBBLE_SIDE);
    }

    public float getWobbleStrength() {
        return this.dataTracker.get(WOBBLE_STRENGTH);
    }

    // ---- Being a thing in the world ----

    @Override
    public boolean isCollidable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canHit() {
        return !this.isRemoved();
    }

    @Override
    public double getMountedHeightOffset() {
        return 0.0625;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengerList().isEmpty() && this.getCargo() == Cargo.NONE && !this.unbeta$loaded();
    }

    @Override
    public ItemStack getPickBlockStack() {
        return new ItemStack(Carts.bodyItem(this.getMaterial()));
    }

    @Override
    public Packet<ClientPlayPacketListener> createSpawnPacket() {
        return new EntitySpawnS2CPacket(this);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.getWobbleTicks() > 0) this.dataTracker.set(WOBBLE_TICKS, this.getWobbleTicks() - 1);
        if (this.getWobbleStrength() > 0.0F) this.dataTracker.set(WOBBLE_STRENGTH, this.getWobbleStrength() - 1.0F);
        // It stays put: it only falls.
        Vec3d v = this.getVelocity();
        double fall = this.hasNoGravity() ? 0.0 : v.y - 0.04;
        this.move(MovementType.SELF, new Vec3d(0.0, fall, 0.0));
        this.setVelocity(0.0, this.isOnGround() ? 0.0 : fall * 0.98, 0.0);
        // A creature that wanders into an empty body gets stuck in it.
        if (!this.getWorld().isClient) {
            CartLoad.tick(this, this);
            if (this.getCargo() == Cargo.FURNACE) this.smelt();
            // Fallen onto a chassis: it lands on it, and they make a minecart.
            if (!this.isOnGround() && this.getVelocity().y < -0.01) this.falling = 4;
            else if (this.falling > 0) this.falling--;
            if (this.falling > 0 && !this.hasPassengers()) {
                for (MinecartChassisEntity chassis : this.getWorld().getEntitiesByClass(MinecartChassisEntity.class,
                        this.getBoundingBox().stretch(0, -0.3, 0), c -> !c.isRemoved())) {
                    if (chassis.getBoundingBox().maxY <= this.getY() + 0.05) {
                        Carts.mergeOnto(this, chassis);
                        return;
                    }
                }
            }
        }
        if (!this.getWorld().isClient && this.getCargo() == Cargo.NONE && !this.unbeta$loaded() && !this.hasPassengers() && this.age % 5 == 0) {
            for (Entity e : this.getWorld().getOtherEntities(this, this.getBoundingBox().expand(0.2, 0.0, 0.2))) {
                if (e instanceof LivingEntity && !(e instanceof PlayerEntity) && !(e instanceof IronGolemEntity)
                        && !e.hasVehicle() && e.getWidth() < 1.2F && e.startRiding(this)) {
                    break;
                }
            }
        }
    }

    // ---- Using it ----

    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        World world = this.getWorld();
        if (Boolean.getBoolean("unbeta.cartdebug")) org.slf4j.LoggerFactory.getLogger("Unbeta").info("body interact client={} sneak={} hand={} item={}", world.isClient, player.shouldCancelInteraction(), hand, player.getStackInHand(hand));
        ItemStack stack = player.getStackInHand(hand);
        // A chest: its Lockey first (lock, unlock, or "locked: the key is at...").
        if (this.getCargo() == Cargo.CHEST) {
            ActionResult lock = CartLoad.chestUse(this, player, hand);
            if (lock != null) return lock;
        }
        // Sneak-click: the chest or furnace jumps out towards you (a chest's things spill out with it).
        if (player.shouldCancelInteraction() && this.getCargo() != Cargo.NONE) {
            if (!world.isClient) {
                if (this.getCargo() == Cargo.CHEST) net.minecraft.util.ItemScatterer.spawn(world, this, this.items);
                if (this.getCargo() == Cargo.FURNACE) {
                    net.minecraft.util.ItemScatterer.spawn(world, this, this.furnace);
                    this.burnTime = 0;
                    this.lit = false;
                    this.dataTracker.set(BURNING, false);
                }
                CartLoad.toss(this, player, this.getCargo().drop());
                world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.BLOCK_WOOD_BREAK, SoundCategory.BLOCKS, 1.0F, 1.0F);
                this.setCargo(Cargo.NONE);
            }
            return ActionResult.success(world.isClient);
        }
        // A chassis, used on a body sitting in a rail, goes under it: a minecart.
        if (stack.isOf(Carts.CHASSIS_ITEM) && !player.shouldCancelInteraction()) {
            BlockState under = world.getBlockState(this.getBlockPos());
            if (!under.isIn(BlockTags.RAILS) || this.hasPassengers()) return ActionResult.FAIL;
            if (!world.isClient) {
                Carts.mergeOnto(this, null);
                if (!player.getAbilities().creativeMode) stack.decrement(1);
            }
            return ActionResult.success(world.isClient);
        }
        // Its load: knocking a block out, liquids, a jukebox's disc.
        if (this.getCargo() == Cargo.NONE) {
            ActionResult used = CartLoad.use(this, this, this.getMaterial(), player, hand);
            if (used != null) return used;
        }
        if (player.shouldCancelInteraction()) return ActionResult.PASS;
        // Any other block that fits goes in an empty body.
        BlockState block = Cargo.of(stack) == null ? CartLoad.blockFor(stack) : null;
        if (block != null && this.getCargo() == Cargo.NONE) {
            if (!world.isClient && CartLoad.load(this, this, block) && !player.getAbilities().creativeMode) stack.decrement(1);
            return ActionResult.success(world.isClient);
        }
        // A chest or furnace put in an empty body.
        Cargo cargo = Cargo.of(stack);
        if (cargo != null && this.getCargo() == Cargo.NONE && !this.unbeta$loaded() && !this.hasPassengers()) {
            if (!world.isClient) {
                this.setCargo(cargo);
                world.playSound(null, this.getX(), this.getY(), this.getZ(), Carts.placeSound(this.getMaterial()), SoundCategory.BLOCKS, 1.0F, 1.0F);
                if (!player.getAbilities().creativeMode) stack.decrement(1);
            }
            return ActionResult.success(world.isClient);
        }
        switch (this.getCargo()) {
            case CHEST -> {
                if (!world.isClient) {
                    player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                            (syncId, inv, p) -> GenericContainerScreenHandler.createGeneric9x3(syncId, inv, this.items), this.getDisplayName()));
                }
                return ActionResult.success(world.isClient);
            }
            case NONE -> {
                if (this.hasPassengers()) return ActionResult.PASS;
                // Anything in hand that isn't a block that fits in it: you climb in.
                if (!world.isClient) {
                    boolean sat = player.startRiding(this);
                    if (Boolean.getBoolean("unbeta.cartdebug")) org.slf4j.LoggerFactory.getLogger("Unbeta").info("body sit {} sneaking {} vehicle {}", sat, player.isSneaking(), player.getVehicle());
                    return sat ? ActionResult.CONSUME : ActionResult.PASS;
                }
                return ActionResult.SUCCESS;
            }
            case FURNACE -> {
                if (!world.isClient) {
                    // Light it, or open it.
                    if (net.unbeta.content.light.HeldLight.isIgniter(stack) && this.light()) {
                        if (stack.isOf(net.minecraft.item.Items.FLINT_AND_STEEL)) stack.damage(1, player, p -> p.sendToolBreakStatus(hand));
                        world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.BLOCKS, 1.0F, 1.0F);
                    } else {
                        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                                (syncId, inv, p) -> new net.minecraft.screen.FurnaceScreenHandler(syncId, inv, this.furnace, this.furnaceProps),
                                net.minecraft.text.Text.translatable("container.furnace")));
                    }
                }
                return ActionResult.success(world.isClient);
            }
            default -> {
                return ActionResult.PASS;
            }
        }
    }

    // ---- Breaking it ----

    @Override
    public boolean damage(DamageSource source, float amount) {
        World world = this.getWorld();
        if (world.isClient || this.isRemoved()) return true;
        if (this.isInvulnerableTo(source)) return false;
        // A body holding a locked chest can't be broken.
        if (this.locked()) return false;
        this.dataTracker.set(WOBBLE_SIDE, -this.getWobbleSide());
        this.dataTracker.set(WOBBLE_TICKS, 10);
        this.dataTracker.set(WOBBLE_STRENGTH, this.getWobbleStrength() + amount * 10.0F);
        boolean creative = source.getAttacker() instanceof PlayerEntity p && p.getAbilities().creativeMode;
        if (creative || this.getWobbleStrength() > 40.0F) {
            this.removeAllPassengers();
            if (!creative || this.hasCustomName()) this.dropItems();
            this.discard();
        }
        return true;
    }

    @Override
    public void animateDamage(float yaw) {
        this.dataTracker.set(WOBBLE_SIDE, -this.getWobbleSide());
        this.dataTracker.set(WOBBLE_TICKS, 10);
        this.dataTracker.set(WOBBLE_STRENGTH, this.getWobbleStrength() + this.getWobbleStrength() * 10.0F);
    }

    private void dropItems() {
        if (!this.getWorld().getGameRules().getBoolean(GameRules.DO_ENTITY_DROPS)) return;
        ItemStack body = Carts.bodyStack(this.getMaterial(), this.wear);
        if (this.hasCustomName()) body.setCustomName(this.getCustomName());
        this.dropStack(body);
        this.dropStack(this.getCargo().drop());
        ItemScatterer.spawn(this.getWorld(), this, this.items);
        ItemScatterer.spawn(this.getWorld(), this, this.furnace);
        CartLoad.dropAll(this, this);
        this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
                this.getMaterial() == Carts.WOOD ? SoundEvents.BLOCK_WOOD_BREAK : SoundEvents.BLOCK_METAL_BREAK, SoundCategory.BLOCKS, 1.0F, 1.0F);
    }

    // ---- Saving ----

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        nbt.putByte("Material", (byte) this.getMaterial());
        nbt.putByte("Cargo", (byte) this.getCargo().ordinal());
        nbt.putInt("Wear", this.wear);
        nbt.put("Items", this.items.toNbtList());
        if (!this.unbeta$block().isAir()) nbt.put("Block", net.minecraft.nbt.NbtHelper.fromBlockState(this.unbeta$block()));
        nbt.putByte("Liquid", (byte) this.unbeta$liquid());
        if (!this.record.isEmpty()) nbt.put("Record", this.record.writeNbt(new NbtCompound()));
        nbt.putInt("Timer", this.timer);
        nbt.put("Furnace", CartFuel.save(this.furnace));
        nbt.putInt("BurnTime", this.burnTime);
        nbt.putInt("FuelTime", this.fuelTime);
        nbt.putInt("CookTime", this.cookTime);
        nbt.putBoolean("Lit", this.lit);
        if (this.lightPos != null) nbt.putLong("LightPos", this.lightPos.asLong());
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
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        this.setMaterial(nbt.getByte("Material"));
        this.setCargo(Cargo.byId(nbt.getByte("Cargo")));
        this.wear = nbt.getInt("Wear");
        this.items.readNbtList(nbt.getList("Items", 10));
        if (nbt.contains("Block")) this.unbeta$setBlock(net.minecraft.nbt.NbtHelper.toBlockState(this.getWorld().createCommandRegistryWrapper(net.minecraft.registry.RegistryKeys.BLOCK), nbt.getCompound("Block")));
        this.unbeta$setLiquid(nbt.getByte("Liquid"));
        this.record = nbt.contains("Record") ? ItemStack.fromNbt(nbt.getCompound("Record")) : ItemStack.EMPTY;
        this.timer = nbt.getInt("Timer");
        CartFuel.load(this.furnace, nbt.getList("Furnace", 10));
        this.burnTime = nbt.getInt("BurnTime");
        this.fuelTime = nbt.getInt("FuelTime");
        this.cookTime = nbt.getInt("CookTime");
        this.lit = nbt.getBoolean("Lit");
        this.lightPos = nbt.contains("LightPos") ? net.minecraft.util.math.BlockPos.fromLong(nbt.getLong("LightPos")) : null;
    }
}
