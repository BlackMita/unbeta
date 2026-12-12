package net.unbeta.content.gravity;

import net.minecraft.block.Block;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The Heavy Core item: says which face's ground it pulls toward. */
public class HeavyCoreItem extends BlockItem {

    public HeavyCoreItem(Block block, Settings settings) {
        super(block, settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        Direction down = HeavyCore.down(stack);
        if (down == null) {
            tooltip.add(Text.translatable("item.unbeta-content.heavy_core.unset").formatted(Formatting.GRAY));
        } else {
            tooltip.add(Text.translatable("item.unbeta-content.heavy_core.down",
                    Text.translatable("unbeta-content.cube.face." + HeavyCore.faceKey(down))).formatted(Formatting.GRAY));
        }
    }

    @Override
    public boolean hasGlint(ItemStack stack) {
        return false;
    }
}
