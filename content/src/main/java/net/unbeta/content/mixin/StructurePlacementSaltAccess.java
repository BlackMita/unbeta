package net.unbeta.content.mixin;

import net.minecraft.world.gen.chunk.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The salt of a structure placement (villages are known by theirs: CubeHolds.VILLAGE_SALT). */
@Mixin(StructurePlacement.class)
public interface StructurePlacementSaltAccess {
    @Invoker("getSalt")
    int unbeta$salt();
}
