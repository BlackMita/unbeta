package net.unbeta.content.cube;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.gen.chunk.placement.SpreadType;
import net.minecraft.world.gen.chunk.placement.StructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.chunk.placement.StructurePlacementType;

import java.util.Optional;

/**
 * Placement of skyholds and darkholds ("type": "unbeta-content:per_face"): on a cube planet, spread over each face
 * by its size (CubeHolds); in any other world, a plain random spread with the given spacing.
 */
public final class CubeHoldPlacement extends StructurePlacement {

    public static final Codec<CubeHoldPlacement> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(p -> p.kind.id),
            Codec.INT.fieldOf("spacing").forGetter(p -> p.flat.getSpacing()),
            Codec.INT.fieldOf("separation").forGetter(p -> p.flat.getSeparation()),
            Codec.INT.fieldOf("salt").forGetter(p -> p.salt)
    ).apply(i, CubeHoldPlacement::new));

    public static StructurePlacementType<CubeHoldPlacement> TYPE;

    public static void register() {
        TYPE = Registry.register(Registries.STRUCTURE_PLACEMENT, new Identifier("unbeta-content", "per_face"), () -> CODEC);
    }

    public final CubeHolds.Kind kind;
    private final int salt;
    /** How it is placed in a world that is not a cube. */
    private final RandomSpreadStructurePlacement flat;

    private CubeHoldPlacement(String kind, int spacing, int separation, int salt) {
        super(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, 1.0F, salt, Optional.empty());
        CubeHolds.Kind k = CubeHolds.Kind.byId(kind);
        if (k == null) throw new IllegalArgumentException("Unknown hold kind " + kind);
        this.kind = k;
        this.salt = salt;
        this.flat = new RandomSpreadStructurePlacement(spacing, separation, SpreadType.LINEAR, salt);
    }

    @Override
    protected boolean isStartChunk(StructurePlacementCalculator calculator, int chunkX, int chunkZ) {
        CubeLayout layout = Cube.layout();
        if (layout == null) {
            ChunkPos start = this.flat.getStartChunk(calculator.getStructureSeed(), chunkX, chunkZ);
            return start.x == chunkX && start.z == chunkZ;
        }
        return CubeHolds.isStart(this.kind, layout, calculator.getStructureSeed(), chunkX, chunkZ,
                CubeHolds.tester(this.kind));
    }

    @Override
    public StructurePlacementType<?> getType() {
        return TYPE;
    }
}
