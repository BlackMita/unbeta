package net.unbeta.content.cart;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.FurnaceBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * What a minecart body holds: nothing (a seat), a chest (storage) or a furnace (an engine). Put the block into the
 * body to make it. New cargo goes here: its block item, how it looks inside the body, and, in Carts, which kind of
 * cart a body with it becomes on a chassis.
 */
public enum Cargo {
    NONE(null),
    CHEST(Items.CHEST),
    FURNACE(Items.FURNACE);

    private final @Nullable net.minecraft.item.Item item;

    Cargo(@Nullable net.minecraft.item.Item item) {
        this.item = item;
    }

    public static Cargo byId(int id) {
        return id >= 0 && id < values().length ? values()[id] : NONE;
    }

    /** The cargo a held item puts in a body, or null. */
    public static @Nullable Cargo of(ItemStack stack) {
        for (Cargo c : values()) if (c.item != null && stack.isOf(c.item)) return c;
        return null;
    }

    /** The block it gives back when the body is broken. */
    public ItemStack drop() {
        return this.item == null ? ItemStack.EMPTY : new ItemStack(this.item);
    }

    /** How it looks inside the body. */
    public BlockState look() {
        return switch (this) {
            case CHEST -> Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, Direction.NORTH);
            case FURNACE -> Blocks.FURNACE.getDefaultState().with(FurnaceBlock.FACING, Direction.NORTH);
            default -> Blocks.AIR.getDefaultState();
        };
    }
}
