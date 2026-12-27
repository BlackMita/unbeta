package net.unbeta.content.haunted;

import com.mojang.serialization.Codec;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePiecesCollector;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.structure.pool.StructurePool;
import net.minecraft.structure.pool.StructurePoolBasedGenerator;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A Haunted Village: the game's abandoned village (cobwebs, moss, no lights), as one of the kinds of stronghold. It
 * stands where HoldPlan says, on any dry land: the desert one in deserts, the plains one everywhere else. It is laid out
 * again until it has chests enough for its vault, the vault's key and a few more.
 */
public final class HauntedVillageStructure extends Structure {

    public static final Codec<HauntedVillageStructure> CODEC = createCodec(HauntedVillageStructure::new);

    private static final TagKey<Biome> DESERT = TagKey.of(RegistryKeys.BIOME, new Identifier("moderner_beta", "is_desert"));
    private static final int CHESTS = 5, LAYOUTS = 12;
    private static final boolean DEBUG = System.getProperty("unbeta.holds.survey") != null;
    /** Fewer than the vault and one for its key: no Haunted Village. */
    private static final int LEAST_CHESTS = 2;

    public HauntedVillageStructure(Structure.Config config) {
        super(config);
    }

    private static RegistryKey<StructurePool> pool(String style) {
        return RegistryKey.of(RegistryKeys.TEMPLATE_POOL, new Identifier("unbeta", "haunted/" + style));
    }

    @Override
    public Optional<Structure.StructurePosition> getStructurePosition(Structure.Context context) {
        ChunkPos chunk = context.chunkPos();
        int x = chunk.getStartX(), z = chunk.getStartZ();
        ChunkGenerator generator = context.chunkGenerator();
        // Dry land: the middle, and most of the ground about it.
        int sea = generator.getSeaLevel(), wet = 0, middle = 0;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                int y = generator.getHeight(x + i * 36, z + j * 36, Heightmap.Type.OCEAN_FLOOR_WG, context.world(), context.noiseConfig());
                if (i == 0 && j == 0) middle = y;
                if (y < sea) wet++;
            }
        }
        if (middle < sea || wet > 2) return Optional.empty();
        RegistryEntry<Biome> biome = context.biomeSource().getBiome(x >> 2, middle >> 2, z >> 2, context.noiseConfig().getMultiNoiseSampler());
        var start = context.dynamicRegistryManager().get(RegistryKeys.TEMPLATE_POOL).getEntry(pool(biome.isIn(DESERT) ? "desert" : "plains"));
        if (start.isEmpty()) return Optional.empty();

        long t0 = System.nanoTime();
        List<StructurePiece> best = List.of();
        int most = 0;
        for (int i = 0; i < LAYOUTS && most < CHESTS; i++) {
            Optional<Structure.StructurePosition> grown = StructurePoolBasedGenerator.generate(context, start.get(), Optional.empty(), 6,
                    new BlockPos(x, 0, z), true, Optional.of(Heightmap.Type.WORLD_SURFACE_WG), 80);
            if (grown.isEmpty()) continue;
            StructurePiecesCollector collector = new StructurePiecesCollector();
            grown.get().generator().ifLeft(gen -> gen.accept(collector)).ifRight(done -> done.toList().pieces().forEach(collector::addPiece));
            List<StructurePiece> pieces = new ArrayList<>(collector.toList().pieces());
            int chests = HauntedVault.chests(pieces).size();
            if (chests > most) {
                most = chests;
                best = pieces;
            }
        }
        if (DEBUG) org.slf4j.LoggerFactory.getLogger("Unbeta Holds").info("SURVEY haunted {}: {} chests in {} pieces, {} ms", chunk, most, best.size(), (System.nanoTime() - t0) / 1000000);
        if (most < LEAST_CHESTS) return Optional.empty();
        List<StructurePiece> village = best;
        return Optional.of(new Structure.StructurePosition(new BlockPos(x, middle, z), collector -> village.forEach(collector::addPiece)));
    }

    /** The village stands in this chunk: now its vault, its mimics and the key. */
    @Override
    public void postPlace(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box,
                          ChunkPos chunkPos, StructurePiecesList pieces) {
        HauntedVault.finish(world, random, box);
    }

    @Override
    public StructureType<?> getType() {
        return HauntedVillages.TYPE;
    }
}
