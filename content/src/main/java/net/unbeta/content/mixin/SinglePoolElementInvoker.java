package net.unbeta.content.mixin;

import net.minecraft.structure.StructureTemplate;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.structure.pool.SinglePoolElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The building of a jigsaw piece. */
@Mixin(SinglePoolElement.class)
public interface SinglePoolElementInvoker {
    @Invoker("getStructure")
    StructureTemplate unbeta$structure(StructureTemplateManager templates);
}
