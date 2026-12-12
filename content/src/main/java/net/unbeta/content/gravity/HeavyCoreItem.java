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

    /** On the player's game: the entity a core is being drawn for (a dropped item), else the player. */
    public static final ThreadLocal<net.minecraft.entity.Entity> GLINT_PLACE = new ThreadLocal<>();

    /**
     * A faint glint while a core is on a face whose ground is not its down: in your inventory or hands, the face you
     * are on; dropped, the face it lies on. (Only the player's game draws glints.)
     */
    @Override
    public boolean hasGlint(ItemStack stack) {
        Direction down = HeavyCore.down(stack);
        if (down == null) return false;
        net.minecraft.entity.Entity place = GLINT_PLACE.get();
        if (place == null) place = Glint.player();
        if (place == null) return false;
        return HeavyCore.downAt(place.getWorld(), place.getBlockPos()) != down && net.unbeta.content.cube.Cube.of(place.getWorld()) != null;
    }

    /** Kept apart so the server never loads the client's classes. */
    private static final class Glint {
        static net.minecraft.entity.Entity player() {
            if (net.fabricmc.loader.api.FabricLoader.getInstance().getEnvironmentType() != net.fabricmc.api.EnvType.CLIENT) return null;
            return Client.player();
        }
    }

    private static final class Client {
        static net.minecraft.entity.Entity player() {
            return net.minecraft.client.MinecraftClient.getInstance().player;
        }
    }
}
