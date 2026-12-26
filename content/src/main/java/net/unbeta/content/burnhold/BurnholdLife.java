package net.unbeta.content.burnhold;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.SpawnReason;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.PersistentState;
import net.unbeta.content.serpent.BoneSerpentEntity;
import net.unbeta.content.serpent.BoneSerpents;
import net.unbeta.content.stronghold.StrongholdSpace;
import net.unbeta.content.unmason.UnmasonEntity;
import net.unbeta.content.unmason.UnmasonRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who lives in a burnhold, looked after while a player is about the place.
 *
 * Bone Serpents: seven in a big one (three in a small), each with a lake of its own: some in the bottom lake, the rest
 * in the islands' biggest. When one dies, another comes to that same lake a Minecraft day later. Unmasons: a handful
 * walking its rooms and walkways, whatever the light.
 */
public final class BurnholdLife {

    private BurnholdLife() {}

    private static final int EVERY = 100;
    /** A Minecraft day. */
    static final int REPLACE = Integer.getInteger("unbeta.serpent.replace", 24000);

    static void register() {
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.getTime() % EVERY != 17) return;
            Set<Long> done = new HashSet<>();
            for (ServerPlayerEntity player : world.getPlayers()) {
                StructureStart start = StrongholdSpace.startAt(world, player.getBlockPos());
                if (start == null || !done.add(start.getPos().toLong())) continue;
                for (StructurePiece p : start.getChildren()) {
                    if (p instanceof BurnholdCavernPiece cavern) {
                        serpents(world, start, cavern);
                        unmasons(world, start, cavern);
                        break;
                    }
                }
            }
        });
    }

    private static Box box(BurnholdCavernPiece c) {
        return Box.from(c.getBoundingBox()).expand(4);
    }

    // ------------------------------------------------------------------ serpents

    /** Each lake with a serpent of its own: the first few are the bottom lake (null). */
    private static List<BurnholdIslandPiece> homes(StructureStart start, BurnholdCavernPiece cavern) {
        boolean big = cavern.radius >= 60;
        List<BurnholdIslandPiece> lakes = new ArrayList<>();
        for (StructurePiece p : start.getChildren()) if (p instanceof BurnholdIslandPiece i && i.lakeDepth > 0) lakes.add(i);
        lakes.sort(Comparator.comparingDouble(i -> -i.lakeR));
        List<BurnholdIslandPiece> out = new ArrayList<>();
        for (int i = 0; i < (big ? 3 : 2); i++) out.add(null);
        for (int i = 0; i < (big ? 4 : 1) && i < lakes.size(); i++) out.add(lakes.get(i));
        return out;
    }

    private static void serpents(ServerWorld world, StructureStart start, BurnholdCavernPiece cavern) {
        long key = start.getPos().toLong();
        List<BurnholdIslandPiece> homes = homes(start, cavern);
        State state = State.of(world);
        long[] due = state.due.computeIfAbsent(key, k -> new long[homes.size()]);
        if (due.length < homes.size()) state.due.put(key, due = java.util.Arrays.copyOf(due, homes.size()));
        List<BoneSerpentEntity> here = world.getEntitiesByClass(BoneSerpentEntity.class, box(cavern), BoneSerpentEntity::isAlive);
        int count = here.size();
        long now = world.getTime();
        for (int slot = 0; slot < homes.size() && count < homes.size(); slot++) {
            // due: 0 never had one; above 0, when the next may come; -t, one is alive, last seen at t.
            int s = slot;
            if (here.stream().anyMatch(e -> e.burnhold == key && e.burnSlot == s)) {
                due[slot] = -now;
                continue;
            }
            BlockPos at = spot(world, cavern, homes.get(slot));
            if (at == null) continue;                      // its lake isn't loaded
            if (due[slot] < 0) {
                // Alive when last seen, but not about: give it a day of being missed before another comes.
                due[slot] = Math.max(now, -due[slot]) + REPLACE;
                continue;
            }
            if (due[slot] > now) continue;
            BoneSerpentEntity e = BoneSerpents.SERPENT.create(world);
            if (e == null) return;
            e.burnhold = key;
            e.burnSlot = slot;
            e.refreshPositionAndAngles(at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, world.random.nextFloat() * 360, 0);
            if (!world.spawnEntity(e)) continue;
            due[slot] = -now;
            count++;
        }
        state.markDirty();
    }

    /** A burnhold's serpent has died: the next comes to the same lake a day from now. */
    public static void serpentDied(ServerWorld world, long burnhold, int slot) {
        State state = State.of(world);
        long[] due = state.due.get(burnhold);
        if (due == null || slot < 0 || slot >= due.length) return;
        due[slot] = world.getTime() + REPLACE;
        state.markDirty();
    }

    /** Somewhere in this lake with room for it, or null if there's none loaded. */
    private static @Nullable BlockPos spot(ServerWorld world, BurnholdCavernPiece cavern, @Nullable BurnholdIslandPiece lake) {
        Random r = world.random;
        for (int t = 0; t < 30; t++) {
            double reach = lake == null ? cavern.radius * 0.7 : lake.lakeR * 0.7;
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * reach;
            BlockPos p = lake == null
                    ? BlockPos.ofFloored(cavern.cx + Math.cos(a) * d, cavern.lakeLevel() - 3, cavern.cz + Math.sin(a) * d)
                    : BlockPos.ofFloored(lake.lakeX + Math.cos(a) * d, lake.ground - 2, lake.lakeZ + Math.sin(a) * d);
            if (!world.shouldTickEntity(p)) continue;
            if (world.getFluidState(p).isIn(FluidTags.LAVA) && world.getFluidState(p).isStill() && world.getFluidState(p.up()).isIn(FluidTags.LAVA)) return p;
        }
        return null;
    }

    // ------------------------------------------------------------------ Unmasons

    private static void unmasons(ServerWorld world, StructureStart start, BurnholdCavernPiece cavern) {
        int most = cavern.radius >= 60 ? 9 : 4;
        if (world.getEntitiesByClass(UnmasonEntity.class, box(cavern), UnmasonEntity::isAlive).size() >= most) return;
        List<BurnholdBuildingPiece> rooms = new ArrayList<>();
        for (StructurePiece p : start.getChildren()) if (p instanceof BurnholdBuildingPiece b) rooms.add(b);
        if (rooms.isEmpty()) return;
        for (int t = 0; t < 12; t++) {
            BurnholdBuildingPiece b = rooms.get(world.random.nextInt(rooms.size()));
            BlockPos at = new BlockPos(b.midX(), b.floor + 1, b.midZ());
            if (!world.shouldTickEntity(at) || !world.getBlockState(at).isAir() || !world.getBlockState(at.up()).isAir()
                    || !world.getBlockState(at.down()).isSolidBlock(world, at.down())) continue;
            var near = world.getClosestPlayer(at.getX(), at.getY(), at.getZ(), 20, false);
            if (near != null) continue;   // never pops up beside someone
            UnmasonEntity e = UnmasonRegistry.UNMASON.create(world);
            if (e == null) return;
            e.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, world.random.nextFloat() * 360, 0);
            e.initialize(world, world.getLocalDifficulty(at), SpawnReason.NATURAL, null, null);
            e.liveInBurnhold();
            world.spawnEntity(e);
            return;
        }
    }

    // ------------------------------------------------------------------ remembered with the world

    private static final class State extends PersistentState {
        final Map<Long, long[]> due = new HashMap<>();

        static State of(ServerWorld world) {
            return world.getPersistentStateManager().getOrCreate(State::read, State::new, "unbeta_burnholds");
        }

        static State read(NbtCompound nbt) {
            State s = new State();
            for (String k : nbt.getKeys()) s.due.put(Long.parseLong(k), nbt.getLongArray(k));
            return s;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            this.due.forEach((k, v) -> nbt.putLongArray(Long.toString(k), v));
            return nbt;
        }
    }
}
