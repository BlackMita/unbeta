package net.unbeta.content.cart;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.RailShape;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;

/** The Minecart Chassis item: set on a rail like a minecart. */
public class ChassisItem extends Item {

    public ChassisItem(Settings settings) {
        super(settings);
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        World world = context.getWorld();
        BlockPos pos = context.getBlockPos();
        BlockState state = world.getBlockState(pos);
        if (!state.isIn(BlockTags.RAILS)) return ActionResult.FAIL;
        ItemStack stack = context.getStack();
        if (!world.isClient) {
            RailShape shape = state.getBlock() instanceof AbstractRailBlock rail ? state.get(rail.getShapeProperty()) : RailShape.NORTH_SOUTH;
            double up = shape.isAscending() ? 0.5 : 0.0;
            MinecartChassisEntity chassis = new MinecartChassisEntity(Carts.CHASSIS, world);
            chassis.setPosition(pos.getX() + 0.5, pos.getY() + 0.0625 + up, pos.getZ() + 0.5);
            if (stack.hasCustomName()) chassis.setCustomName(stack.getName());
            world.spawnEntity(chassis);
            world.emitGameEvent(GameEvent.ENTITY_PLACE, pos, GameEvent.Emitter.of(context.getPlayer(), world.getBlockState(pos.down())));
        }
        stack.decrement(1);
        return ActionResult.success(world.isClient);
    }
}
