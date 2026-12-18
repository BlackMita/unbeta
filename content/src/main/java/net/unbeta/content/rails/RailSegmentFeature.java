package net.unbeta.content.rails;

import com.mojang.serialization.Codec;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.PoweredRailBlock;
import net.minecraft.block.RailBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.block.enums.RailShape;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;

/**
 * Builds this chunk's share of the rail network, from the plan (RailPlan): the stations and junctions near it, and
 * the stretch of every line that passes through. Only blocks of this chunk are written (RailPen), and what is
 * written depends on the plan and on this chunk's own blocks alone, so neighbouring chunks always agree.
 *
 * <p>A line is a rail on the ground where the plan runs along it; a cutting or a tunnel (3 blocks of headroom, 4 on
 * a slope) where the ground is higher; a wooden trestle where it is lower: a plank deck with a fence each side,
 * and from 3 blocks up, posts down to the ground every 6 blocks. Powered rails (on a redstone block) carry carts
 * up every slope and along the level.
 */
public class RailSegmentFeature extends Feature<DefaultFeatureConfig> {

    private static final int HEADROOM = 3;
    /** Out of 100 places in a tunnel, how many have a torch. */
    private static final int TORCH_CHANCE = 4;
    /** Blocks between the posts of a trestle, and how tall it must be to have them. */
    private static final int POST_SPACING = 6, POST_FROM = 3;

    public RailSegmentFeature(Codec<DefaultFeatureConfig> codec) {
        super(codec);
    }

    /** The networks a chunk belongs to (surface, then deep): of the flat world, or of the cube face it is on. */
    public static RailPlan.Net[] nets(ServerWorld server, net.minecraft.world.HeightLimitView view, int minX, int minZ) {
        CubeLayout layout = Cube.of(server);
        if (layout != null && !layout.inRegion(minX + 8, minZ + 8)) return new RailPlan.Net[0];
        return nets(server, view, layout == null ? 0 : layout.faceIndexAt(minX + 8));
    }

    /** The networks (surface, then deep) of a flat world, or of one face of a cube planet. */
    public static RailPlan.Net[] nets(ServerWorld server, net.minecraft.world.HeightLimitView view, int face) {
        ChunkGenerator generator = server.getChunkManager().getChunkGenerator();
        NoiseConfig noise = server.getChunkManager().getNoiseConfig();
        RailPlan.Heights heights = (x, z) -> generator.getHeight(x, z, Heightmap.Type.OCEAN_FLOOR_WG, view, noise);
        CubeLayout layout = Cube.of(server);
        long seed = server.getSeed();
        return new RailPlan.Net[] {new RailPlan.Net(seed, false, layout, face, heights), new RailPlan.Net(seed, true, layout, face, heights)};
    }

    @Override
    public boolean generate(FeatureContext<DefaultFeatureConfig> context) {
        StructureWorldAccess world = context.getWorld();
        BlockPos origin = context.getOrigin();
        int minX = (origin.getX() >> 4) << 4;
        int minZ = (origin.getZ() >> 4) << 4;
        RailPen pen = new RailPen(world, minX, minZ);
        for (RailPlan.Net net : nets(world.toServerWorld(), world, minX, minZ)) this.draw(pen, net);
        return true;
    }

