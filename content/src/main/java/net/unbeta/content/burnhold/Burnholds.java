package net.unbeta.content.burnhold;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StrongholdGenerator;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.structure.Structure;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * The Burnhold: Unbeta's volcano stronghold. About half of all strongholds are burnholds instead of the stone kind.
 *
 * A volcano (one big cone, or a cluster of small ones) stands over a huge cavern reaching down near the bedrock. Its
 * crater's lava pours through a hole onto an island hanging under it; lower down, more islands each hold a lava lake
 * that leaks lavafalls onto the ones below, down to the biggest lake on the cavern floor. Little stone-brick buildings
 * stand on the islands and hang under them, joined by bridges; their chests are better the deeper they are. On a dry
 * shore by the bottom lake is the End Gate room with the vault. Bone Serpents swim in the bottom lake.
 *
 * It is still a stronghold (the same structure), so Unmasons lead to it, eyes find it, and the Unmasons repair it.
 */
public final class Burnholds {

    private Burnholds() {}

    public static StructurePieceType CAVERN, VOLCANO, ISLAND, BUILDING, BRIDGE;

    public static void register() {
        CAVERN = piece("burnhold_cavern", BurnholdCavernPiece::new);
        VOLCANO = piece("burnhold_volcano", BurnholdVolcanoPiece::new);
        ISLAND = piece("burnhold_island", BurnholdIslandPiece::new);
        BUILDING = piece("burnhold_building", BurnholdBuildingPiece::new);
        BRIDGE = piece("burnhold_bridge", BurnholdBridgePiece::new);
        Heat.register();
    }

    private static StructurePieceType piece(String id, StructurePieceType.Simple type) {
        return Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", id), type);
    }

    // ------------------------------------------------------------------ which strongholds

    /** Whether the stronghold starting in this chunk is a burnhold: a fixed coin toss for each one. */
    public static boolean isBurnhold(long seed, ChunkPos start) {
        if (Boolean.getBoolean("unbeta.burnhold.all")) return true;   // testing
        long h = seed ^ (start.toLong() * 0x9E3779B97F4A7C15L) ^ 0xB0B1L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        return (h & 1L) == 0;
    }

    /** Half-width: 100 blocks, or 50 on a small cube planet (Small or smaller). */
    static int size() {
        CubeLayout layout = Cube.layout();
        return layout != null && layout.radius <= 256 ? 50 : 100;
    }

    // ------------------------------------------------------------------ laying one out

    /** The burnhold for a stronghold position (StrongholdStructureMixin). */
    public static Optional<Structure.StructurePosition> position(Structure.Context context) {
        ChunkPos chunk = context.chunkPos();
        int cx = chunk.getStartX() + 8, cz = chunk.getStartZ() + 8;
        int R = size();
        long seed = context.seed() ^ (chunk.toLong() * 0x2545F4914F6CDD1DL);
        Random rng = new Random(seed);

        // The ground: its lowest point sets the cavern's ceiling; its highest, the volcano's foot.
        int ground = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int[] o : new int[][] {{0, 0}, {R / 3, 0}, {-R / 3, 0}, {0, R / 3}, {0, -R / 3}}) {
            int h = context.chunkGenerator().getHeightInGround(cx + o[0], cz + o[1], Heightmap.Type.WORLD_SURFACE_WG,
                    context.world(), context.noiseConfig());
            ground = Math.min(ground, h);
            high = Math.max(high, h);
        }
        CubeLayout layout = Cube.layout();
        int floorLimit = layout != null ? CubeLayout.SURFACE_Y - layout.coreDepth + 6 : context.world().getBottomY() + 6;
        int bottom = floorLimit;
        int top = Math.max(bottom + 40, ground - 14);
        int cavernR = (int) Math.round(R * 0.85);

        List<StructurePiece> rock = new ArrayList<>();
        BurnholdCavernPiece cavern = new BurnholdCavernPiece(cx, cz, cavernR, bottom, top, rng.nextLong());
        rock.add(cavern);

