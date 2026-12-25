package net.unbeta.content.worldgen;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Takes out of every chunk, as it loads (new or old), what Unbeta no longer has: emerald ore becomes stone (or
 * deepslate), infested blocks become the plain blocks they look like (no silverfish), and an old Darkhold's Endermite
 * spawner gives way to a few Endersnails.
 */
public final class WorldScrub {

    private WorldScrub() {}

    private static final Map<Block, Block> SWAP = new IdentityHashMap<>();

    public static void register() {
        SWAP.put(Blocks.EMERALD_ORE, Blocks.STONE);
        SWAP.put(Blocks.DEEPSLATE_EMERALD_ORE, Blocks.DEEPSLATE);
        SWAP.put(Blocks.INFESTED_STONE, Blocks.STONE);
        SWAP.put(Blocks.INFESTED_COBBLESTONE, Blocks.COBBLESTONE);
        SWAP.put(Blocks.INFESTED_STONE_BRICKS, Blocks.STONE_BRICKS);
        SWAP.put(Blocks.INFESTED_MOSSY_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS);
        SWAP.put(Blocks.INFESTED_CRACKED_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS);
        SWAP.put(Blocks.INFESTED_CHISELED_STONE_BRICKS, Blocks.CHISELED_STONE_BRICKS);
        SWAP.put(Blocks.INFESTED_DEEPSLATE, Blocks.DEEPSLATE);
        ServerChunkEvents.CHUNK_LOAD.register(WorldScrub::scrub);
    }

    /** The plain block for one Unbeta took out, or null. */
    public static Block plain(Block b) {
        return SWAP.get(b);
    }

    private static void scrub(ServerWorld world, WorldChunk chunk) {
        ChunkSection[] sections = chunk.getSectionArray();
        boolean changed = false;
        for (int i = 0; i < sections.length; i++) {
            ChunkSection section = sections[i];
            if (section == null || section.isEmpty() || !section.hasAny(s -> SWAP.containsKey(s.getBlock()))) continue;
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        BlockState s = section.getBlockState(x, y, z);
                        Block to = SWAP.get(s.getBlock());
                        if (to == null) continue;
                        BlockState plain = to.getDefaultState();
                        if (s.contains(net.minecraft.state.property.Properties.AXIS) && plain.contains(net.minecraft.state.property.Properties.AXIS)) {
                            plain = plain.with(net.minecraft.state.property.Properties.AXIS, s.get(net.minecraft.state.property.Properties.AXIS));
                        }
                        section.setBlockState(x, y, z, plain, false);
                        changed = true;
                    }
                }
            }
        }
        // Endermite spawners (Darkholds made before Endersnails).
        List<BlockPos> spawners = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockEntity> e : chunk.getBlockEntities().entrySet()) {
            if (e.getValue() instanceof MobSpawnerBlockEntity spawner) {
                NbtCompound nbt = spawner.createNbt();
                if (nbt.toString().contains("minecraft:endermite")) spawners.add(e.getKey().toImmutable());
            }
        }
        if (!spawners.isEmpty()) {
            // Not while the chunk is still loading: on the next tick.
            world.getServer().execute(() -> {
                for (BlockPos p : spawners) {
                    if (!world.isChunkLoaded(p) || !(world.getBlockEntity(p) instanceof MobSpawnerBlockEntity)) continue;
                    world.setBlockState(p, Blocks.AIR.getDefaultState());
                    net.unbeta.content.darkhold.DarkholdChallenges.snails(world, p);
                }
            });
        }
        if (changed) chunk.setNeedsSaving(true);
    }
}
