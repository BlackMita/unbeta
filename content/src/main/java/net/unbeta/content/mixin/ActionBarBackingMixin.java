package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The message over the hotbar always has a see-through dark box behind it, so lava or snow can't hide it. */
@Mixin(InGameHud.class)
public class ActionBarBackingMixin {

    @ModifyExpressionValue(method = "drawTextBackground", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/option/GameOptions;getTextBackgroundColor(F)I"))
    private int unbeta_backing(int color, @Local(argsOnly = true, ordinal = 0) int yOffset) {
        return color == 0 && yOffset == -4 ? 0xD0000000 : color;   // -4: the message over the hotbar
    }
}
