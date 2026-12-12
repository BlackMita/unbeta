package net.unbeta.content.mixin;

import com.mojang.datafixers.util.Pair;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureSet;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.structure.Structure;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeHolds;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: finding villages, strongholds, darkholds and skyholds (/locate, the Eye of Ender, maps) goes straight to
 * where the planet's plan puts them (CubeHolds), nearest over the surface. The game's own search walked a flat
 * world's grid and laid out a structure at every spot on it on the spot, which froze the server for minutes.
 */
@Mixin(ChunkGenerator.class)
public abstract class CubeLocateMixin {

    @Inject(method = "locateStructure", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeLocate(ServerWorld world, RegistryEntryList<Structure> structures, BlockPos center, int radius,
                                   boolean skipReferenced, CallbackInfoReturnable<Pair<BlockPos, RegistryEntry<Structure>>> cir) {
        CubeLayout layout = Cube.of(world);
        if (layout == null) return;
        StructurePlacementCalculator calculator = world.getChunkManager().getStructurePlacementCalculator();
        // Only when every structure asked for is placed by the planet's plan; anything else is found the game's way.
        java.util.Map<CubeHolds.Kind, RegistryEntry<Structure>> kinds = new java.util.EnumMap<>(CubeHolds.Kind.class);
        for (RegistryEntry<Structure> wanted : structures) {
            CubeHolds.Kind kind = null;
            boolean placed = false;
            for (RegistryEntry<StructureSet> set : calculator.getStructureSets()) {
                if (set.value().structures().stream().noneMatch(e -> e.structure().equals(wanted))) continue;
                placed = true;
                kind = CubeHolds.kindOf(set.value());
                if (kind != null) break;
            }
            // In no set at all (Unbeta leaves many out): never built, so nothing to look for.
            if (!placed) continue;
            if (kind == null) return;
            kinds.putIfAbsent(kind, wanted);
        }
        if (kinds.isEmpty()) {
            cir.setReturnValue(null);
            return;
        }
        CubeHolds.Tester tester = CubeHolds.testerFor(world.getRegistryManager(), (ChunkGenerator) (Object) this, calculator,
                world.getStructureTemplateManager(), world);
        Pair<BlockPos, RegistryEntry<Structure>> best = null;
        double bestFar = Double.POSITIVE_INFINITY;
        for (var e : kinds.entrySet()) {
            CubeHolds.Kind kind = e.getKey();
            ChunkPos p = CubeHolds.nearest(kind, layout, calculator.getStructureSeed(), center.getX(), center.getZ(), pos -> tester.builds(kind, pos));
            if (p == null) continue;
            double far = layout.surfaceDistance(center.getX(), center.getZ(), p.getCenterX(), p.getCenterZ());
            if (far < bestFar) {
                bestFar = far;
                best = Pair.of(new BlockPos(p.getStartX(), 0, p.getStartZ()), e.getValue());
            }
        }
        cir.setReturnValue(best);
    }
}
