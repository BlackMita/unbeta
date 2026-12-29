package net.unbeta.content.taser;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.SpawnReason;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.PoolStructurePiece;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.gen.structure.Structure;
import net.unbeta.content.skyhold.Skyhold;
import net.unbeta.content.skyhold.SkyholdSpace;

import java.util.ArrayList;
import java.util.List;

/** Tazes appear in the rooms of Skyholds, not too near anyone. */
public final class TazeSpawner {

    private static final int ODDS = Integer.getInteger("unbeta.taze.odds", 5);   // every two seconds, one in so many
    private static final int MOST = 3;

    private TazeSpawner() {}

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(TazeSpawner::tick);
    }

    private static void tick(ServerWorld world) {
        if (world.getRegistryKey() != World.OVERWORLD || world.getTime() % 40 != 20) return;
        if (world.getDifficulty() == Difficulty.PEACEFUL || !world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING)) return;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isSpectator() || !SkyholdSpace.isInside(world, p.getBlockPos()) || world.random.nextInt(ODDS) != 0) continue;
            if (world.getEntitiesByType(TazeEntity.TYPE, p.getBoundingBox().expand(48), e -> true).size() < MOST) spawn(world, p);
        }
    }

    private static List<BlockBox> rooms(ServerWorld world, BlockPos pos) {
        List<BlockBox> out = new ArrayList<>();
        Structure s = world.getRegistryManager().get(RegistryKeys.STRUCTURE).get(Skyhold.ID);
        for (long at : world.getChunk(pos).getStructureReferences(s)) {
            StructureStart start = world.getChunk(ChunkPos.getPackedX(at), ChunkPos.getPackedZ(at), ChunkStatus.STRUCTURE_STARTS).getStructureStart(s);
            if (start != null) for (StructurePiece p : start.getChildren()) if (p instanceof PoolStructurePiece) out.add(p.getBoundingBox());
        }
        return out;
    }

    private static void spawn(ServerWorld world, ServerPlayerEntity player) {
        List<BlockBox> rooms = rooms(world, player.getBlockPos());
        if (rooms.isEmpty()) return;
        for (int i = 0; i < 24; i++) {
            BlockBox b = rooms.get(world.random.nextInt(rooms.size()));
            int x = b.getMinX() + world.random.nextInt(b.getBlockCountX()), z = b.getMinZ() + world.random.nextInt(b.getBlockCountZ());
            int y = b.getMinY() + 1 + world.random.nextInt(Math.max(1, Math.min(4, b.getBlockCountY() - 1)));
            double d = Math.sqrt(player.squaredDistanceTo(x + 0.5, y, z + 0.5));
            BlockPos at = new BlockPos(x, y, z);
            if (d < 10 || d > 44 || !world.isChunkLoaded(x >> 4, z >> 4) || world.isSkyVisible(at)) continue;
            TazeEntity t = TazeEntity.TYPE.create(world);
            if (t == null) return;
            t.refreshPositionAndAngles(x + 0.5, y, z + 0.5, world.random.nextFloat() * 360, 0);
            if (!world.isSpaceEmpty(t) || world.containsFluid(t.getBoundingBox())) continue;
            t.initialize(world, world.getLocalDifficulty(at), SpawnReason.NATURAL, null, null);
            world.spawnEntity(t);
            return;
        }
    }
}
