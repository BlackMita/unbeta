package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.util.Pair;
import net.minecraft.server.command.LocateCommand;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeCoords;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** /locate on a cube planet names the face and the place on it. (Clicking it still takes you there.) */
@Mixin(LocateCommand.class)
public class CubeLocateTextMixin {

    @ModifyArg(method = "sendCoordinates(Lnet/minecraft/server/command/ServerCommandSource;Lnet/minecraft/util/math/BlockPos;Lcom/mojang/datafixers/util/Pair;Ljava/lang/String;ZLjava/lang/String;Ljava/time/Duration;)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/text/Texts;bracketed(Lnet/minecraft/text/Text;)Lnet/minecraft/text/MutableText;"))
    private static Text unbeta_faceCoords(Text shown, @Local(argsOnly = true) ServerCommandSource source, @Local(argsOnly = true) Pair<BlockPos, ?> result,
                                          @Local(argsOnly = true) boolean includeY) {
        if (Cube.of(source.getWorld()) == null) return shown;
        BlockPos p = result.getFirst();
        return CubeCoords.text(source.getWorld(), p.getX(), includeY ? String.valueOf(p.getY()) : "~", p.getZ());
    }
}