    private void draw(RailPen pen, RailPlan.Net net) {
        int ccx = RailNetwork.cellOf(pen.minX + 8 - net.off);
        int ccz = RailNetwork.cellOf(pen.minZ + 8);
        java.util.List<RailPlan.Node> nodes = new java.util.ArrayList<>();
        java.util.List<RailPlan.Line> lines = new java.util.ArrayList<>();
        for (int cx = ccx - 1; cx <= ccx + 1; cx++) {
            for (int cz = ccz - 1; cz <= ccz + 1; cz++) {
                if (!net.exists(cx, cz)) continue;
                int x = net.nodeX(cx, cz), z = net.nodeZ(cx, cz);
                if (pen.near(x, z, RailPlan.STATION_REACH + 4)) {
                    RailPlan.Node node = RailPlan.node(net, cx, cz);
                    if (node != null) nodes.add(node);
                }
                for (int e = 0; e < 2; e++) {
                    boolean east = e == 0;
                    if (!net.joined(cx, cz, east)) continue;
                    int bx = net.nodeX(east ? cx + 1 : cx, east ? cz : cz + 1), bz = net.nodeZ(east ? cx + 1 : cx, east ? cz : cz + 1);
                    if (!this.touches(pen, x, z, bx, bz)) continue;
                    RailPlan.Line line = RailPlan.line(net, cx, cz, east);
                    if (line != null) lines.add(line);
                }
            }
        }
        java.util.List<int[]> edges = new java.util.ArrayList<>();
        if (net.layout != null && !net.deep) {
            RailPlan.Node centre = RailPlan.centre(net);
            if (centre != null && pen.near(centre.x, centre.z, 4)) nodes.add(centre);
            for (int side = 0; side < 4; side++) {
                for (RailPlan.Gate gate : RailPlan.gates(net, side)) {
                    if (!gate.open) continue;
                    int[] from = RailPlan.gateFrom(net, gate);
                    if (!this.touches(pen, from[0], from[1], gate.x, gate.z)) continue;
                    RailPlan.Line line = RailPlan.line(net, gate);
                    if (line == null) continue;
                    lines.add(line);
                    edges.add(new int[] {gate.x + RailPlan.DX[side], gate.z + RailPlan.DZ[side]});
                }
            }
        }
        // Stations first (they level their ground), then the lines through them, then the junction rails.
        for (RailPlan.Node node : nodes) if (node.station) RailStation.build(pen, node);
        for (RailPlan.Line line : lines) {
            int last = line.toGate ? line.n - 1 : line.n - 2;
            for (int i = 1; i <= last; i++) {
                if (pen.near(line.xs[i], line.zs[i], 2)) this.placePoint(pen, line, i);
            }
        }
        for (RailPlan.Node node : nodes) this.placeNode(pen, node, net.deep);
        // The column on the edge of the cube itself (the corner, where a hill may reach over) is opened too, so a
        // minecart rolls on through it onto the other face's rail.
        for (int[] edge : edges) {
            for (int oy = 0; oy < HEADROOM; oy++) {
                int y = RailPlan.MIN_RAIL + oy;
                if (pen.in(edge[0], edge[1]) && !RailPen.structural(pen.get(edge[0], y, edge[1]))) {
                    pen.set(edge[0], y, edge[1], Blocks.CAVE_AIR.getDefaultState());
                }
            }
        }
    }

    /** True when the box around two ends of a line (it stays inside it) comes near this chunk. */
    private boolean touches(RailPen pen, int ax, int az, int bx, int bz) {
        int pad = 3;
        return Math.max(ax, bx) + pad >= pen.minX && Math.min(ax, bx) - pad <= pen.maxX
                && Math.max(az, bz) + pad >= pen.minZ && Math.min(az, bz) - pad <= pen.maxZ;
    }

    // ---- ONE PLACE ALONG A LINE ----

