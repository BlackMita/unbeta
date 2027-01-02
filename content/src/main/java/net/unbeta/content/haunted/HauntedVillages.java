package net.unbeta.content.haunted;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;
import net.unbeta.content.mimic.MimicAccess;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Haunted Villages, once they stand: each player's game is told of the one nearby (for the red sky, HauntedSky), no mob
 * spawns in one but Stalkers, and carrying a Blood Totem out of one is noticed.
 */
public final class HauntedVillages {

    private HauntedVillages() {}

    public static final Identifier ID = new Identifier("unbeta", "haunted_village");
    public static final Identifier NEARBY = new Identifier("unbeta", "haunted_nearby");
    public static StructureType<HauntedVillageStructure> TYPE;

    /** How far off a player's game is told of one (blocks from its border), and past what it is told it's gone. */
    private static final int TELL = 72, FORGET = 96;
    /** Leaving means getting this far past the border. */
    private static final int LEFT = 6;
    private static final int FOLLOWS_AFTER = 40;

    /** A village a player is by or in. */
    private static final class Visit {
        StructureStart near;
        HauntedArea area;
        boolean inside;
        long follows = -1;
        final StalkerAmbush.Watch ambush = new StalkerAmbush.Watch();
    }

    private static final Map<UUID, Visit> VISITS = new HashMap<>();

