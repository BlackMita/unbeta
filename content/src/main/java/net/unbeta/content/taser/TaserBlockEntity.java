package net.unbeta.content.taser;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A taser set down. It keeps the line it had in the hand, and its battery goes on draining; on a Redstone Block it is
 * always full. Redstone dust recharges it. A flat one still has its darts in: charged again, it goes on.
 */
public class TaserBlockEntity extends BlockEntity {

    private static final int MISSING = 200;     // ticks it waits for a target that isn't there (its chunk may still be loading)

    private ItemStack stack = ItemStack.EMPTY;
    private @Nullable UUID target;
    private @Nullable BlockPos block;
    /** Let go by hand: it remembers its target, but does nothing. */
    private boolean off;
    private int missing;

    public TaserBlockEntity(BlockPos pos, BlockState state) {
        super(TaserBlock.ENTITY, pos, state);
    }

    ItemStack stack() {
        if (this.stack.isEmpty()) this.stack = new ItemStack(Taser.TASER);
        return this.stack;
    }

    public void set(ItemStack from) {
        this.stack = from.copyWithCount(1);
        this.markDirty();
    }

    void take(@Nullable Taser.Line line) {
        if (line == null) return;
        this.target = line.target == null ? null : line.target.getUuid();
        this.block = line.block;
        this.off = false;
        this.missing = 0;
        this.markDirty();
    }

    private boolean flat() {
        return this.stack().getDamage() >= this.stack().getMaxDamage();
    }

    private boolean fed() {
        return this.world != null && this.world.getBlockState(TaserBlock.base(this.pos, this.getCachedState())).isOf(Blocks.REDSTONE_BLOCK);
    }

    static void tick(World world, BlockPos pos, BlockState state, TaserBlockEntity self) {
        ServerWorld w = (ServerWorld) world;
        if (self.stack().getDamage() > 0 && self.fed()) {
            self.stack().setDamage(0);
            self.markDirty();
        }
        boolean on = self.line(w, state);
        if (state.get(TaserBlock.POWERED) != on) w.setBlockState(pos, state.with(TaserBlock.POWERED, on), 2);
    }

    /** One tick of its line; false if there is none, or it is off. */
    private boolean line(ServerWorld w, BlockState state) {
        if (this.off || this.target == null && this.block == null) return false;
        Vec3d tip = TaserBlock.tip(this.pos, state);
        Entity e = null;
        if (this.target != null) {
            e = w.getEntity(this.target);
            if (e == null) {
                if (++this.missing > MISSING) this.forget();
                return false;
            }
            this.missing = 0;
            if (!e.isAlive() || e.isSpectator()) return this.snap(w);
            if (e.getPos().add(0, e.getHeight() * 0.6, 0).squaredDistanceTo(tip) > Taser.SNAP * Taser.SNAP) return this.snap(w);
        } else {
            if (!w.isChunkLoaded(this.block)) return false;
            if (!w.getBlockState(this.block).isIn(Taser.CONDUCTS) || Vec3d.ofCenter(this.block).squaredDistanceTo(tip) > Taser.SNAP * Taser.SNAP) return this.snap(w);
        }
        if (this.flat()) return false;
        if (!this.fed()) {
            this.stack().setDamage(this.stack().getDamage() + 1);
            if (this.flat()) this.sound(SoundEvents.BLOCK_DISPENSER_FAIL, 0.6F, 1.6F);
            if (w.getTime() % 20 == 0 || this.flat()) this.markDirty();
        }
        Taser.hold(w, null, this.pos, e, this.block);
        return true;
    }

    private void forget() {
        this.target = null;
        this.block = null;
        this.missing = 0;
        this.markDirty();
    }

    private boolean snap(ServerWorld w) {
        this.forget();
        this.sound(SoundEvents.ENTITY_LEASH_KNOT_BREAK, 0.7F, 1.5F);
        return false;
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        if (this.world != null) this.world.playSound(null, this.pos, sound, SoundCategory.BLOCKS, volume, pitch);
    }

    /** Redstone dust: a full battery. False if it was full already. */
    boolean recharge(PlayerEntity by) {
        if (this.stack().getDamage() == 0) {
            say(by, "Its battery is full.");
            return false;
        }
        this.stack().setDamage(0);
        this.markDirty();
        this.sound(SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.6F, 1.6F);
        Taser.sparks((ServerWorld) this.world, TaserBlock.tip(this.pos, this.getCachedState()).add(-0.15, 0, 0), TaserBlock.tip(this.pos, this.getCachedState()).add(0.15, 0.1, 0), 6);
        say(by, Taser.battery(this.stack()));
        return true;
    }

    /** Lets go of what it holds, or takes hold of it again. */
    void toggle(PlayerEntity by) {
        if (this.target == null && this.block == null) {
            say(by, Taser.battery(this.stack()) + ". Its darts aren't in anything: take it, fire it, and set it down again.");
            return;
        }
        this.off = !this.off;
        this.markDirty();
        this.sound(SoundEvents.BLOCK_LEVER_CLICK, 0.6F, this.off ? 0.7F : 1.1F);
        say(by, this.flat() ? "Its battery is flat. Use redstone dust on it." : (this.off ? "Off. " : "On. ") + Taser.battery(this.stack()));
    }

    private static void say(PlayerEntity to, String text) {
        to.sendMessage(Text.literal(text).formatted(Formatting.GRAY), true);
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.put("Taser", this.stack().writeNbt(new NbtCompound()));
        if (this.target != null) nbt.putUuid("Target", this.target);
        if (this.block != null) nbt.put("Block", NbtHelper.fromBlockPos(this.block));
        nbt.putBoolean("Off", this.off);
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        this.stack = ItemStack.fromNbt(nbt.getCompound("Taser"));
        this.target = nbt.containsUuid("Target") ? nbt.getUuid("Target") : null;
        this.block = nbt.contains("Block") ? NbtHelper.toBlockPos(nbt.getCompound("Block")) : null;
        this.off = nbt.getBoolean("Off");
    }
}