    private void placePoint(RailPen pen, RailPlan.Line line, int i) {
        int x = line.xs[i], y = line.ys[i], z = line.zs[i];
        Direction toPrev = dirBetween(x, z, line.xs[i - 1], line.zs[i - 1]);
        Direction toNext = i + 1 < line.n ? dirBetween(x, z, line.xs[i + 1], line.zs[i + 1]) : null;
        int prevY = line.ys[i - 1];
        int nextY = i + 1 < line.n ? line.ys[i + 1] : y;
        boolean corner = line.corner[i];
        Direction run = toNext != null ? toNext : toPrev.getOpposite();
        boolean alongX = run.getAxis() == Direction.Axis.X;
        int sideX = alongX ? 0 : 1, sideZ = alongX ? 1 : 0;
        boolean slope = nextY != y || prevY != y;
        int height = HEADROOM + (slope ? 1 : 0);

        // 1. Headroom: the rail's own column and one each side (all around on a curve).
        boolean roofed = this.open(pen, x, y, z, corner ? 1 : sideX, corner ? 1 : sideZ, height);
        this.seal(pen, line, x, y, z, sideX, sideZ, height, corner);

        // 2. The deck under the rail: planks where there is no ground, and in place of sand or gravel.
        boolean powered = line.powered[i] && !line.gap[i];
        if (pen.in(x, z) && !pen.locked(x, y - 1, z)) {
            BlockState below = pen.get(x, y - 1, z);
            if (!RailPen.structural(below) && (!pen.solid(x, y - 1, z) || below.getBlock() instanceof net.minecraft.block.FallingBlock)) {
                pen.set(x, y - 1, z, this.deck(line, y));
            }
        }

        // 3. A trestle: a fence each side of the deck, and posts down to the ground.
        int above = line.above(i);
        boolean trestle = line.deep ? (pen.in(x, z) && this.isDeck(pen.get(x, y - 1, z)) && y > 16) : above >= 1;
        if (trestle) {
            boolean post = !line.deep && above >= POST_FROM && !corner && i % POST_SPACING == 0;
            for (int sign = -1; sign <= 1; sign += 2) {
                int fx = x + sideX * sign, fz = z + sideZ * sign;
                if (!pen.in(fx, fz)) continue;
                if (!pen.solid(fx, y - 1, fz) && !RailPen.structural(pen.get(fx, y - 1, fz))) {
                    pen.set(fx, y - 1, fz, post ? Blocks.OAK_PLANKS.getDefaultState() : connectedFence(toPrev, toNext));
                }
                if (!post) continue;
                for (int py = y - 2; py > y - 2 - 96; py--) {
                    if (pen.locked(fx, py, fz) || pen.solid(fx, py, fz)) break;
                    boolean wet = pen.fluid(fx, py, fz);
                    pen.set(fx, py, fz, wet ? Blocks.OAK_LOG.getDefaultState() : Blocks.OAK_FENCE.getDefaultState());
                }
            }
        }

        // 4. A powered rail is powered by a redstone torch on each side: on the ground there, or on top of a
        // fence post standing at the level of the deck.
        if (powered && !corner) {
            for (int sign = -1; sign <= 1; sign += 2) {
                int fx = x + sideX * sign, fz = z + sideZ * sign;
                if (!pen.in(fx, fz) || pen.locked(fx, y - 1, fz)) continue;
                BlockState base = pen.get(fx, y - 1, fz);
                if (!pen.solid(fx, y - 1, fz) && !(base.getBlock() instanceof FenceBlock)) {
                    pen.set(fx, y - 1, fz, Blocks.OAK_FENCE.getDefaultState().with(FenceBlock.WATERLOGGED, pen.fluid(fx, y - 1, fz)));
                }
                pen.set(fx, y, fz, Blocks.REDSTONE_TORCH.getDefaultState());
            }
        }

        // 5. The rail.
        if (!line.gap[i] && pen.in(x, z)) {
            RailShape shape = flatShape(toPrev, toNext);
            if (!corner) {
                if (toNext != null && nextY == y + 1) shape = ascending(toNext);
                else if (prevY == y + 1) shape = ascending(toPrev);
            }
            if (powered && !corner) {
                pen.set(x, y, z, Blocks.POWERED_RAIL.getDefaultState()
                        .with(PoweredRailBlock.SHAPE, shape).with(PoweredRailBlock.POWERED, true));
            } else {
                pen.set(x, y, z, Blocks.RAIL.getDefaultState().with(RailBlock.SHAPE, shape));
            }
        }

        // 6. In a tunnel, a torch on the wall now and then.
        if (roofed && !corner && RailPlan.pointHash(line.seed, i, 2) < TORCH_CHANCE) {
            int side = RailPlan.pointHash(line.seed, i, 3) % 2 == 0 ? -1 : 1;
            int tx = x + sideX * side, tz = z + sideZ * side;
            int wx = x + sideX * side * 2, wz = z + sideZ * side * 2;
            if (pen.in(tx, tz) && pen.solid(wx, y + 1, wz) && pen.get(tx, y + 1, tz).isAir()) {
                // The torch faces away from the wall it hangs on.
                Direction facing = alongX ? (side < 0 ? Direction.SOUTH : Direction.NORTH) : (side < 0 ? Direction.EAST : Direction.WEST);
                pen.set(tx, y + 1, tz, unbetaWallTorch(facing));
            }
        }
    }

    /** Clears the headroom over a place; true when rock was dug away right over the rail (a tunnel or cutting). */
    private boolean open(RailPen pen, int x, int y, int z, int reachX, int reachZ, int height) {
        boolean roofed = false;
        for (int ox = -reachX; ox <= reachX; ox++) {
            for (int oz = -reachZ; oz <= reachZ; oz++) {
                if (!pen.in(x + ox, z + oz)) continue;
                for (int oy = 0; oy < height; oy++) {
                    BlockState state = pen.get(x + ox, y + oy, z + oz);
                    // A rail or deck is spared only level with the rail: anything over it is in the way (the
                    // planks of a mineshaft, say), and nothing of a railway is ever built over its own track.
                    if (state.isAir() || (oy == 0 && RailPen.structural(state))) continue;
                    if (ox == 0 && oz == 0 && pen.solid(x, y + oy, z)) roofed = true;
                    pen.set(x + ox, y + oy, z + oz, Blocks.CAVE_AIR.getDefaultState());
                }
            }
        }
        return roofed;
    }

