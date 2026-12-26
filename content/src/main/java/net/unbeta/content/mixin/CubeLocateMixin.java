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
import net.unbeta.content.cube.HoldPlan;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Finding strongholds of any kind (/locate, the Eye of Ender, Goldreath) goes straight to where the plan puts them
 * (HoldPlan), in any world; and on a cube planet, villages likewise (CubeHolds). The game's own search knows neither.
 */
@Mixin(ChunkGenerator.class)
public abstract class CubeLocateMixin {

    @Inject(method = "locateStructure", at = @At("HEAD"), cancellable = true)
    private void unbeta_cubeLocate(ServerWorld world, RegistryEntryList<Structure> structures, BlockPos center, int radius,
                                   boolean skipReferenced, CallbackInfoReturnable<Pair<BlockPos, RegistryEntry<Structure>>> cir) {
        CubeLayout layout = Cube.of(world);
        StructurePlacementCalculator calculator = world.getChunkManager().getStructurePlacementCalculator();
        // Only when every structure asked for is placed by the plan; anything else is found the game's way.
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
            if (!placed && layout != null) continue;
            if (kind == null || layout == null && !kind.hold()) return;
            kinds.putIfAbsent(kind, wanted);
            if (kind == CubeHolds.Kind.STRONGHOLD) kinds.putIfAbsent(CubeHolds.Kind.BURNHOLD, wanted);
        }
        if (kinds.isEmpty()) {
            if (layout != null) cir.setReturnValue(null);
            return;
        }
        Pair<BlockPos, RegistryEntry<Structure>> best = null;
        double bestFar = Double.POSITIVE_INFINITY;
        java.util.List<CubeHolds.Kind> holds = kinds.keySet().stream().filter(CubeHolds.Kind::hold).toList();
        if (!holds.isEmpty()) {
            HoldPlan.Place p = HoldPlan.nearest(world, holds, center.getX(), center.getZ(), radius * 16);
            if (p != null) {
                bestFar = layout != null ? layout.surfaceDistance(center.getX(), center.getZ(), p.pos().getCenterX(), p.pos().getCenterZ()) : 0;
                best = Pair.of(new BlockPos(p.pos().getStartX(), 0, p.pos().getStartZ()), kinds.get(p.kind()));
            }
        }
        RegistryEntry<Structure> village = kinds.get(CubeHolds.Kind.VILLAGE);
        if (village != null) {
            CubeHolds.Tester tester = CubeHolds.testerFor(world.getRegistryManager(), (ChunkGenerator) (Object) this, calculator,
                    world.getStructureTemplateManager(), world);
            ChunkPos p = CubeHolds.nearest(CubeHolds.Kind.VILLAGE, layout, calculator.getStructureSeed(), center.getX(), center.getZ(),
                    pos -> tester.builds(CubeHolds.Kind.VILLAGE, pos));
            if (p != null && layout.surfaceDistance(center.getX(), center.getZ(), p.getCenterX(), p.getCenterZ()) < bestFar) {
                best = Pair.of(new BlockPos(p.getStartX(), 0, p.getStartZ()), village);
            }
        }
        cir.setReturnValue(best);
    }
}
