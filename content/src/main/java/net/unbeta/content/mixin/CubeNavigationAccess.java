package net.unbeta.content.mixin;

import net.minecraft.entity.ai.pathing.EntityNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Cube planet: how fast a mob is walking its path, to carry the walk on over an edge (see CubeServer). */
@Mixin(EntityNavigation.class)
public interface CubeNavigationAccess {

    @Accessor("speed")
    double unbeta$speed();
}