    /**
     * Walls off water and lava around the headroom, so a line through a lake or past a spring stays dry. Where a
     * line runs at the water line, its deck has a walkway of cobblestone each side; or, on about half the lines
     * (the whole line one way or the other), a fence each side instead, which nothing in the water can climb.
     */
    private void seal(RailPen pen, RailPlan.Line line, int x, int y, int z, int sideX, int sideZ, int height, boolean corner) {
        BlockState wall = Blocks.COBBLESTONE.getDefaultState();
        boolean fenced = !line.deep && RailPlan.pointHash(line.seed, 0, 41) < 50;
        BlockState walk = fenced ? Blocks.OAK_FENCE.getDefaultState().with(FenceBlock.WATERLOGGED, true) : wall;
        if (corner) {
            for (int ox = -2; ox <= 2; ox++) {
                for (int oz = -2; oz <= 2; oz++) {
                    boolean rim = Math.abs(ox) == 2 || Math.abs(oz) == 2;
                    for (int oy = -1; oy <= height; oy++) {
                        if (!rim && oy >= 0 && oy < height) continue;
                        if (!rim && oy == -1 && ox == 0 && oz == 0) continue;
                        if (!pen.fluid(x + ox, y + oy, z + oz)) continue;
                        boolean walkway = !rim && oy == -1;
                        // Fences beside the deck only where water is not over the deck too (then it is a channel).
                        boolean fence = walkway && !pen.get(x + ox, y + oy, z + oz).getFluidState().isOf(net.minecraft.fluid.Fluids.LAVA)
                                && !pen.fluid(x + ox, y, z + oz);
                        pen.set(x + ox, y + oy, z + oz, fence ? walk : wall);
                    }
                }
            }
            return;
        }
        for (int s = -2; s <= 2; s++) {
            int px = x + sideX * s, pz = z + sideZ * s;
            if (!pen.in(px, pz)) continue;
            if (Math.abs(s) == 2) {
                for (int oy = 0; oy < height; oy++) if (pen.fluid(px, y + oy, pz)) pen.set(px, y + oy, pz, wall);
            } else {
                if (pen.fluid(px, y + height, pz)) pen.set(px, y + height, pz, wall);
                if (s != 0 && pen.fluid(px, y - 1, pz)) {
                    boolean fence = !pen.fluid(px, y, pz) && pen.get(px, y - 1, pz).getFluidState().isIn(net.minecraft.registry.tag.FluidTags.WATER);
                    pen.set(px, y - 1, pz, fence ? walk : wall);
                }
            }
        }
    }

    /** What a deck is made of: planks; cobblestone down where the lava is. */
    private BlockState deck(RailPlan.Line line, int y) {
        return line.deep && y <= 16 ? Blocks.COBBLESTONE.getDefaultState() : Blocks.OAK_PLANKS.getDefaultState();
    }

    private boolean isDeck(BlockState state) {
        return state.isOf(Blocks.OAK_PLANKS) || state.isOf(Blocks.REDSTONE_BLOCK);
    }

    // ---- A JUNCTION ----

