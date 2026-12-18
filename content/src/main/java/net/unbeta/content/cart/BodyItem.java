package net.unbeta.content.cart;

import net.minecraft.block.BlockState;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A Minecart Body item (iron or wooden). Set it down on the top of any block, where it stays put (and falls if
 * nothing is under it), or use it on a Minecart Chassis to make a minecart. A wooden one wears out with use: its
 * wear is the item's damage.
 */
public class BodyItem extends Item {

    public final int material;

    public BodyItem(int material, Settings settings) {
        super(settings);
        this.material = material;
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        if (context.getSide() != Direction.UP) return ActionResult.PASS;
        World world = context.getWorld();
        BlockPos pos = context.getBlockPos();
        BlockState clicked = world.getBlockState(pos);
        // On a rail it sits in the rail (so a chassis can be put under it there); anywhere else, on top of the block.
        boolean rail = clicked.isIn(BlockTags.RAILS);
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        double y = rail ? pos.getY() + 0.0625 : pos.getY() + 1.0;
        Box box = Carts.BODY.getDimensions().getBoxAt(x, y, z);
        if (!world.isSpaceEmpty(null, box) || !world.getOtherEntities(null, box).isEmpty()) return ActionResult.FAIL;
        ItemStack stack = context.getStack();
        if (!world.isClient) {
            MinecartBodyEntity body = new MinecartBodyEntity(Carts.BODY, world);
            float yaw = context.getPlayer() == null ? 0.0F : Math.round(context.getPlayer().getYaw() / 90.0F) * 90.0F;
            body.refreshPositionAndAngles(x, y, z, MathHelper.wrapDegrees(yaw + 90.0F), 0.0F);
            body.setMaterial(this.material);
            body.setWear(stack.getDamage());
            if (stack.hasCustomName()) body.setCustomName(stack.getName());
            world.spawnEntity(body);
            world.playSound(null, x, y, z, Carts.placeSound(this.material), net.minecraft.sound.SoundCategory.BLOCKS, 1.0F, 0.9F);
            world.emitGameEvent(GameEvent.ENTITY_PLACE, pos, GameEvent.Emitter.of(context.getPlayer(), clicked));
        }
        stack.decrement(1);
        return ActionResult.success(world.isClient);
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("item.unbeta-content.minecart_body.tooltip").formatted(Formatting.GRAY));
    }
}
