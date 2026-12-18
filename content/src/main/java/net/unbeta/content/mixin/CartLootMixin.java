package net.unbeta.content.mixin;

import net.minecraft.item.ItemStack;
import net.minecraft.loot.LootTable;
import net.minecraft.loot.context.LootContext;
import net.unbeta.content.cart.Carts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Consumer;

/** A minecart in any loot (a chest, a mob's drops) is a Minecart Chassis or a Minecart Body instead. */
@Mixin(LootTable.class)
public abstract class CartLootMixin {

    @ModifyVariable(method = "generateUnprocessedLoot(Lnet/minecraft/loot/context/LootContext;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), argsOnly = true)
    private Consumer<ItemStack> unbeta_cartParts(Consumer<ItemStack> consumer, LootContext context) {
        return stack -> consumer.accept(Carts.swapLoot(stack, context.getRandom()));
    }
}
