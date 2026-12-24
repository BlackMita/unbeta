package net.unbeta.content.cart;

import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.unbeta.content.furnace.LavaFuel;

import java.util.Map;

/** How long fuel burns in a furnace (and, a little longer, in a minecart engine, as coal does in vanilla's). */
public final class CartFuel {

    private CartFuel() {}

    private static Map<Item, Integer> times;

    /** Furnace burn time in ticks (0 if it isn't fuel). */
    public static int furnaceTicks(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        int lava = LavaFuel.burnTime(stack);
        if (lava > 0) return lava;
        if (times == null) times = AbstractFurnaceBlockEntity.createFuelTimeMap();
        return times.getOrDefault(stack.getItem(), 0);
    }

    /** Ticks an engine runs on it: a coal is 3600, as in vanilla's furnace minecart. */
    public static int engineTicks(ItemStack stack) {
        return Math.min(32000, furnaceTicks(stack) * 9 / 4);
    }

    /** Takes one fuel from a slot, leaving what it leaves (a lava bucket's empty bucket). */
    public static ItemStack burnOne(ItemStack stack) {
        Item remainder = stack.getItem().getRecipeRemainder();
        stack.decrement(1);
        if (remainder != null && stack.isEmpty()) return new ItemStack(remainder);
        return stack;
    }

    /** Saves a furnace's slots, each in its place (an inventory's own save packs them together). */
    public static net.minecraft.nbt.NbtList save(net.minecraft.inventory.Inventory inv) {
        net.minecraft.nbt.NbtList list = new net.minecraft.nbt.NbtList();
        for (int i = 0; i < inv.size(); i++) {
            if (inv.getStack(i).isEmpty()) continue;
            net.minecraft.nbt.NbtCompound c = inv.getStack(i).writeNbt(new net.minecraft.nbt.NbtCompound());
            c.putByte("Slot", (byte) i);
            list.add(c);
        }
        return list;
    }

    public static void load(net.minecraft.inventory.Inventory inv, net.minecraft.nbt.NbtList list) {
        for (int i = 0; i < list.size(); i++) {
            net.minecraft.nbt.NbtCompound c = list.getCompound(i);
            int slot = c.getByte("Slot");
            if (slot >= 0 && slot < inv.size()) inv.setStack(slot, ItemStack.fromNbt(c));
        }
    }
}
