package net.unbeta.content.cart;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.book.RecipeBookCategory;
import net.minecraft.screen.AbstractFurnaceScreenHandler;
import net.minecraft.screen.ArrayPropertyDelegate;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * A minecart engine's furnace: only its fuel slot works. The cooking and output slots are shut (and drawn greyed
 * out): an engine's fire drives the minecart, it doesn't cook.
 */
public class EngineScreenHandler extends AbstractFurnaceScreenHandler {

    public EngineScreenHandler(int syncId, PlayerInventory playerInventory) {
        this(syncId, playerInventory, new SimpleInventory(3), new ArrayPropertyDelegate(4));
    }

    public EngineScreenHandler(int syncId, PlayerInventory playerInventory, Inventory inventory, PropertyDelegate properties) {
        super(Carts.ENGINE_SCREEN, RecipeType.SMELTING, RecipeBookCategory.FURNACE, syncId, playerInventory, inventory, properties);
        this.slots.set(0, shut(inventory, 0, 56, 17));
        this.slots.set(2, shut(inventory, 2, 116, 35));
    }

    private static Slot shut(Inventory inventory, int index, int x, int y) {
        Slot slot = new Slot(inventory, index, x, y) {
            @Override
            public boolean canInsert(ItemStack stack) {
                return false;
            }

            @Override
            public boolean canTakeItems(PlayerEntity player) {
                return false;
            }

            @Override
            public boolean isEnabled() {
                return false;
            }
        };
        slot.id = index;
        return slot;
    }

    /** No recipe book filling: there is nothing to cook. */
    @Override
    public void fillInputSlots(boolean craftAll, Recipe<?> recipe, ServerPlayerEntity player) {
    }
}
