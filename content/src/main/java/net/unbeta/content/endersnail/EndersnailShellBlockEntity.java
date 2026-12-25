package net.unbeta.content.endersnail;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

/** The experience a placed Endersnail Shell holds. */
public class EndersnailShellBlockEntity extends BlockEntity {

    private int stored;

    public EndersnailShellBlockEntity(BlockPos pos, BlockState state) {
        super(Endersnails.SHELL_ENTITY, pos, state);
    }

    public int stored() {
        return this.stored;
    }

    void add(int points) {
        this.stored = Math.max(0, this.stored + points);
        this.markDirty();
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.putInt("StoredXp", this.stored);
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        this.stored = nbt.getInt("StoredXp");
    }
}
