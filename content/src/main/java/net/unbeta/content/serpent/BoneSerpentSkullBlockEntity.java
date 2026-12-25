package net.unbeta.content.serpent;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;

/** A Bone Serpent skull's hoard: 27 slots, anyone's to fill or empty. */
public class BoneSerpentSkullBlockEntity extends BlockEntity implements Inventory, NamedScreenHandlerFactory {

    private final DefaultedList<ItemStack> items = DefaultedList.ofSize(27, ItemStack.EMPTY);
    /** It replaced lava (floating on it): lava comes back when the serpent does. */
    private boolean onLava;

    public BoneSerpentSkullBlockEntity(BlockPos pos, BlockState state) {
        super(BoneSerpents.SKULL_ENTITY, pos, state);
    }

    boolean onLava() {
        return this.onLava;
    }

    void setOnLava(boolean onLava) {
        this.onLava = onLava;
        this.markDirty();
    }

    @Override
    public int size() {
        return this.items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : this.items) if (!s.isEmpty()) return false;
        return true;
    }

    @Override
    public ItemStack getStack(int slot) {
        return this.items.get(slot);
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        ItemStack s = Inventories.splitStack(this.items, slot, amount);
        if (!s.isEmpty()) this.markDirty();
        return s;
    }

    @Override
    public ItemStack removeStack(int slot) {
        ItemStack s = Inventories.removeStack(this.items, slot);
        this.markDirty();
        return s;
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        this.items.set(slot, stack);
        this.markDirty();
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        return this.world != null && this.world.getBlockEntity(this.pos) == this && player.squaredDistanceTo(this.pos.toCenterPos()) < 64;
    }

    @Override
    public void clear() {
        this.items.clear();
    }

    @Override
    public Text getDisplayName() {
        return Text.translatable("block.unbeta.bone_serpent_skull");
    }

    @Override
    public ScreenHandler createMenu(int syncId, PlayerInventory inv, PlayerEntity player) {
        return GenericContainerScreenHandler.createGeneric9x3(syncId, inv, this);
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        Inventories.writeNbt(nbt, this.items);
        nbt.putBoolean("OnLava", this.onLava);
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        this.items.clear();
        Inventories.readNbt(nbt, this.items);
        this.onLava = nbt.getBoolean("OnLava");
    }
}
