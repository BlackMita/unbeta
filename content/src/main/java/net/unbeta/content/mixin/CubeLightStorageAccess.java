package net.unbeta.content.mixin;

import net.minecraft.world.chunk.light.LightStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LightStorage.class)
public interface CubeLightStorageAccess {
    @Invoker("hasSection")
    boolean unbeta$hasSection(long sectionPos);

    @Invoker("get")
    int unbeta$get(long blockPos);
}
