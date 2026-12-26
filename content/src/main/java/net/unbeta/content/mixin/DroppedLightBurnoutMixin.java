package net.unbeta.content.mixin;

import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.unbeta.content.jackolantern.JackOLanternItems;
import net.unbeta.content.jackolantern.JackOLanternLogic;
import net.unbeta.content.torch.TorchItems;
import net.unbeta.content.torch.UnbetaTorchBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A lit torch or jack o'lantern lying on the ground burns down as it would anywhere else, wherever it lies, and goes out
 * when its time is up (the whole stack, not just one). One that was never given a time gets a full one when it lands.
 * Checked by each item once a second. (Its light goes with it: DroppedItemLightMixin.)
 */
@Mixin(ItemEntity.class)
public class DroppedLightBurnoutMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void unbeta_burnDown(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.getWorld().isClient || !self.isAlive() || (self.age + self.getId()) % 20 != 0) return;
        ItemStack stack = self.getStack();
        boolean torch = TorchItems.isLitTorch(stack), jol = !torch && JackOLanternItems.isLit(stack);
        if (!torch && !jol) return;
        long now = self.getWorld().getTime();
        long burnoutAt = torch ? TorchItems.getBurnoutAt(stack) : JackOLanternItems.getBurnoutAt(stack);
        ItemStack next;
        if (burnoutAt < 0) {
            next = torch ? TorchItems.createLitFromBlock(now + UnbetaTorchBlockEntity.DEFAULT_BURN_TICKS, UnbetaTorchBlockEntity.DEFAULT_BURN_TICKS)
                    : JackOLanternItems.createLitFromBlock(now + JackOLanternLogic.FULL_BURN_TICKS, JackOLanternLogic.FULL_BURN_TICKS);
        } else if (now >= burnoutAt) {
            next = torch ? TorchItems.createUnlit() : JackOLanternItems.createUnlit();
            self.getWorld().playSound(null, self.getX(), self.getY(), self.getZ(), SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.5F, 2.0F);
        } else {
            return;
        }
        next.setCount(stack.getCount());
        self.setStack(next);
    }
}
