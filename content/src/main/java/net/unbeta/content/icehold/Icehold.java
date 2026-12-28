package net.unbeta.content.icehold;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.Identifier;
import net.minecraft.world.gen.structure.StructureType;

/**
 * The Icehold: the Skyhold's sister, a stronghold on a floating island of snow and ice (its shape: IceholdPlan). It
 * always snows there (IceholdWeather), its water freezes whoever it touches at once (IceholdCold), nothing melts, and
 * Freezes haunt its halls.
 */
public final class Icehold {

    private Icehold() {}

    public static final Identifier ID = new Identifier("unbeta", "icehold");
    /** The height of the plan's lowest layer. */
    public static final int BASE = 189;

    public static StructureType<IceholdStructure> TYPE;
    public static StructurePieceType PIECE;

    public static void register() {
        TYPE = Registry.register(Registries.STRUCTURE_TYPE, ID, () -> IceholdStructure.CODEC);
        StructurePieceType.Simple piece = IceholdPiece::new;
        PIECE = Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", "icehold"), piece);
        IceItems.register();
        FreezeEntity.register();
        IceholdWeather.register();
    }
}
