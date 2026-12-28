package net.unbeta.content.icehold;

import com.mojang.serialization.Codec;
import net.minecraft.loot.LootTables;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;
import net.unbeta.content.cube.HoldPlan;
import net.unbeta.content.skyhold.SkyholdChestPiece;
import net.unbeta.content.skyhold.SkyholdSpawnGuard;

import java.util.Optional;

/** Places an Icehold: the island as one piece, and its chests (the same kinds as a Skyhold's). */
public final class IceholdStructure extends Structure {

    public static final Codec<IceholdStructure> CODEC = createCodec(IceholdStructure::new);
    private static final Identifier[] LOOT = {LootTables.STRONGHOLD_CROSSING_CHEST, LootTables.STRONGHOLD_CORRIDOR_CHEST, LootTables.STRONGHOLD_LIBRARY_CHEST};

    public IceholdStructure(Structure.Config config) {
        super(config);
    }

    static Direction side(int i) {
        return Direction.fromHorizontal(i);
    }

    @Override
    public Optional<Structure.StructurePosition> getStructurePosition(Structure.Context context) {
        ChunkPos chunk = context.chunkPos();
        int cx = chunk.getStartX() + 8, cz = chunk.getStartZ() + 8;
        if (SkyholdSpawnGuard.tooClose(cx, cz)) return Optional.empty();
        long seed = context.seed() ^ chunk.toLong() * 0xD6E8FEB86659FD93L;
        boolean trial = HoldPlan.trying();
        return Optional.of(new Structure.StructurePosition(new BlockPos(cx, context.chunkGenerator().getSeaLevel(), cz), collector -> {
            collector.addPiece(new IceholdPiece(cx, cz, seed));
            if (trial) return;   // only seeing whether it fits: the island is all of its outline
            for (IceholdPlan.Chest c : IceholdPlan.of(seed).chests) {
                collector.addPiece(new SkyholdChestPiece(new BlockPos(cx + c.x(), Icehold.BASE + c.y(), cz + c.z()), side(c.facing()), LOOT[c.loot()]));
            }
        }));
    }

    @Override
    public StructureType<?> getType() {
        return Icehold.TYPE;
    }
}