        // The volcano: one big cone, or a cluster of small ones around the one with the way down.
        int holeR = R >= 100 ? 3 : 2;
        if (rng.nextFloat() < 0.6F) {
            rock.add(new BurnholdVolcanoPiece(cx, cz, high, (int) (R * 0.42), (R >= 100 ? 38 : 22) + rng.nextInt(10), holeR, top, rng.nextLong()));
        } else {
            rock.add(new BurnholdVolcanoPiece(cx, cz, high, (int) (R * 0.3), (R >= 100 ? 28 : 17) + rng.nextInt(6), holeR, top, rng.nextLong()));
            int n = 2 + rng.nextInt(2);
            double a0 = rng.nextDouble() * Math.PI * 2;
            for (int i = 0; i < n; i++) {
                double a = a0 + i * Math.PI * 2 / n + (rng.nextDouble() - 0.5) * 0.8;
                double d = R * (0.3 + rng.nextDouble() * 0.15);
                int br = (int) (R * (0.17 + rng.nextDouble() * 0.08));
                rock.add(new BurnholdVolcanoPiece(cx + (int) (Math.cos(a) * d), cz + (int) (Math.sin(a) * d), high, br,
                        (R >= 100 ? 16 : 10) + rng.nextInt(8), 0, 0, rng.nextLong()));
            }
        }

        // The islands: first the cover under the volcano's hole, then layer upon layer below it.
        List<BurnholdIslandPiece> islands = new ArrayList<>();
        int coverR = R >= 100 ? 28 : 15;
        islands.add(island(cx, cz, top - 10, coverR, 6, rng, true));
        int lake = cavern.lakeLevel();
        int wanted = R >= 100 ? 11 : 5;
        for (int tries = 0; tries < 400 && islands.size() <= wanted; tries++) {
            int y = lake + 10 + rng.nextInt(Math.max(1, top - 18 - (lake + 10)));
            int r = R >= 100 ? 15 + rng.nextInt(12) : 9 + rng.nextInt(5);
            double room = cavern.radiusAt(y) * 0.86 - r;
            if (room < 4) continue;
            double a = rng.nextDouble() * Math.PI * 2, d = Math.sqrt(rng.nextDouble()) * room;
            int ix = cx + (int) Math.round(Math.cos(a) * d), iz = cz + (int) Math.round(Math.sin(a) * d);
            if (crowded(islands, ix, y, iz, r)) continue;
            islands.add(island(ix, iz, y, r, 4 + rng.nextInt(4), rng, false));
        }

        // The shore: a dry stone platform by the bottom lake, for the End Gate room.
        int shoreR = R >= 100 ? 15 : 12;
        double sa = rng.nextDouble() * Math.PI * 2, sd = cavern.radiusAt(lake + 2) * 0.5;
        int sx = cx + (int) Math.round(Math.cos(sa) * sd), sz = cz + (int) Math.round(Math.sin(sa) * sd);
        int shoreGround = lake + 2;
        BurnholdIslandPiece shore = new BurnholdIslandPiece(sx, sz, shoreGround, shoreR, shoreGround - bottom + 2, 0, 0, 0, 0,
                new int[0], rng.nextLong());

        // The End Gate room on the shore (the vault goes on its old gate platform).
        StrongholdGenerator.PortalRoom portal = new StrongholdGenerator.PortalRoom(0,
                new BlockBox(sx - 5, shoreGround, sz - 8, sx + 5, shoreGround + 7, sz + 7), Direction.NORTH);
        BlockPos portalDoor = new BlockPos(sx, shoreGround, sz + 8);

