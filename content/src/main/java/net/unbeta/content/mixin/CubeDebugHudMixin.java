package net.unbeta.content.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.DebugHud;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Cube planet: F3 also shows which face you are on, and where on it. */
@Mixin(DebugHud.class)
public abstract class CubeDebugHudMixin {

    @Inject(method = "getLeftText", at = @At("RETURN"))
    private void unbeta_cubeFaceLine(CallbackInfoReturnable<List<String>> cir) {
        MinecraftClient client = MinecraftClient.getInstance();
        Entity camera = client.getCameraEntity();
        if (camera == null || client.world == null) return;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return;
        int[] c = layout.faceCoords(camera.getX(), camera.getY(), camera.getZ());
        if (c == null) return;
        List<String> lines = cir.getReturnValue();
        String line = Text.translatable("unbeta-content.cube.f3", Text.translatable("unbeta-content.cube.face." + CubeLayout.FACE_KEYS[c[0]]), c[1], c[2], c[3]).getString();
        int at = lines.size();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith("XYZ:")) {
                at = i + 1;
                break;
            }
        }
        lines.add(at, line);
    }
}
