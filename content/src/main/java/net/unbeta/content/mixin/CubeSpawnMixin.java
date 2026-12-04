package net.unbeta.content.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.level.ServerWorldProperties;
import net.unbeta.content.cube.CubeSpawn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cube planet: a new world's spawn is on dry land near the middle of the top face. */
@Mixin(MinecraftServer.class)
public abstract class CubeSpawnMixin {

    @Inject(method = "setupSpawn", at = @At("TAIL"))
    private static void unbeta_cubeSpawn(ServerWorld world, ServerWorldProperties properties, boolean bonusChest, boolean debugWorld, CallbackInfo ci) {
        CubeSpawn.fix(world);
    }
}
