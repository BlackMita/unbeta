package net.unbeta.content.burnhold;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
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
 * that leaks lavafalls onto the ones below, down to the biggest lake on the cavern floor. Ruined rooms of stone brick
 * and blackstone fill the whole space between (BurnholdLayout), joined top to bottom by slanting, roofed walkways;
 * their chests are better the deeper they are. On a dry shore by the bottom lake is the End Gate room with the vault.
 * Bone Serpents swim in the lakes, and Unmasons walk the ruins (BurnholdLife).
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
        BurnholdLife.register();
        if (Boolean.getBoolean("unbeta.burnhold.many")) {   // testing: how do many of them come out?
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server -> {
                for (int i = 0; i < 200; i++) {
                    boolean b = i % 2 == 0;
                    long t0 = System.nanoTime();
                    String out = new BurnholdLayout(new BurnholdCavernPiece(0, 0, b ? 85 : 42, b ? -58 : -58, b ? 50 : 30 + i % 30, i), b, new Random(i * 77L)).toString();
                    net.unbeta.content.UnbetaContent.LOG.info("MANY {} {} ({} ms)", b ? "big" : "small", out, (System.nanoTime() - t0) / 1000000);
                }
                var cobble = new net.minecraft.item.ItemStack(net.minecraft.item.Items.COBBLESTONE);
                var black = new net.minecraft.item.ItemStack(net.minecraft.item.Items.BLACKSTONE);
                for (var r : server.getRecipeManager().values()) {
                    boolean c = r.getIngredients().stream().anyMatch(i -> i.test(cobble)), b = r.getIngredients().stream().anyMatch(i -> i.test(black));
                    if (c || b) net.unbeta.content.UnbetaContent.LOG.info("COBBLE {} {} {}", c, b, r.getId());
                }
                var bs = net.minecraft.block.Blocks.BLACKSTONE.getDefaultState();
                net.unbeta.content.UnbetaContent.LOG.info("WOOD PICK mines blackstone: {}", new net.minecraft.item.ItemStack(net.minecraft.item.Items.WOODEN_PICKAXE).isSuitableFor(bs));
                net.unbeta.content.UnbetaContent.LOG.info("MANY done");
            });
        }
    }

    private static StructurePieceType piece(String id, StructurePieceType.Simple type) {
        return Registry.register(Registries.STRUCTURE_PIECE, new Identifier("unbeta", id), type);
    }

    // ------------------------------------------------------------------ which strongholds

    private static final ThreadLocal<Boolean> AS = new ThreadLocal<>();

    /** Runs a test with every stronghold taken to be a burnhold (or not to be), on this thread (HoldPlan). */
    public static boolean as(boolean burnhold, java.util.function.BooleanSupplier test) {
        Boolean before = AS.get();
        AS.set(burnhold);
        try {
            return test.getAsBoolean();
        } finally {
            if (before == null) AS.remove();
            else AS.set(before);
        }
    }

    /** Whether the stronghold starting in this chunk is a burnhold: as the plan of all strongholds has it (HoldPlan). */
    public static boolean isBurnhold(long seed, ChunkPos start) {
        if (Boolean.getBoolean("unbeta.burnhold.all")) return true;   // testing
        Boolean as = AS.get();
        if (as != null) return as;
        var p = net.unbeta.content.cube.HoldPlan.at(seed, start);
        return p != null && p.kind() == net.unbeta.content.cube.CubeHolds.Kind.BURNHOLD;
    }

    /** Half-width: 100 blocks, or 50 on a small cube planet (Small or smaller), 40 on a tiny one. */
    static int size() {
        return size(Cube.layout());
    }

    private static int size(CubeLayout layout) {
        return layout == null || layout.radius > 256 ? 100 : layout.radius > 208 ? 50 : 40;
    }

    /** How far any part of one can reach from its middle, underground. */
    public static int span(CubeLayout layout) {
        return (int) Math.round(size(layout) * 0.85 * 1.17) + 11;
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

        if (net.unbeta.content.cube.HoldPlan.trying()) {
            // Only seeing whether it fits here: a box as big as it could get.
            int span = span(layout);
            return Optional.of(new Structure.StructurePosition(new BlockPos(cx, ground, cz), collector ->
                    collector.addPiece(new BurnholdCavernPiece(cx, cz, span - 3, bottom, top, 0L))));
        }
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

        // The islands, rooms and walkways: laid out again if the way down doesn't reach the End Gate room.
        BurnholdLayout layout2 = null;
        for (int tries = 0; tries < (R >= 100 ? 12 : 60); tries++) {
            BurnholdLayout l = new BurnholdLayout(cavern, R >= 100, new Random(rng.nextLong()));
            if (layout2 == null || l.better(layout2)) layout2 = l;
            if (l.complete) break;
        }
        BurnholdLayout plan = layout2;
        net.unbeta.content.UnbetaContent.LOG.debug("Burnhold at {}, {}: {}", cx, cz, plan);
        if (Boolean.getBoolean("unbeta.burnhold.all")) net.unbeta.content.UnbetaContent.LOG.info("Burnhold at {}, {}: {}", cx, cz, plan);
        BlockPos at = new BlockPos(cx, ground, cz);
        return Optional.of(new Structure.StructurePosition(at, collector -> {
            rock.forEach(collector::addPiece);           // hollow the cavern, raise the volcano...
            plan.islands.forEach(collector::addPiece);   // ...the islands and their lakes...
            collector.addPiece(plan.portal);              // ...the End Gate room...
            plan.rooms.forEach(collector::addPiece);     // ...the rooms...
            plan.walkways.forEach(collector::addPiece);  // ...and the walkways between them.
        }));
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
