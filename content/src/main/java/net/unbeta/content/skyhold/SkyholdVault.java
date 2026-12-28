package net.unbeta.content.skyhold;

import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockPos;
import net.unbeta.content.stronghold.StrongholdVault;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A Skyhold's (or an Icehold's) vault plan, in the same shape as a stone stronghold's (see StrongholdVault). */
public final class SkyholdVault {

    public static final net.minecraft.util.Identifier PRIZE = new net.minecraft.util.Identifier("cloudboots", "cloud_boots");
    /** Half the vaults hold a Hang Glider instead of the Cloud Boots (if the Hang Glider mod is there). */
    public static final net.minecraft.util.Identifier GLIDER = new net.minecraft.util.Identifier("hangglider", "hang_glider");

    /** This vault's prize: a fixed 50/50 roll for each vault, so it never changes once the Skyhold is made. */
    static net.minecraft.util.Identifier prize(BlockPos vault) {
        long roll = vault.asLong() * 0xC2B2AE3D27D4EB4FL;
        roll ^= roll >>> 29;
        boolean glider = (roll & 1L) == 0 && net.minecraft.registry.Registries.ITEM.containsId(GLIDER);
        return glider ? GLIDER : PRIZE;
    }

    private SkyholdVault() {}

    public static StrongholdVault.Plan plan(StructureStart start) {
        BlockPos vault = null;
        List<BlockPos> chests = new ArrayList<>();
        for (StructurePiece p : start.getChildren()) {
            if (p instanceof SkyholdVaultPiece v) vault = v.vaultPos();
            else if (p instanceof net.unbeta.content.icehold.IceholdPiece ice) vault = ice.vaultPos();
            else if (p instanceof SkyholdChestPiece c) chests.add(c.pos());
        }
        if (vault == null) return null;
        if (chests.isEmpty()) return new StrongholdVault.Plan(vault, null, null, prize(vault));
        long mix = vault.asLong() * 0x9E3779B97F4A7C15L;
        BlockPos keyChest = chests.get((int) Math.floorMod(mix ^ (mix >>> 31), (long) chests.size()));
        UUID keyId = UUID.nameUUIDFromBytes(("unbeta:skyhold_vault:" + vault.asLong()).getBytes(StandardCharsets.UTF_8));
        return new StrongholdVault.Plan(vault, keyChest, keyId, prize(vault));
    }
}
