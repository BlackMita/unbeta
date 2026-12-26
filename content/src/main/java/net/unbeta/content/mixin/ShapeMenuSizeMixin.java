package net.unbeta.content.mixin;

import net.minecraft.client.gui.DrawContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clutter No More's shape menu (hold Alt): drawn half as big again, sized with the GUI scale like everything else, over
 * a see-through dark panel so it can be read against anything.
 */
@Pseudo
@Mixin(targets = "dev.tazer.clutternomore.client.ShapeSwitcherOverlay", remap = false)
public abstract class ShapeMenuSizeMixin {

    @Shadow(remap = false) public abstract int getShapeCount();
    @Shadow(remap = false) public abstract int getSelectedIndex();
    @Shadow(remap = false) private float displayedIndex;

    private static final float SIZE = 1.5F;

    @Inject(method = "render", at = @At("HEAD"), remap = false)
    private void unbeta_bigger(DrawContext context, float tickDelta, CallbackInfo ci) {
        int cx = context.getScaledWindowWidth() / 2, top = context.getScaledWindowHeight() / 2 + 20;
        var m = context.getMatrices();
        m.push();
        // Grown about its own top middle, where it always was.
        m.translate(cx, top, 0);
        m.scale(SIZE, SIZE, 1);
        m.translate(-cx, -top, 0);
        // Every shape's box, wherever the row has scrolled to.
        int left = Math.round(cx - 8 - this.displayedIndex * 22) - 6, right = left + this.getShapeCount() * 22 + 6;
        context.fill(left, top - 6, right, top + 22, 0x90000000);
    }

    @Inject(method = "render", at = @At("RETURN"), remap = false)
    private void unbeta_done(DrawContext context, float tickDelta, CallbackInfo ci) {
        context.getMatrices().pop();
    }
}