    /**
     * The rail where lines meet. Two lines join into one track (straight or curved). Four cross on a rail crossing.
     * With three, the pair facing each other runs straight through and the third ends against its side: a cart off
     * the side line rolls onto the through track. One line alone ends at a buffer.
     */
    private void placeNode(RailPen pen, RailPlan.Node node, boolean deep) {
        int count = node.count();
        if (count == 0 || !pen.near(node.x, node.z, 3)) return;
        int x = node.x, y = node.y, z = node.z;
        this.open(pen, x, y, z, 1, 1, HEADROOM);
        if (!pen.in(x, z)) return;
        boolean[] s = node.sides;
        RailShape shape;
        if (count >= 3) {
            shape = s[RailPlan.E] && s[RailPlan.W] ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        } else if (count == 2) {
            Direction a = null, b = null;
            for (int side = 0; side < 4; side++) {
                if (!s[side]) continue;
                if (a == null) a = RailPlan.DIRS[side];
                else b = RailPlan.DIRS[side];
            }
            shape = flatShape(a, b);
        } else {
            int side = s[RailPlan.E] ? RailPlan.E : s[RailPlan.W] ? RailPlan.W : s[RailPlan.S] ? RailPlan.S : RailPlan.N;
            shape = side == RailPlan.E || side == RailPlan.W ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
            // The end of the line: a buffer.
            int bx = x - RailPlan.DX[side], bz = z - RailPlan.DZ[side];
            if (pen.in(bx, bz) && !pen.solid(bx, y, bz)) {
                if (!pen.solid(bx, y - 1, bz)) pen.set(bx, y - 1, bz, Blocks.OAK_PLANKS.getDefaultState());
                pen.set(bx, y, bz, Blocks.OAK_LOG.getDefaultState());
            }
        }
        if (!pen.solid(x, y - 1, z) && !RailPen.structural(pen.get(x, y - 1, z))) {
            pen.set(x, y - 1, z, deep && y <= 16 ? Blocks.COBBLESTONE.getDefaultState() : Blocks.OAK_PLANKS.getDefaultState());
        }
        // Four lines: a crossing, so carts go straight over either way.
        BlockState rail = count == 4 && CrossingRails.CROSSING != null
                ? CrossingRails.CROSSING.getDefaultState()
                : Blocks.RAIL.getDefaultState().with(RailBlock.SHAPE, shape);
        pen.set(x, y, z, rail);
    }

    /** The rail the plan puts at a place along a line: its shape, or null where a rail is missing on purpose. */
    static RailShape shapeAt(RailPlan.Line line, int i) {
        if (line.gap[i]) return null;
        int x = line.xs[i], y = line.ys[i], z = line.zs[i];
        Direction toPrev = dirBetween(x, z, line.xs[i - 1], line.zs[i - 1]);
        Direction toNext = i + 1 < line.n ? dirBetween(x, z, line.xs[i + 1], line.zs[i + 1]) : null;
        RailShape shape = flatShape(toPrev, toNext);
        if (!line.corner[i]) {
            if (toNext != null && line.ys[i + 1] == y + 1) shape = ascending(toNext);
            else if (line.ys[i - 1] == y + 1) shape = ascending(toPrev);
        }
        return shape;
    }

    // ---- SHAPES ----

    static BlockState connectedFence(Direction toPrev, Direction toNext) {
        BlockState f = Blocks.OAK_FENCE.getDefaultState();
        if (toPrev != null) f = setFenceSide(f, toPrev);
        if (toNext != null) f = setFenceSide(f, toNext);
        return f;
    }

    private static BlockState setFenceSide(BlockState fence, Direction d) {
        return switch (d) {
            case NORTH -> fence.with(FenceBlock.NORTH, true);
            case SOUTH -> fence.with(FenceBlock.SOUTH, true);
            case EAST  -> fence.with(FenceBlock.EAST, true);
            case WEST  -> fence.with(FenceBlock.WEST, true);
            default -> fence;
        };
    }

    static RailShape ascending(Direction toward) {
        return switch (toward) {
            case EAST -> RailShape.ASCENDING_EAST;
            case WEST -> RailShape.ASCENDING_WEST;
            case SOUTH -> RailShape.ASCENDING_SOUTH;
            default -> RailShape.ASCENDING_NORTH;
        };
    }

    static Direction dirBetween(int x, int z, int tx, int tz) {
        if (tx > x) return Direction.EAST;
        if (tx < x) return Direction.WEST;
        if (tz > z) return Direction.SOUTH;
        return Direction.NORTH;
    }

    static RailShape flatShape(Direction a, Direction b) {
        if (a == null && b == null) return RailShape.NORTH_SOUTH;
        if (a == null) a = b.getOpposite();
        if (b == null) b = a.getOpposite();
        if (a.getOpposite() == b) {
            return (a.getAxis() == Direction.Axis.X) ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        }
        boolean north = (a == Direction.NORTH || b == Direction.NORTH);
        boolean south = (a == Direction.SOUTH || b == Direction.SOUTH);
        boolean east  = (a == Direction.EAST  || b == Direction.EAST);
        if (north && east) return RailShape.NORTH_EAST;
        if (north)         return RailShape.NORTH_WEST;
        if (south && east) return RailShape.SOUTH_EAST;
        return RailShape.SOUTH_WEST;
    }

    static BlockState unbetaWallTorch(Direction facing) {
        try {
            var block = net.unbeta.content.torch.UnbetaTorchRegistry.WALL_TORCH;
            if (block == null) return null;
            return block.getDefaultState().with(WallTorchBlock.FACING, facing);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
