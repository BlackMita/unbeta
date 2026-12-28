package net.unbeta.content.icehold;

import net.minecraft.entity.Entity;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.structure.Structure;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/** "Is this at an Icehold?" Reads only chunks already loaded, so it may be asked from anywhere on the server's thread. */
public final class IceholdSpace {

    private IceholdSpace() {}

    /** How far under the island still counts. */
    static final int BELOW = 6;
    private static final Map<World, Structure> KNOWN = new WeakHashMap<>();

    private static @Nullable Structure structure(ServerWorld world) {
        if (world.getRegistryKey() != World.OVERWORLD) return null;
        return KNOWN.computeIfAbsent(world, w -> w.getRegistryManager().get(RegistryKeys.STRUCTURE).get(Icehold.ID));
    }

    /** Within an Icehold's footprint, at any height. */
    public static boolean inFootprint(ServerWorld world, BlockPos pos) {
        Structure s = structure(world);
        if (s == null) return false;
        WorldChunk chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && !chunk.getStructureReferences(s).isEmpty();
    }

    /** On, in or just about its island. */
    public static boolean isInside(World world, BlockPos pos) {
        return pos.getY() >= Icehold.BASE - BELOW && world instanceof ServerWorld sw && inFootprint(sw, pos);
    }

    public static boolean isInside(Entity e) {
        return isInside(e.getWorld(), e.getBlockPos());
    }

    /** The Icehold whose footprint (or its edge, up to two chunks on) this is, or null. */
    static @Nullable IceholdPiece near(ServerWorld world, BlockPos pos) {
        Structure s = structure(world);
        if (s == null) return null;
        for (int r = 0; r <= 2; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    WorldChunk chunk = world.getChunkManager().getWorldChunk((pos.getX() >> 4) + dx, (pos.getZ() >> 4) + dz);
                    if (chunk == null) continue;
                    for (long at : chunk.getStructureReferences(s)) {
                        StructureStart start = world.getChunk(ChunkPos.getPackedX(at), ChunkPos.getPackedZ(at), ChunkStatus.STRUCTURE_STARTS).getStructureStart(s);
                        if (start == null) continue;
                        for (StructurePiece p : start.getChildren()) if (p instanceof IceholdPiece ice) return ice;
                    }
                }
            }
        }
        return null;
    }
}
