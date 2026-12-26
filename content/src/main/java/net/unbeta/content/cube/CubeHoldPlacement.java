package net.unbeta.content.cube;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.gen.chunk.placement.StructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.chunk.placement.StructurePlacementType;

import java.util.Optional;

/**
 * Placement of every kind of stronghold ("type": "unbeta:per_face"): where {@link HoldPlan} says.
 */
public final class CubeHoldPlacement extends StructurePlacement {

    public static final Codec<CubeHoldPlacement> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(p -> p.kind.id),
            Codec.INT.fieldOf("salt").forGetter(p -> p.salt)
    ).apply(i, CubeHoldPlacement::new));

    public static StructurePlacementType<CubeHoldPlacement> TYPE;

    public static void register() {
        TYPE = Registry.register(Registries.STRUCTURE_PLACEMENT, new Identifier("unbeta", "per_face"), () -> CODEC);
    }

    public final CubeHolds.Kind kind;
    private final int salt;

    private CubeHoldPlacement(String kind, int salt) {
        super(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, 1.0F, salt, Optional.empty());
        CubeHolds.Kind k = CubeHolds.Kind.byId(kind);
        if (k == null) throw new IllegalArgumentException("Unknown hold kind " + kind);
        this.kind = k;
        this.salt = salt;
    }

    @Override
    protected boolean isStartChunk(StructurePlacementCalculator calculator, int chunkX, int chunkZ) {
        HoldPlan.Place p = HoldPlan.at(calculator.getStructureSeed(), new ChunkPos(chunkX, chunkZ));
        if (p == null) return false;
        // Normal strongholds and burnholds are one structure to the game (BurnholdStrongholdMixin).
        return p.kind() == this.kind || this.kind == CubeHolds.Kind.STRONGHOLD && p.kind() == CubeHolds.Kind.BURNHOLD;
    }

    @Override
    public StructurePlacementType<?> getType() {
        return TYPE;
    }
}
