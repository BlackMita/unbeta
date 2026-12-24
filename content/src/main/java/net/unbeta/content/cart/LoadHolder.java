package net.unbeta.content.cart;

import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Something that holds a load in its body: a Minecart Body on its own, or a minecart (body on a chassis). A load is
 * one block (or none), one bucketful of liquid (or none), and for a jukebox, its disc. See CartLoad for the rules.
 */
public interface LoadHolder {

    /** The block in it (air when none). */
    BlockState unbeta$block();

    void unbeta$setBlock(BlockState state);

    /** CartLoad.WATER, LAVA, MILK, or NONE. */
    int unbeta$liquid();

    void unbeta$setLiquid(int liquid);

    /** A jukebox's disc (empty when none). */
    ItemStack unbeta$record();

    void unbeta$setRecord(ItemStack record);

    /** Ticks left on something that runs out (a heated iron block cooling). */
    int unbeta$timer();

    void unbeta$setTimer(int ticks);

    /** Where its glow is (an invisible light block), if it gives light. */
    @Nullable BlockPos unbeta$lightPos();

    void unbeta$setLightPos(@Nullable BlockPos pos);

    default boolean unbeta$loaded() {
        return !this.unbeta$block().isAir() || this.unbeta$liquid() != CartLoad.NONE;
    }
}
