package net.unbeta.content.jackolantern;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;

/**
 * Inventory/dropped-item burnout for lit Jack o'Lantern ITEMS (mirrors TorchLightingHooks).
 * A lit JoL item that passes its burnout deadline reverts to an unlit JoL.
 *
 * The full inventory is scanned, armour slots included, so a lit JoL worn on the head burns
 * down too. (Armour stands burn theirs down in Beacons.tickStand.)
 */
public final class JackOLanternItemBurnout {

    private JackOLanternItemBurnout() {}

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            long now = world.getTime();
            for (var player : world.getPlayers()) {
                PlayerInventory inv = player.getInventory();
                for (int i = 0; i < inv.size(); i++) {
                    ItemStack stack = inv.getStack(i);
                    if (!JackOLanternItems.isLit(stack)) continue;
                    long burnoutAt = JackOLanternItems.getBurnoutAt(stack);
                    if (burnoutAt < 0) {
                        // Lit with no deadline (edge case): give it one
                        inv.setStack(i, JackOLanternItems.createLitFromBlock(
                                now + JackOLanternLogic.FULL_BURN_TICKS,
                                JackOLanternLogic.FULL_BURN_TICKS));
                    } else if (now >= burnoutAt) {
                        {
                        ItemStack out = JackOLanternItems.createUnlit();
                        out.setCount(stack.getCount());
                        inv.setStack(i, out);
                    }
                    }
                }

                // Dropped ones burn down by themselves (DroppedLightBurnoutMixin).
            }
        });
    }
}
