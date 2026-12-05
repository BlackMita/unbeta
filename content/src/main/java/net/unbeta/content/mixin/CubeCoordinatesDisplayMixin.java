package net.unbeta.content.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: the CoordinatesDisplay mod shows where you are on your face (x and z from the middle of the face),
 * not where the face happens to be kept in the world.
 */
@Pseudo
@Mixin(targets = "dev.boxadactle.coordinatesdisplay.position.Position", remap = false)
public abstract class CubeCoordinatesDisplayMixin {

    @Inject(method = "of(Lnet/minecraft/class_1657;)Ldev/boxadactle/coordinatesdisplay/position/Position;", at = @At("RETURN"), remap = false, require = 0)
    private static void unbeta_cubeFaceCoords(PlayerEntity player, CallbackInfoReturnable<Object> cir) {
        if (player == null) return;
        CubeLayout layout = Cube.of(player.getWorld());
        if (layout == null) return;
        int[] c = layout.faceCoords(player.getX(), player.getY(), player.getZ());
        if (c == null) return;
        Object position = cir.getReturnValue();
        try {
            int offset = layout.offsetX(c[0]);
            BlockPos block = new BlockPos(c[1], c[2], c[3]);
            Class<?> posClass = Class.forName("dev.boxadactle.coordinatesdisplay.position.PlayerPos");
            Object pos = posClass.getConstructor(double.class, double.class, double.class, ChunkPos.class, BlockPos.class)
                    .newInstance(player.getX() - offset, player.getY(), player.getZ(), new ChunkPos(block), block);
            position.getClass().getField("position").set(position, pos);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // A different version of the mod: leave its numbers as they are.
        }
    }
}
