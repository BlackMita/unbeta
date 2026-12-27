package net.unbeta.content.mixin;

import net.minecraft.structure.PoolStructurePiece;
import net.minecraft.structure.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a jigsaw piece gets its building from (HauntedVault looks for chests in it). */
@Mixin(PoolStructurePiece.class)
public interface PoolPieceTemplatesAccess {
    @Accessor("structureTemplateManager")
    StructureTemplateManager unbeta$templates();
}
