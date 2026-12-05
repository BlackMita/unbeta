package net.unbeta.content.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.LevelLoadingScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.unbeta.content.cube.CubePregen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: the loading screen shows how far the pre-generation of the whole planet is. */
@Mixin(LevelLoadingScreen.class)
public abstract class CubePregenScreenMixin extends Screen {

    protected CubePregenScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void unbeta_cubePregenProgress(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        int total = CubePregen.total;
        if (total <= 0) return;
        int done = Math.min(CubePregen.done, total);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("unbeta-content.cube.pregen.progress", done * 100 / total, done, total),
                this.width / 2, this.height - 30, 0xFFFFFF);
    }
}