    public static void register() {
        StalkerGrip.register();
        StalkerAmbush.register();
        StalkerSightings.register();
        TYPE = Registry.register(Registries.STRUCTURE_TYPE, ID, () -> HauntedVillageStructure.CODEC);
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            for (ServerPlayerEntity player : world.getPlayers()) {
                Visit visit = VISITS.computeIfAbsent(player.getUuid(), u -> new Visit());
                if ((world.getTime() + player.getId()) % 10 == 0) look(world, player, visit);
                if (visit.inside && world.getTime() % 2 == 0) StalkerAmbush.watch(world, player, visit.near, visit.area, visit.ambush);
                if (visit.follows >= 0 && world.getTime() >= visit.follows) follows(player, visit);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> VISITS.remove(handler.player.getUuid())));
    }

    private static void look(ServerWorld world, ServerPlayerEntity player, Visit visit) {
        StructureStart start = nearest(world, player.getBlockPos(), visit.near == null ? TELL : FORGET);
        HauntedArea area = start == null ? null : HauntedArea.of(start);
        if (!Objects.equals(area, visit.area)) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeBoolean(area != null);
            if (area != null) {
                buf.writeInt(area.minY());
                buf.writeInt(area.maxY());
                buf.writeIntArray(area.edge());
            }
            if (ServerPlayNetworking.canSend(player, NEARBY)) ServerPlayNetworking.send(player, NEARBY, buf);
        }
        boolean was = visit.inside;
        visit.near = start;
        visit.area = area;
        boolean in = area != null && player.isAlive() && area.contains(player.getX(), player.getY(), player.getZ());
        if (in) {
            visit.inside = true;
            if (!player.isSpectator()) {
                StalkerAmbush.present(world, start.getPos());
                StalkerSpawns.tick(world, player, start, area);
            }
        } else if (area == null || area.outside(player.getX(), player.getZ()) > LEFT || area.height(player.getY()) < 0.5F) {
            visit.inside = false;
            if (was && player.isAlive() && carried(player) != null) visit.follows = world.getTime() + FOLLOWS_AFTER;
        }
    }

    // ------------------------------------------------------------------ "It follows."

    /** A Blood Totem from a Haunted Village that nothing has followed yet, among what they carry; or null. */
    private static ItemStack carried(ServerPlayerEntity player) {
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack s = player.getInventory().getStack(i);
            if (BloodTotem.haunted(s) && !BloodTotem.followed(s)) return s;
        }
        return null;
    }

    private static void follows(ServerPlayerEntity player, Visit visit) {
        visit.follows = -1;
        ItemStack totem = carried(player);
        if (totem == null || !player.isAlive()) return;
        for (ItemStack s = totem; s != null; s = carried(player)) BloodTotem.follow(s);
        player.sendMessage(Text.translatable("unbeta.follows").formatted(Formatting.RED), true);
    }

    // ------------------------------------------------------------------ finding one

    private static final Map<World, Structure> KNOWN = new WeakHashMap<>();

    private static Structure structure(ServerWorld world) {
        return KNOWN.computeIfAbsent(world, w -> w.getRegistryManager().get(RegistryKeys.STRUCTURE).get(ID));
    }

    /** The Haunted Village nearest to a place, no farther than this many blocks from its border; or null. */
    public static StructureStart nearest(ServerWorld world, BlockPos pos, int blocks) {
        if (world.getRegistryKey() != World.OVERWORLD) return null;
        Structure structure = structure(world);
        if (structure == null) return null;
        ChunkPos here = new ChunkPos(pos);
        int r = (blocks >> 4) + 1;
        LongSet starts = new LongOpenHashSet();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                WorldChunk chunk = world.getChunkManager().getWorldChunk(here.x + dx, here.z + dz);
                if (chunk != null) starts.addAll(chunk.getStructureReferences(structure));
            }
        }
        StructureStart best = null;
        double far = blocks;
        for (long s : starts) {
            Chunk chunk = world.getChunk(ChunkPos.getPackedX(s), ChunkPos.getPackedZ(s), ChunkStatus.STRUCTURE_STARTS);
            StructureStart start = chunk.getStructureStart(structure);
            if (start == null || !start.hasChildren()) continue;
            double d = HauntedArea.of(start).outside(pos.getX() + 0.5, pos.getZ() + 0.5);
            if (d <= far) {
                far = d;
                best = start;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ no other mobs

    /** The ways mobs come about by themselves (not by eggs, commands, breeding, buckets or being carried). */
    private static final Set<SpawnReason> BY_THEMSELVES = EnumSet.of(SpawnReason.NATURAL, SpawnReason.CHUNK_GENERATION, SpawnReason.SPAWNER,
            SpawnReason.STRUCTURE, SpawnReason.PATROL, SpawnReason.EVENT, SpawnReason.REINFORCEMENT, SpawnReason.JOCKEY, SpawnReason.TRIGGERED, SpawnReason.MOB_SUMMONED);

    /** What each new mob came from, until it is in the world. */
    public interface Origin {
        SpawnReason unbeta$reason();
    }

    private static boolean kept(Entity e) {
        return !(e instanceof MobEntity) || e instanceof StalkerEntity || e instanceof MimicAccess || !BY_THEMSELVES.contains(((Origin) e).unbeta$reason());
    }

    /** True for a mob about to spawn by itself in a Haunted Village: it doesn't. */
    public static boolean refuses(ServerWorld world, Entity e) {
        if (kept(e) || world.getRegistryKey() != World.OVERWORLD || !world.getServer().isOnThread()) return false;
        Structure structure = structure(world);
        if (structure == null) return false;
        WorldChunk chunk = world.getChunkManager().getWorldChunk(e.getBlockX() >> 4, e.getBlockZ() >> 4);
        if (chunk == null || chunk.getStructureReferences(structure).isEmpty()) return false;
        StructureStart start = nearest(world, e.getBlockPos(), 0);
        return start != null && HauntedArea.of(start).contains(e.getX(), e.getY(), e.getZ());
    }

    /** The same while the world is being made: the animals each new chunk starts with. */
    public static boolean refuses(net.minecraft.world.ChunkRegion region, Entity e) {
        if (kept(e) || region.toServerWorld().getRegistryKey() != World.OVERWORLD) return false;
        Structure structure = region.getRegistryManager().get(RegistryKeys.STRUCTURE).get(ID);
        return structure != null && !region.getChunk(e.getBlockX() >> 4, e.getBlockZ() >> 4).getStructureReferences(structure).isEmpty();
    }
}
