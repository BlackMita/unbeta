package net.unbeta.content.mixin;

import net.minecraft.item.Item;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.unbeta.content.cube.CubeLean;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Cube planet: buckets and other items that reach for a block reach along a leaning player's crosshair. */
@Mixin(Item.class)
public abstract class CubeAimRaycastMixin {

    @ModifyArg(method = "raycast", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/RaycastContext;<init>(Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/world/RaycastContext$ShapeType;Lnet/minecraft/world/RaycastContext$FluidHandling;Lnet/minecraft/entity/Entity;)V"))
    private static Vec3d unbeta_cubeAimReach(Vec3d eye, Vec3d end, RaycastContext.ShapeType shape, RaycastContext.FluidHandling fluids,
                                             net.minecraft.entity.Entity player) {
        Vec3d reach = end.subtract(eye);
        Vec3d leaned = CubeLean.crosshair(player, reach);
        return leaned == reach ? end : eye.add(leaned);
    }
}
