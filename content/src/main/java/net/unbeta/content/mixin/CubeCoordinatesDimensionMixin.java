package net.unbeta.content.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cube planet: where the CoordinatesDisplay mod names the dimension, it names your face. */
@Pseudo
@Mixin(targets = "dev.boxadactle.coordinatesdisplay.position.PlayerWorldData", remap = false)
public abstract class CubeCoordinatesDimensionMixin {

    @Inject(method = "getDimension(Z)Ljava/lang/String;", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void unbeta_cubeFaceName(boolean color, CallbackInfoReturnable<String> cir) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;
        CubeLayout layout = Cube.of(client.world);
        if (layout == null) return;
        int[] c = layout.faceCoords(client.player.getX(), client.player.getY(), client.player.getZ());
        if (c == null) return;
        String face = Text.translatable("unbeta-content.cube.face." + CubeLayout.FACE_KEYS[c[0]]).getString();
        String text = cir.getReturnValue();
        // Keep the mod's colour code at the front, if it put one there.
        String prefix = text != null && text.length() >= 2 && text.charAt(0) == '§' ? text.substring(0, 2) : "";
        cir.setReturnValue(prefix + Text.translatable("unbeta-content.cube.face_title", face).getString());
    }
}
