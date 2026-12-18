package net.unbeta.content.rails;

import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.RailShape;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * A test aid: with -Dunbeta.rails.check=BLOCKS, when the server has started it builds every rail line within that
 * many blocks of the middle of the world (of each face, on a cube planet) and walks each one, rail by rail,
 * checking the world against the plan: every rail there and of the right shape, on something solid, with room for
 * a cart and rider over it; never a step of more than 1, a slope on a curve, or a one-block pit. It also says how
 * well the plan guessed the ground. Does nothing without the property.
 */
public final class RailCheck {

    private RailCheck() {}

    private static final Logger LOG = LoggerFactory.getLogger("Unbeta Rails");

    public static void register() {
        if (Boolean.getBoolean("unbeta.rails.trace")) {
            // Logs every minecart tagged "trace", each tick: where it is and how fast.
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_WORLD_TICK.register(world -> {
                for (net.minecraft.entity.Entity e : world.iterateEntities()) {
                    if (e instanceof net.minecraft.entity.vehicle.AbstractMinecartEntity && e.getCommandTags().contains("trace")) {
                        LOG.info(String.format("CART t%d %.2f %.2f %.2f v %.3f %.3f %.3f", world.getTime(), e.getX(), e.getY(), e.getZ(),
                                e.getVelocity().x, e.getVelocity().y, e.getVelocity().z));
                        if (e.getVelocity().horizontalLength() < 0.001) {
                            StringBuilder sb = new StringBuilder();
                            BlockPos at = e.getBlockPos();
                            for (int dy = 2; dy >= -1; dy--) {
                                for (int dx = -2; dx <= 2; dx++) sb.append(Registries.BLOCK.getId(world.getBlockState(at.add(dx, dy, 0)).getBlock()).getPath()).append(' ');
                                sb.append("| ");
                            }
                            StringBuilder near = new StringBuilder();
                            for (net.minecraft.entity.Entity o : world.getOtherEntities(e, e.getBoundingBox().expand(2.0))) near.append(o.getType().getUntranslatedName()).append(String.format("@%.1f,%.1f,%.1f ", o.getX(), o.getY(), o.getZ()));
                            LOG.info("CART   stopped: blocks x-2..x+2 from y+2 down: {} near: {}", sb, near);
                        }
                    }
                }
            });
        }
        Integer reach = Integer.getInteger("unbeta.rails.check");
        if (reach == null) return;
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server -> run(server, reach));
    }

    private static final class Tally {
        int lines, rails, missing, wrong, unsupported, blocked, leaves, steep, stations, nodes, badNodes, chunks;
        long groundOff, groundSeen;
        int[] kinds = new int[3];
        int highest;
        List<String> notes = new ArrayList<>();

        void note(String s) {
            if (this.notes.size() < 40) this.notes.add(s);
        }
    }

    private static void run(MinecraftServer server, int reach) {
        ServerWorld world = server.getOverworld();
        CubeLayout layout = Cube.of(world);
        Tally t = new Tally();
        long start = System.currentTimeMillis();
        int faces = layout == null ? 1 : CubeLayout.FACES.length;
        int only = Integer.getInteger("unbeta.rails.check.face", -1);
        for (int face = 0; face < faces; face++) {
            if (only >= 0 && face != only) continue;
            RailPlan.Net[] nets = RailSegmentFeature.nets(world, world, face);
            for (RailPlan.Net net : nets) {
                int span = layout == null ? reach : Math.min(reach, layout.radius);
                int c0 = RailNetwork.cellOf(-span) - 1, c1 = RailNetwork.cellOf(span) + 1;
                for (int cx = c0; cx <= c1; cx++) {
                    for (int cz = c0; cz <= c1; cz++) {
                        if (!net.exists(cx, cz)) continue;
                        int x = net.nodeX(cx, cz) - net.off, z = net.nodeZ(cx, cz);
                        if (Math.abs(x) > span || Math.abs(z) > span) continue;
                        RailPlan.Node node = RailPlan.node(net, cx, cz);
                        if (node != null) node(world, net, node, t);
                        for (int e = 0; e < 2; e++) {
                            RailPlan.Line line = RailPlan.line(net, cx, cz, e == 0);
                            if (line != null) line(world, net, line, t, "cell " + cx + "," + cz + (e == 0 ? " east" : " south"));
                        }
                    }
                }
                if (layout != null && !net.deep) {
                    RailPlan.Node centre = RailPlan.centre(net);
                    if (centre != null) node(world, net, centre, t);
                    for (int side = 0; side < 4; side++) {
                        for (RailPlan.Gate gate : RailPlan.gates(net, side)) {
                            RailPlan.Line line = RailPlan.line(net, gate);
                            if (line != null) line(world, net, line, t, "face " + face + " side " + side + " gate " + gate.k);
                            else t.note("face " + face + " side " + side + " gate " + gate.k + " shut");
                        }
                    }
                }
            }
        }
        LOG.info("RAILCHECK lines {} (low {}, rolling {}, high {}) rails {} nodes {} stations {} in {} s",
                t.lines, t.kinds[0], t.kinds[1], t.kinds[2], t.rails, t.nodes, t.stations, (System.currentTimeMillis() - start) / 1000);
        LOG.info("RAILCHECK missing {} wrong shape {} unsupported {} blocked {} (under leaves {}) steep or bad plan {} bad junctions {} highest trestle {}",
                t.missing, t.wrong, t.unsupported, t.blocked, t.leaves, t.steep, t.badNodes, t.highest);
        LOG.info("RAILCHECK the plan's ground was off by {} blocks on average over {} places",
                t.groundSeen == 0 ? 0 : String.format("%.2f", t.groundOff / (double) t.groundSeen), t.groundSeen);
        for (String s : t.notes) LOG.info("RAILCHECK   {}", s);
        LOG.info("RAILCHECK done");
    }

    private static void node(ServerWorld world, RailPlan.Net net, RailPlan.Node node, Tally t) {
        if (node.count() == 0) return;
        t.nodes++;
        if (node.station) {
            t.stations++;
            t.note("station " + RailStation.name(node) + " " + RailStation.kind(node) + " at " + node.x + " " + node.y + " " + node.z + (node.alongX ? " east-west" : " north-south"));
        }
        BlockState state = world.getBlockState(new BlockPos(node.x, node.y, node.z));
        if (!(state.getBlock() instanceof AbstractRailBlock)) {
            t.badNodes++;
            t.note("no rail at the junction " + node.x + " " + node.y + " " + node.z + (net.deep ? " (deep)" : "") + ": " + state.getBlock());
        }
    }

    private static void line(ServerWorld world, RailPlan.Net net, RailPlan.Line line, Tally t, String name) {
        t.lines++;
        if (!line.deep) t.kinds[line.kind]++;
        BlockPos.Mutable m = new BlockPos.Mutable();
        int bad = 0;
        for (int i = 1; i < line.n; i++) {
            int step = Math.abs(line.ys[i] - line.ys[i - 1]);
            if (step > 1) {
                t.steep++;
                t.note(name + ": a step of " + step + " at " + line.xs[i] + " " + line.ys[i] + " " + line.zs[i]);
            }
            if (i < line.n - 1) {
                if (line.corner[i] && (line.ys[i - 1] != line.ys[i] || line.ys[i + 1] != line.ys[i])) {
                    t.steep++;
                    t.note(name + ": a slope at the curve " + line.xs[i] + " " + line.ys[i] + " " + line.zs[i]);
                }
                if (line.ys[i - 1] == line.ys[i] + 1 && line.ys[i + 1] == line.ys[i] + 1) {
                    t.steep++;
                    t.note(name + ": a one-block pit at " + line.xs[i] + " " + line.ys[i] + " " + line.zs[i]);
                }
            }
        }
        int last = line.toGate ? line.n - 1 : line.n - 2;
        // -Dunbeta.rails.at=X,Z: lists the plan and the world for 8 places either side of that spot.
        String at = System.getProperty("unbeta.rails.at");
        if (at != null) {
            int ax = Integer.parseInt(at.split(",")[0].trim()), az = Integer.parseInt(at.split(",")[1].trim());
            for (int i = 1; i <= last; i++) {
                if (Math.abs(line.xs[i] - ax) + Math.abs(line.zs[i] - az) > 8) continue;
                int x = line.xs[i], y = line.ys[i], z = line.zs[i];
                LOG.info("RAILCHECK   at {} [{}] {} {} {} ground {} plan {}{}{}{} | under {} | rail {} | over {} {}", name, i, x, y, z,
                        line.deep ? 0 : line.ground[i], RailSegmentFeature.shapeAt(line, i), line.powered[i] ? " powered" : "",
                        line.gap[i] ? " gap" : "", line.corner[i] ? " curve" : "",
                        world.getBlockState(m.set(x, y - 1, z)), world.getBlockState(m.set(x, y, z)),
                        world.getBlockState(m.set(x, y + 1, z)).getBlock().getName().getString(),
                        world.getBlockState(m.set(x, y + 2, z)).getBlock().getName().getString());
                StringBuilder sb = new StringBuilder();
                for (int oy = 3; oy >= -1; oy--) {
                    for (int oz = -2; oz <= 2; oz++) {
                        BlockState b = world.getBlockState(m.set(x, y + oy, z + oz));
                        String nm = Registries.BLOCK.getId(b.getBlock()).getPath();
                        sb.append(b.isAir() ? "." : nm.substring(0, Math.min(4, nm.length()))).append(' ');
                    }
                    sb.append("| ");
                }
                LOG.info("RAILCHECK      across (z-2..z+2, from y+3 down): {}", sb);
            }
        }
        for (int i = 1; i <= last; i++) {
            int x = line.xs[i], y = line.ys[i], z = line.zs[i];
            if (!line.deep) t.highest = Math.max(t.highest, line.above(i));
            RailShape want = RailSegmentFeature.shapeAt(line, i);
            BlockState state = world.getBlockState(m.set(x, y, z));
            String problem = null;
            if (want == null) {
                continue;
            } else if (!(state.getBlock() instanceof AbstractRailBlock rail)) {
                t.missing++;
                problem = "no rail (" + state.getBlock().getName().getString() + " on " + world.getBlockState(m.set(x, y - 1, z)).getBlock().getName().getString()
                        + (line.powered[i] ? ", powered" : "") + (line.corner[i] ? ", curve" : "") + ")";
            } else if (state.get(rail.getShapeProperty()) != want) {
                t.wrong++;
                problem = "shape " + state.get(rail.getShapeProperty()) + ", not " + want;
            } else {
                t.rails++;
                if (!AbstractRailBlock.hasTopRim(world, m.set(x, y - 1, z))) {
                    t.unsupported++;
                    problem = "nothing solid under the rail (" + world.getBlockState(m).getBlock().getName().getString() + ")";
                } else {
                    for (int oy = 1; oy <= 2; oy++) {
                        m.set(x, y + oy, z);
                        BlockState over = world.getBlockState(m);
                        if (over.isIn(BlockTags.LEAVES)) {
                            // Minecarts roll through leaves (LeavesCartMixin): a tree of a chunk made later.
                            t.leaves++;
                        } else if (!over.getCollisionShape(world, m).isEmpty()) {
                            t.blocked++;
                            problem = "blocked over the rail by " + over.getBlock().getName().getString();
                        }
                    }
                }
            }
            if (problem != null && bad++ < 3) t.note(name + " (" + (line.deep ? "deep" : new String[] {"low", "rolling", "high"}[line.kind]) + ") at " + x + " " + y + " " + z + " [" + i + "/" + line.n + "]: " + problem);
            // How well the plan knew the ground: a few blocks to the side, where nothing was built.
            if (!line.deep && i % 16 == 8 && !line.corner[i]) {
                boolean alongX = line.xs[i + 1 < line.n ? i + 1 : i - 1] != x;
                int sx = alongX ? x : x + 6, sz = alongX ? z + 6 : z;
                int real = world.getChunk(sx >> 4, sz >> 4).sampleHeightmap(Heightmap.Type.OCEAN_FLOOR_WG, sx & 15, sz & 15) + 1;
                while (real > world.getBottomY() + 2) {
                    BlockState top = world.getBlockState(m.set(sx, real - 1, sz));
                    if (top.isSolidBlock(world, m) && !top.isIn(BlockTags.LOGS)) break;
                    real--;
                }
                t.groundOff += Math.abs(real - net.heights.ground(sx, sz));
                t.groundSeen++;
            }
        }
    }
}
