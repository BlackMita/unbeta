package net.unbeta.content.mixin;

import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.StructureSet;
import net.minecraft.structure.StructureStart;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeHoldPlacement;
import net.unbeta.content.cube.CubeHolds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cube planet: while the world makes the structures of a chunk, a hold's spot can be tried (laid out, to see whether
 * the hold can stand there), for the rule "at least one on every face" (CubeHolds).
 */
@Mixin(ChunkGenerator.class)
public abstract class CubeHoldContextMixin {

    @Inject(method = "setStructureStarts", at = @At("HEAD"))
    private void unbeta_cubeHoldTester(DynamicRegistryManager registries, StructurePlacementCalculator calculator, StructureAccessor accessor,
                                       Chunk chunk, StructureTemplateManager templates, CallbackInfo ci) {
        if (!Cube.active()) return;
        ChunkGenerator generator = (ChunkGenerator) (Object) this;
        CubeHolds.tester((kind, pos) -> {
            for (RegistryEntry<StructureSet> entry : calculator.getStructureSets()) {
                StructureSet set = entry.value();
                boolean mine = set.placement() instanceof CubeHoldPlacement p ? p.kind == kind
                        : kind == CubeHolds.Kind.STRONGHOLD ? set.placement() instanceof ConcentricRingsStructurePlacement r && r.getCount() >= 8
                        : kind == CubeHolds.Kind.VILLAGE && set.placement() instanceof net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement
                          && ((StructurePlacementSaltAccess) set.placement()).unbeta$salt() == CubeHolds.VILLAGE_SALT;
                if (!mine) continue;
                for (StructureSet.WeightedEntry e : set.structures()) {
                    var structure = e.structure().value();
                    try {
                        StructureStart start = structure.createStructureStart(registries, generator, generator.getBiomeSource(),
                                calculator.getNoiseConfig(), templates, calculator.getStructureSeed(), pos, 0, chunk,
                                b -> structure.getValidBiomes().contains(b));
                        if (start.hasChildren()) return true;
                    } catch (Throwable t) {
                        // Can't be laid out there.
                    }
                }
            }
            return false;
        });
    }

    @Inject(method = "setStructureStarts", at = @At("RETURN"))
    private void unbeta_cubeHoldTesterDone(DynamicRegistryManager registries, StructurePlacementCalculator calculator, StructureAccessor accessor,
                                           Chunk chunk, StructureTemplateManager templates, CallbackInfo ci) {
        CubeHolds.tester((CubeHolds.Tester) null);
    }
}
