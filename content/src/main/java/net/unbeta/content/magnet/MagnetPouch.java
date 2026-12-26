package net.unbeta.content.magnet;

import net.minecraft.item.ItemStack;

import java.util.List;

/** What a mob holding a Magnet has swallowed (MobMagnetMixin): dropped when it dies. */
public interface MagnetPouch {
    List<ItemStack> unbeta$pouch();
}
