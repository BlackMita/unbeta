package net.unbeta.content.icehold;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.SpawnReason;
import net.minecraft.fluid.Fluids;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What goes on at an Icehold while anyone is there: it is always snowing (each player's game is told where, and draws
 * it: IceholdSnow), snow settles, open water freezes over in a quarter of the usual time, and Freezes come.
 */
public final class IceholdWeather {

    private IceholdWeather() {}

    public static final Identifier PACKET = new Identifier("unbeta", "icehold");
    /** Freezes near a player at once, at most. */
    private static final int MOST = 4;
    private static final int ODDS = Integer.getInteger("unbeta.freeze.odds", 5);

    private static final Map<UUID, Long> TOLD = new HashMap<>();
    private static final Map<UUID, IceholdPiece> BY = new HashMap<>();

    static void register() {
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.getRegistryKey() == World.OVERWORLD) tick(world);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
            TOLD.remove(handler.player.getUuid());
            BY.remove(handler.player.getUuid());
        }));
    }

    private static void tick(ServerWorld world) {
        Map<Long, IceholdPiece> here = null;
        for (ServerPlayerEntity player : world.getPlayers()) {
            UUID id = player.getUuid();
            if ((world.getTime() + player.getId()) % 10 == 0) {
                IceholdPiece ice = IceholdSpace.near(world, player.getBlockPos());
                BY.put(id, ice);
                long key = ice == null ? 0 : ((long) ice.cx << 32 ^ ice.cz & 0xFFFFFFFFL) | 1L << 63;
                Long told = TOLD.put(id, key);
                if (told == null || told != key) {
                    PacketByteBuf buf = PacketByteBufs.create();
                    buf.writeBoolean(ice != null);
                    if (ice != null) {
                        buf.writeInt(ice.cx);
                        buf.writeInt(ice.cz);
                    }
                    if (ServerPlayNetworking.canSend(player, PACKET)) ServerPlayNetworking.send(player, PACKET, buf);
                    else TOLD.remove(id);
                }
            }
            IceholdPiece ice = BY.get(id);
            if (ice == null) continue;
            if (here == null) here = new HashMap<>();
            here.put(ice.seed, ice);
            if (world.getTime() % 40 == 0 && !player.isSpectator() && IceholdSpace.isInside(player)) freezes(world, player, ice);
        }
        if (here != null) for (IceholdPiece ice : here.values()) cold(world, ice);
    }

    /** One tick of its weather: the game freezes one spot of a chunk every 16 ticks or so; here it is every 4. */
    private static void cold(ServerWorld world, IceholdPiece ice) {
        int r = IceholdPlan.HALF;
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int x = ice.cx - r >> 4; x <= ice.cx + r >> 4; x++) {
            for (int z = ice.cz - r >> 4; z <= ice.cz + r >> 4; z++) {
                if (world.random.nextInt(4) != 0) continue;
                m.set((x << 4) + world.random.nextInt(16), 0, (z << 4) + world.random.nextInt(16));
                if (!world.shouldTickBlocksInChunk(net.minecraft.util.math.ChunkPos.toLong(x, z))) continue;
                BlockPos top = world.getTopPosition(Heightmap.Type.MOTION_BLOCKING, m), under = top.down();
                if (under.getY() < Icehold.BASE - IceholdSpace.BELOW) continue;
                BlockState s = world.getBlockState(under);
                if (s.isOf(Blocks.WATER) && world.getFluidState(under).getFluid() == Fluids.WATER) {
                    // From the edges in, as anywhere.
                    boolean edge = false;
                    for (Direction d : Direction.Type.HORIZONTAL) edge |= !world.isWater(under.offset(d));
                    if (edge) world.setBlockState(under, Blocks.ICE.getDefaultState());
                } else if (world.random.nextInt(8) == 0 && world.getBlockState(top).isAir()) {
                    BlockState snow = Blocks.SNOW.getDefaultState();
                    if (snow.canPlaceAt(world, top)) world.setBlockState(top, snow);
                }
            }
        }
    }

    /** Freezes appear in its buildings and halls, out of nowhere, not too near. */
    private static void freezes(ServerWorld world, ServerPlayerEntity player, IceholdPiece ice) {
        if (world.getDifficulty() == Difficulty.PEACEFUL || !world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING)) return;
        if (world.random.nextInt(ODDS) != 0) return;
        if (world.getEntitiesByType(FreezeEntity.TYPE, player.getBoundingBox().expand(48), e -> true).size() >= MOST) return;
        List<int[]> places = IceholdPlan.of(ice.seed).places;
        Set<int[]> tried = new HashSet<>();
        for (int i = 0; i < 12; i++) {
            int[] p = places.get(world.random.nextInt(places.size()));
            if (!tried.add(p)) continue;
            int x = ice.cx + p[0] + world.random.nextInt(p[3] * 2 + 1) - p[3], z = ice.cz + p[2] + world.random.nextInt(p[3] * 2 + 1) - p[3], y = Icehold.BASE + p[1] + world.random.nextInt(2);
            double d = Math.sqrt(player.squaredDistanceTo(x + 0.5, y, z + 0.5));
            if (d < 9 || d > 44) continue;
            BlockPos at = new BlockPos(x, y, z);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
            FreezeEntity f = FreezeEntity.TYPE.create(world);
            if (f == null) return;
            f.refreshPositionAndAngles(x + 0.5, y, z + 0.5, world.random.nextFloat() * 360, 0);
            if (!world.isSpaceEmpty(f) || world.containsFluid(f.getBoundingBox())) continue;
            f.initialize(world, world.getLocalDifficulty(at), SpawnReason.NATURAL, null, null);
            world.spawnEntity(f);
            return;
        }
    }
}
