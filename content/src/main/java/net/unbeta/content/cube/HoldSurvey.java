package net.unbeta.content.cube;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Test aid (-Dunbeta.holds.survey): how the strongholds of a flat world and of many planets come out, in the log. */
public final class HoldSurvey {

    private HoldSurvey() {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Unbeta Holds");

    public static void run(MinecraftServer server) {
        var world = server.getOverworld();
        long seed = world.getChunkManager().getStructurePlacementCalculator().getStructureSeed();
        if (Cube.layout() == null) {
            long t0 = System.currentTimeMillis();
            int n = 5, half = n * 96;
            List<HoldPlan.Place> all = new ArrayList<>();
            for (int x = -half; x < half; x++) {
                for (int z = -half; z < half; z++) {
                    HoldPlan.Place p = HoldPlan.at(seed, new ChunkPos(x, z));
                    if (p != null) all.add(p);
                }
            }
            double least = 1e9, sum = 0;
            int same = 0, far = 0;
            for (HoldPlan.Place p : all) {
                double d = 1e9;
                HoldPlan.Place near = null;
                for (HoldPlan.Place q : all) {
                    if (p == q) continue;
                    double e = Math.hypot(p.pos().x - q.pos().x, p.pos().z - q.pos().z);
                    if (e < d) {
                        d = e;
                        near = q;
                    }
                }
                least = Math.min(least, d);
                sum += d;
                if (d > 125) far++;
                if (near != null && near.kind() == p.kind()) same++;
            }
            LOG.info("SURVEY flat: {} of {} cells filled {}; nearest neighbour: least {} chunks, average {}, over 125 chunks (16 minutes): {}; nearest is the same kind: {}; {} ms",
                    all.size(), 4 * n * n, HoldPlan.count(all), Math.round(least * 10) / 10.0, Math.round(sum / all.size() * 10) / 10.0, far, same, System.currentTimeMillis() - t0);
        }
        real(server);
        if (Cube.layout() == null) towns(server);
        String sizes = System.getProperty("unbeta.holds.survey");
        if (sizes.equals("real")) sizes = "";
        for (String part : sizes.isEmpty() ? new String[0] : sizes.split(",")) {
            int chunks = Integer.parseInt(part.split("x")[0]), seeds = Integer.parseInt(part.split("x")[1]);
            CubePresets.Preset type = CubePresets.Preset.byIndex(part.split("x").length > 2 ? Integer.parseInt(part.split("x")[2]) : 0);
            CubePresets.preview(new CubeLayout(chunks), type);
            StringBuilder ground = new StringBuilder();
            Map<String, Integer> missing = new TreeMap<>(), without = new TreeMap<>();
            int stations = 0, bare = 0, twice = 0, most = 0, total = 0, villages = 0, fewest = 999;
            long t0 = System.currentTimeMillis();
            for (int s = 1; s <= seeds; s++) {
                PlanetSampler sampler = PlanetSampler.create(world.getChunkManager().getChunkGenerator(), world.getRegistryManager(), s * 7919L, chunks,
                        server.getStructureTemplateManager(), world);
                if (sampler == null) return;
                CubeLayout l = sampler.layout;
                if (type != CubePresets.Preset.NORMAL) ground.append(sampler.survey());
                var found = sampler.structures(() -> false, k -> k.equals(PlanetSampler.BURNHOLDS)
                        || k.equals(PlanetSampler.STATIONS) || List.of("strongholds", "darkholds", "haunted_villages", "skyholds", "iceholds", "villages").contains(k.getValue().getPath()));
                int[] on = new int[6];
                for (var f : found.values()) {
                    String name = f.key().getValue().getPath();
                    if (name.equals("train_stations")) {
                        stations += f.places().size();
                        continue;
                    }
                    if (name.equals("villages")) {
                        villages += f.places().size();
                        fewest = Math.min(fewest, f.places().size());
                        continue;
                    }
                    total += f.places().size();
                    java.util.BitSet faces = new java.util.BitSet();
                    twice += f.places().size() - (int) f.places().stream().map(p -> l.faceIndexAt(p.getCenterX())).distinct().count();
                    for (ChunkPos p : f.places()) {
                        faces.set(l.faceIndexAt(p.getCenterX()));
                        on[l.faceIndexAt(p.getCenterX())]++;
                    }
                    missing.merge(name, 6 - faces.cardinality(), Integer::sum);
                    without.merge(name, f.places().isEmpty() ? 1 : 0, Integer::sum);
                }
                for (int n : on) {
                    if (n == 0) bare++;
                    most = Math.max(most, n);
                }
            }
            LOG.info("SURVEY next: faces with none {}, most on a face {}, same kind again on a face {}; train stations {} a planet", bare, most, twice, stations / (double) seeds);
            CubePresets.preview(null, null);
            if (!ground.isEmpty()) LOG.info("SURVEY {} ground by face:{}", type.id, ground);
            LOG.info("SURVEY {} chunks, {} planets: {} holds a planet; faces lacking a kind (of {}) {}; planets lacking it altogether {}; villages {} a planet, fewest {}; {} ms a planet",
                    chunks, seeds, total / seeds, seeds * 6, missing, without, villages / (double) seeds, fewest, (System.currentTimeMillis() - t0) / seeds);
        }
        LOG.info("SURVEY done");
    }

    /** What the open world really builds, against the plan (and against what Customize Planet says of it). */
    private static void real(MinecraftServer server) {
        var world = server.getOverworld();
        long seed = world.getChunkManager().getStructurePlacementCalculator().getStructureSeed();
        CubeLayout l = Cube.layout();
        List<HoldPlan.Place> plan = new ArrayList<>();
        if (l == null) {
            for (int x = -300; x < 300; x++) for (int z = -300; z < 300; z++) {
                HoldPlan.Place p = HoldPlan.at(seed, new ChunkPos(x, z));
                if (p != null) plan.add(p);
            }
        } else {
            PlanetSampler sampler = PlanetSampler.create(world.getChunkManager().getChunkGenerator(), world.getRegistryManager(), seed, l.diameterChunks,
                    server.getStructureTemplateManager(), world);
            HoldPlan.clear();
            var found = sampler.structures(() -> false, k -> k.equals(PlanetSampler.BURNHOLDS) || List.of("strongholds", "darkholds", "haunted_villages", "skyholds", "iceholds").contains(k.getValue().getPath()));
            HoldPlan.clear();   // so the world works its own out afresh
            for (var f : found.values()) for (ChunkPos p : f.places()) {
                String n = f.key().getValue().getPath();
                plan.add(new HoldPlan.Place(CubeHolds.Kind.byId(n.substring(0, n.length() - 1)), p));
            }
        }
        long t0 = System.currentTimeMillis();
        int right = 0;
        StringBuilder wrong = new StringBuilder();
        for (HoldPlan.Place p : plan) {
            String got = "nothing";
            for (var e : world.getChunk(p.pos().x, p.pos().z, net.minecraft.world.chunk.ChunkStatus.STRUCTURE_STARTS).getStructureStarts().entrySet()) {
                if (!e.getValue().hasChildren()) continue;
                String id = String.valueOf(world.getRegistryManager().get(net.minecraft.registry.RegistryKeys.STRUCTURE).getId(e.getKey()));
                if (id.equals("minecraft:stronghold")) got = e.getValue().getChildren().stream()
                        .anyMatch(c -> c.getClass().getSimpleName().equals("BurnholdCavernPiece")) ? "burnhold" : "stronghold";
                else if (id.startsWith("unbeta:")) got = id.substring(7);
            }
            if (got.equals(p.kind().id)) right++;
            else wrong.append(" ").append(p.kind().id).append("@").append(p.pos()).append(" got ").append(got);
        }
        LOG.info("SURVEY real ({}): {} planned {}, {} really built; wrong:{}; {} ms", l == null ? "flat" : l.diameterChunks + " chunks, " + CubePresets.current().id, plan.size(),
                HoldPlan.count(plan), right, wrong, System.currentTimeMillis() - t0);
    }

    /** Flat world: villages against stations (surface and deep), over the same patch of land. */
    private static void towns(MinecraftServer server) {
        var world = server.getOverworld();
        var calc = world.getChunkManager().getStructurePlacementCalculator();
        long seed = calc.getStructureSeed();
        int cells = Integer.getInteger("unbeta.holds.towns", 8), half = cells * net.unbeta.content.rails.RailNetwork.CELL_SIZE;
        CubeHolds.Tester tester = CubeHolds.testerFor(world.getRegistryManager(), world.getChunkManager().getChunkGenerator(), calc,
                world.getStructureTemplateManager(), world);
        int villages = 0;
        for (var entry : calc.getStructureSets()) {
            if (CubeHolds.kindOf(entry.value()) != CubeHolds.Kind.VILLAGE
                    || !(entry.value().placement() instanceof net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement spread)) continue;
            int sp = spread.getSpacing();
            for (int cx = Math.floorDiv(-half >> 4, sp); cx <= Math.floorDiv(half >> 4, sp); cx++) {
                for (int cz = Math.floorDiv(-half >> 4, sp); cz <= Math.floorDiv(half >> 4, sp); cz++) {
                    ChunkPos p = spread.getStartChunk(seed, cx * sp, cz * sp);
                    if (Math.abs(p.getCenterX()) < half && Math.abs(p.getCenterZ()) < half && !HoldPlan.nearHaunted(seed, p) && tester.builds(CubeHolds.Kind.VILLAGE, p)) villages++;
                }
            }
        }
        int top = 0, deep = 0;
        for (var rails : net.unbeta.content.rails.RailSegmentFeature.nets(world, world, 0)) {
            for (int cx = -cells; cx < cells; cx++) for (int cz = -cells; cz < cells; cz++) {
                var n = net.unbeta.content.rails.RailPlan.node(rails, cx, cz);
                if (n != null && n.station) {
                    if (rails.deep) deep++;
                    else top++;
                }
            }
        }
        LOG.info("SURVEY towns (flat, {} blocks square): villages {}, stations {} on the surface + {} underground", half * 2, villages, top, deep);
    }
}