        // Buildings on and under the islands.
        List<BurnholdBuildingPiece> buildings = new ArrayList<>();
        for (int i = 1; i < islands.size(); i++) {
            BurnholdIslandPiece is = islands.get(i);
            int count = 1 + is.radius / 10 + rng.nextInt(2);
            for (int k = 0; k < count; k++) {
                BurnholdBuildingPiece b = standing(is, rng, lake, top, buildings);
                if (b != null) buildings.add(b);
            }
            if (rng.nextFloat() < 0.45F) {
                BurnholdBuildingPiece b = hanging(is, rng, lake, top);
                if (b != null && !overlapsAny(b, buildings)) buildings.add(b);
            }
        }
        // Doors toward the nearest neighbour, then bridges between neighbours.
        List<BurnholdBuildingPiece> faced = new ArrayList<>();
        for (BurnholdBuildingPiece b : buildings) faced.add(faceToward(b, buildings, portalDoor));
        List<StructurePiece> bridges = new ArrayList<>();
        java.util.Set<Long> joined = new java.util.HashSet<>();
        for (int i = 0; i < faced.size(); i++) {
            BurnholdBuildingPiece a = faced.get(i);
            BurnholdBuildingPiece best = null;
            double bestD = Double.MAX_VALUE;
            for (int j = 0; j < faced.size(); j++) {
                if (j == i) continue;
                BurnholdBuildingPiece b = faced.get(j);
                double d = a.doorstep().getSquaredDistance(b.doorstep());
                int dy = Math.abs(a.doorstep().getY() - b.doorstep().getY());
                double flat = Math.hypot(a.doorstep().getX() - b.doorstep().getX(), a.doorstep().getZ() - b.doorstep().getZ());
                if (dy > flat * 0.5 || d > 48 * 48 || d < 16) continue;   // never too steep to walk
                if (d < bestD) {
                    bestD = d;
                    best = b;
                }
            }
            if (best == null) continue;
            long key = Math.min(i, faced.indexOf(best)) * 1000L + Math.max(i, faced.indexOf(best));
            if (joined.add(key)) bridges.add(new BurnholdBridgePiece(a.doorstep(), best.doorstep(), rng.nextLong()));
        }
        // And one from the End Gate room to its nearest building.
        BurnholdBuildingPiece nearest = null;
        double nd = Double.MAX_VALUE;
        for (BurnholdBuildingPiece b : faced) {
            double d = b.doorstep().getSquaredDistance(portalDoor);
            double flat = Math.hypot(b.doorstep().getX() - portalDoor.getX(), b.doorstep().getZ() - portalDoor.getZ());
            if (d < nd && Math.abs(b.doorstep().getY() - portalDoor.getY()) <= flat * 0.5) {
                nd = d;
                nearest = b;
            }
        }
        if (nearest != null) bridges.add(new BurnholdBridgePiece(portalDoor, nearest.doorstep(), rng.nextLong()));

