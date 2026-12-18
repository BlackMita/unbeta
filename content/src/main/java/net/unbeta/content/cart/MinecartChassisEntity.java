package net.unbeta.content.cart;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.MinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

import java.util.HashSet;
import java.util.Set;

/**
 * A Minecart Chassis on its own: a flat car that runs on rails like any minecart. Nobody rides in it, but what stands
 * on it is carried along (Carts.carry). Use a Minecart Body on it to make a minecart.
 */
public class MinecartChassisEntity extends MinecartEntity {

    private final Set<Integer> carried = new HashSet<>();
    private final Vec3d[] lastMove = new Vec3d[1];

    public MinecartChassisEntity(EntityType<?> type, World world) {
        super(type, world);
    }

    @Override
    protected Item getItem() {
        return Carts.CHASSIS_ITEM;
    }

    @Override
    public ItemStack getPickBlockStack() {
        return new ItemStack(Carts.CHASSIS_ITEM);
    }

    @Override
    public void dropItems(DamageSource source) {
        this.kill();
        if (this.getWorld().getGameRules().getBoolean(GameRules.DO_ENTITY_DROPS)) {
            ItemStack stack = new ItemStack(Carts.CHASSIS_ITEM);
            if (this.hasCustomName()) stack.setCustomName(this.getCustomName());
            this.dropStack(stack);
        }
    }

    /** A body put on it makes it a minecart. Nothing can climb in. */
    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (!(stack.getItem() instanceof BodyItem body) || player.shouldCancelInteraction()) return ActionResult.PASS;
        if (!this.getWorld().isClient) {
            Carts.replace(this, Cargo.NONE, body.material, body.material == Carts.WOOD ? stack.getDamage() : 0, null);
            if (!player.getAbilities().creativeMode) stack.decrement(1);
        }
        return ActionResult.success(this.getWorld().isClient);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return false;
    }

    /** Solid, to stand on. */
    @Override
    public boolean isCollidable() {
        return true;
    }

    @Override
    public void tick() {
        Vec3d before = this.getPos();
        Box was = this.getBoundingBox();
        super.tick();
        if (!this.isRemoved()) Carts.carry(this, before, was, this.carried, this.lastMove);
    }
}
