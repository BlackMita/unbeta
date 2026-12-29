package net.unbeta.content.skyhold;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.Identifier;
import net.minecraft.world.gen.structure.StructureType;

/**
 * The Skyhold: Unbeta's second kind of stronghold - a workshop hollowed into a floating island,
 * ringed by smaller islands, between y 200 and y 300. It is its own registered structure
 * (unbeta:skyhold), so anything can ask "am I inside a Skyhold?".
 */
public final class Skyhold {

    public static final Identifier ID = new Identifier("unbeta", "skyhold");

    public static StructureType<SkyholdStructure> TYPE;
    public static StructurePieceType ISLAND;
    public static StructurePieceType CHEST;
    public static StructurePieceType VAULT;
    public static StructurePieceType UNDERCROFT;
    public static StructurePieceType TASER;

    private Skyhold() {}

    public static void register() {
        StructureType<SkyholdStructure> type = () -> SkyholdStructure.CODEC;
        TYPE = Registry.register(Registries.STRUCTURE_TYPE, ID, type);
        StructurePieceType.Simple island = SkyholdIslandPiece::new;
        ISLAND = Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", "skyhold_island"), island);
        StructurePieceType.Simple chest = SkyholdChestPiece::new;
        CHEST = Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", "skyhold_chest"), chest);
        StructurePieceType.Simple vault = SkyholdVaultPiece::new;
        VAULT = Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", "skyhold_vault"), vault);
        StructurePieceType.Simple undercroft = SkyholdUndercroftPiece::new;
        UNDERCROFT = Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", "skyhold_undercroft"), undercroft);
        StructurePieceType.Simple taser = SkyholdTaserPiece::new;
        TASER = Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", "skyhold_taser"), taser);
        SkyholdSpawnGuard.register();
    }
}