        BlockPos at = new BlockPos(cx, ground, cz);
        List<BurnholdIslandPiece> allIslands = new ArrayList<>(islands);
        allIslands.add(shore);
        return Optional.of(new Structure.StructurePosition(at, collector -> {
            rock.forEach(collector::addPiece);          // hollow the cavern, raise the volcano...
            allIslands.forEach(collector::addPiece);   // ...the islands and their lakes...
            collector.addPiece(portal);                 // ...the End Gate room...
            faced.forEach(collector::addPiece);         // ...the buildings...
            bridges.forEach(collector::addPiece);       // ...and the bridges between them.
        }));
    }

    private static BurnholdIslandPiece island(int x, int z, int ground, int r, int depth, Random rng, boolean cover) {
        double la = rng.nextDouble() * Math.PI * 2;
        double off = cover ? 0 : r * 0.15;
        double lx = x + Math.cos(la) * off, lz = z + Math.sin(la) * off;
        double lr = r * (cover ? 0.78 : 0.7);
        int holes = 1 + rng.nextInt(3);
        int[] hs = new int[holes * 2];
        for (int i = 0; i < holes; i++) {
            double a = rng.nextDouble() * Math.PI * 2, d = rng.nextDouble() * lr * 0.5;
            hs[i * 2] = (int) Math.round(lx + Math.cos(a) * d);
            hs[i * 2 + 1] = (int) Math.round(lz + Math.sin(a) * d);
        }
        return new BurnholdIslandPiece(x, z, ground, r, Math.max(depth, 5), lx, lz, lr, 2 + rng.nextInt(2), hs, rng.nextLong());
    }

    private static boolean crowded(List<BurnholdIslandPiece> islands, int x, int y, int z, int r) {
        for (BurnholdIslandPiece o : islands) {
            double dx = o.cx - x, dz = o.cz - z;
            double gap = o.radius + r + 6;
            if (Math.abs(o.ground - y) < 16 && dx * dx + dz * dz < gap * gap) return true;
            if (dx * dx + dz * dz < (o.radius + r) * (o.radius + r) * 0.6 && Math.abs(o.ground - y) < 24) return true;
        }
        return false;
    }

    private static int tier(int floor, int lake, int top) {
        double t = (floor - lake) / (double) Math.max(1, top - lake);
        return t < 0.33 ? 2 : t < 0.66 ? 1 : 0;
    }

    private static @Nullable BurnholdBuildingPiece standing(BurnholdIslandPiece is, Random rng, int lake, int top, List<BurnholdBuildingPiece> others) {
        for (int t = 0; t < 30; t++) {
            int w = 5 + rng.nextInt(3), l = 5 + rng.nextInt(3), h = 4 + rng.nextInt(2);
            int x0 = is.cx - is.radius + rng.nextInt(Math.max(1, is.radius * 2 - w));
            int z0 = is.cz - is.radius + rng.nextInt(Math.max(1, is.radius * 2 - l));
            // On dry ground if it can be, otherwise right in the lava lake, on footings.
            if (t < 12 ? !is.dry(x0, z0, x0 + w - 1, z0 + l - 1) : !is.holds(x0, z0, x0 + w - 1, z0 + l - 1)) continue;
            BurnholdBuildingPiece b = new BurnholdBuildingPiece(x0, z0, is.ground, w, l, h, false, Direction.NORTH,
                    rng.nextFloat() < 0.4F, tier(is.ground, lake, top), 0, rng.nextLong());
            if (overlapsAny(b, others)) continue;
            return b;
        }
        return null;
    }

    private static @Nullable BurnholdBuildingPiece hanging(BurnholdIslandPiece is, Random rng, int lake, int top) {
        int w = 5 + rng.nextInt(2), l = 5 + rng.nextInt(2), h = 4;
        // Clear of the lavafalls.
        int x0 = 0, z0 = 0;
        boolean clear = false;
        for (int t = 0; t < 20 && !clear; t++) {
            int reach = Math.max(1, is.radius / 2);
            x0 = is.cx - w / 2 + rng.nextInt(reach * 2 + 1) - reach;
            z0 = is.cz - l / 2 + rng.nextInt(reach * 2 + 1) - reach;
            clear = true;
            for (int x = x0 - 3; x < x0 + w + 3 && clear; x++) for (int z = z0 - 3; z < z0 + l + 3 && clear; z++) clear = !is.hole(x, z);
        }
        if (!clear) return null;
        int under = Integer.MAX_VALUE;
        for (int x = x0; x < x0 + w; x++) for (int z = z0; z < z0 + l; z++) if (is.on(x, z)) under = Math.min(under, is.bottomAt(x, z));
        if (under == Integer.MAX_VALUE) return null;
        if (!is.on(x0 + w / 2, z0 + l / 2)) return null;
        int hangTop = is.bottomAt(x0 + w / 2, z0 + l / 2) - 1;
        int floor = under - 3 - h;
        if (floor <= lake + 3) return null;
        return new BurnholdBuildingPiece(x0, z0, floor, w, l, h, true, Direction.NORTH, rng.nextFloat() < 0.4F,
                tier(floor, lake, top), hangTop, rng.nextLong());
    }

    private static boolean overlapsAny(BurnholdBuildingPiece b, List<BurnholdBuildingPiece> others) {
        BlockBox box = b.getBoundingBox().expand(2);
        for (BurnholdBuildingPiece o : others) if (box.intersects(o.getBoundingBox())) return true;
        return false;
    }

    /** The same building, its door turned toward its nearest neighbour (or the End Gate room). */
    private static BurnholdBuildingPiece faceToward(BurnholdBuildingPiece b, List<BurnholdBuildingPiece> all, BlockPos portalDoor) {
        BlockPos c = b.getBoundingBox().getCenter();
        BlockPos target = portalDoor;
        double best = c.getSquaredDistance(portalDoor);
        for (BurnholdBuildingPiece o : all) {
            if (o == b) continue;
            BlockPos oc = o.getBoundingBox().getCenter();
            double d = c.getSquaredDistance(oc);
            if (d < best) {
                best = d;
                target = oc;
            }
        }
        int dx = target.getX() - c.getX(), dz = target.getZ() - c.getZ();
        Direction door = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
        return new BurnholdBuildingPiece(b.x0, b.z0, b.floor, b.width, b.length, b.height, b.hanging, door, b.chest, b.tier,
                b.getBoundingBox().getMaxY(), b.seed);
    }

    // ------------------------------------------------------------------ finding one

    /** The cavern of the burnhold this position is in (below its ceiling), or null. */
    public static @Nullable BurnholdCavernPiece cavernAt(ServerWorld world, BlockPos pos) {
        StructureStart start = net.unbeta.content.stronghold.StrongholdSpace.startAt(world, pos);
        if (start == null) return null;
        for (StructurePiece p : start.getChildren()) {
            if (p instanceof BurnholdCavernPiece c) return c.contains(pos) ? c : null;
        }
        return null;
    }

    /** All the chests of a burnhold (for its vault's key), in layout order. */
    public static List<BlockPos> chests(StructureStart start) {
        List<BlockPos> out = new ArrayList<>();
        for (StructurePiece p : start.getChildren()) if (p instanceof BurnholdBuildingPiece b) out.addAll(b.chests());
        return out;
    }
}
