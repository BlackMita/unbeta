package net.unbeta.content.burnhold;

import net.minecraft.structure.StrongholdGenerator;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Where everything in one burnhold's cavern goes: islands spread so there's hardly a straight drop to the bottom, and
 * rooms all through the space between them. First a way up, room by room, from the End Gate room to the island under the
 * volcano; then every other room is added only if a walkway can reach it from one already there. So the whole place can
 * be walked from the top to the End Gate room, with small jumps. No walkway is steeper than half-block steps, and none runs through a room, an island or a lavafall.
 */
final class BurnholdLayout {

    private static final double SLOPE = 0.45;
    /** Width, length, height of rooms (never taller than wide). */
    private static final int[][] SIZES = {{5, 5, 4}, {5, 7, 4}, {7, 7, 4}, {7, 9, 5}, {9, 9, 5}, {7, 13, 5}, {11, 11, 6}, {9, 13, 5}};

    final List<BurnholdIslandPiece> islands = new ArrayList<>();
    final List<BurnholdBuildingPiece> rooms = new ArrayList<>();
    final List<StructurePiece> walkways = new ArrayList<>();
    final StrongholdGenerator.PortalRoom portal;
    /** The End Gate room can be walked to. */
    boolean complete;

    private final BurnholdCavernPiece cavern;
    private final boolean big;
    private final Random rng;
    private final int lake, top;
    private final BurnholdIslandPiece cover, shore;
    private final BlockPos portalStep;
    private final BlockBox portalBox;
    private final List<Path> paths = new ArrayList<>();

    /** A walkway's middle line, a point every block or so: x, floor y, z. */
    private record Path(BlockPos a, BlockPos b, double[][] points) {}

    BurnholdLayout(BurnholdCavernPiece cavern, boolean big, Random rng) {
        this.cavern = cavern;
        this.big = big;
        this.rng = rng;
        this.lake = cavern.lakeLevel();
        this.top = cavern.topY;

        // The cover under the volcano's hole, and the dry shore by the bottom lake with the End Gate room on it (the vault
        // goes on its old gate platform).
        this.cover = this.island(cavern.cx, cavern.cz, this.top - 10, big ? 24 : 10, true);
        this.islands.add(this.cover);
        double sa = Math.PI * (1.2 + rng.nextDouble() * 0.6), sd = cavern.radiusAt(this.lake + 2) * 0.5;   // its door, to the south, faces the middle
        int sx = cavern.cx + (int) Math.round(Math.cos(sa) * sd), sz = cavern.cz + (int) Math.round(Math.sin(sa) * sd), sg = this.lake + 2;
        this.shore = new BurnholdIslandPiece(sx, sz, sg, big ? 15 : 12, sg - cavern.bottomY + 2, 0, 0, 0, 0, new int[0], rng.nextLong());
        this.portalBox = new BlockBox(sx - 5, sg, sz - 8, sx + 5, sg + 7, sz + 7);
        this.portal = new StrongholdGenerator.PortalRoom(0, this.portalBox, Direction.NORTH);
        this.portalStep = new BlockPos(sx, sg, sz + 8);

        this.placeIslands();
        this.islands.add(this.shore);
        this.placeRooms();
        this.addLoops();
    }

    boolean better(BurnholdLayout o) {
        return this.complete != o.complete ? this.complete : this.rooms.size() > o.rooms.size();
    }

    // ------------------------------------------------------------------ islands

    private BurnholdIslandPiece island(int x, int z, int ground, int r, boolean cover) {
        double la = this.rng.nextDouble() * Math.PI * 2, off = cover ? 0 : r * 0.1;
        double lx = x + Math.cos(la) * off, lz = z + Math.sin(la) * off, lr = r * (cover ? 0.78 : 0.72);
        int holes = cover ? 2 : 1 + this.rng.nextInt(5) / 4;
        int[] hs = new int[holes * 2];
        for (int i = 0; i < holes; i++) {
            double a = this.rng.nextDouble() * Math.PI * 2, d = lr * (r < 11 ? 0.75 + this.rng.nextDouble() * 0.1 : this.rng.nextDouble() * 0.5);   // small: to one side, leaving room for a room
            hs[i * 2] = (int) Math.round(lx + Math.cos(a) * d);
            hs[i * 2 + 1] = (int) Math.round(lz + Math.sin(a) * d);
        }
        return new BurnholdIslandPiece(x, z, ground, r, cover ? 6 : 3 + this.rng.nextInt(2), lx, lz, lr, 2, hs, this.rng.nextLong());
    }

    private void placeIslands() {
        int wanted = this.big ? 33 : 13;
        for (int n = 0; n < wanted; n++) {
            BurnholdIslandPiece best = null;
            double bestScore = Double.MAX_VALUE;
            // Of several places it could go, the one over the least covered part of the cavern.
            for (int t = 0, found = 0; t < 80 && found < 8; t++) {
                int r = this.big ? 9 + this.rng.nextInt(7) : 6 + this.rng.nextInt(4);
                int y = this.lake + 9 + this.rng.nextInt(Math.max(1, this.top - 20 - (this.lake + 9)));
                double room = this.cavern.radiusAt(y) * 0.88 - r;
                if (room < 3) continue;
                double a = this.rng.nextDouble() * Math.PI * 2, d = Math.sqrt(this.rng.nextDouble()) * room;
                int x = this.cavern.cx + (int) Math.round(Math.cos(a) * d), z = this.cavern.cz + (int) Math.round(Math.sin(a) * d);
                double score = 0;
                boolean clash = false;
                for (BurnholdIslandPiece o : this.islands) {
                    double gap = Math.hypot(o.cx - x, o.cz - z), reach = o.radius + r;
                    int dy = Math.abs(o.ground - y);
                    if (dy < 9 && gap < reach + 4) {
                        clash = true;
                        break;
                    }
                    if (gap < reach) score += (reach - gap) / reach + (dy < 16 ? 0.5 : 0);
                }
                // Never pouring onto the End Gate room's shore.
                if (Math.hypot(this.shore.cx - x, this.shore.cz - z) < r * 0.5 + this.shore.radius && y < this.lake + 40) score += 1;
                if (clash) continue;
                found++;
                if (score < bestScore) {
                    bestScore = score;
                    best = this.island(x, z, y, r, false);
                }
            }
            if (best != null) this.islands.add(best);
        }
    }

    /** Under a hole in an island: lava comes down here (until something stops it). */
    private boolean underFall(double x, double y, double z, double margin) {
        for (BurnholdIslandPiece is : this.islands) {
            if (y >= is.ground - 2) continue;
            for (int i = 0; i + 1 < is.holes.length; i += 2) {
                if (Math.abs(is.holes[i] - x) > margin || Math.abs(is.holes[i + 1] - z) > margin) continue;
                // Caught by another island on the way?
                boolean caught = false;
                for (BurnholdIslandPiece o : this.islands) {
                    if (o != is && o.ground < is.ground && o.ground > y && o.on(is.holes[i], is.holes[i + 1])) caught = true;
                }
                if (!caught) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ rooms

    private void placeRooms() {
        // The way up first: from the End Gate room's neighbour, room by room, each higher, to the island under the volcano.
        List<BurnholdBuildingPiece> spine = new ArrayList<>();
        java.util.Map<BurnholdBuildingPiece, BurnholdBuildingPiece> below = new java.util.HashMap<>();
        for (int t = 0; t < 6000 && !this.complete; t++) {
            // Mostly from the highest one yet; now and then from lower down, in case that's a dead end.
            BurnholdBuildingPiece base = spine.isEmpty() ? null
                    : spine.get(Math.max(0, spine.size() - 1 - (int) (Math.abs(this.rng.nextGaussian()) * 1.5)));
            double a = base == null ? Math.PI * (0.2 + 0.6 * this.rng.nextDouble()) : this.rng.nextDouble() * Math.PI * 2;
            double d = 13 + this.rng.nextDouble() * (this.big ? 22 : 16);
            int x = (base == null ? this.portalStep.getX() : base.midX()) + (int) Math.round(Math.cos(a) * d);
            int z = (base == null ? this.portalStep.getZ() : base.midZ()) + (int) Math.round(Math.sin(a) * d);
            int floor = base == null ? this.lake + 3 + this.rng.nextInt(5) : base.floor + (int) (Math.max(0, d - 8) * (0.2 + this.rng.nextDouble() * 0.25));
            if (floor > this.cover.ground - 4) continue;
            BurnholdBuildingPiece room = this.candidate(new int[] {x, z, floor});
            if (room == null) continue;
            Path way = base == null ? this.path(room, null, this.portalStep) : this.path(base, room, null);
            if (way == null) continue;
            this.rooms.add(room);
            this.walk(way);
            spine.add(room);
            if (base != null) below.put(room, base);
            spine.sort(Comparator.comparingInt(r -> r.floor));
            Path top = this.fromCover(room);
            if (top == null) continue;
            // Only the climb itself is kept: its dead ends would crowd the place.
            List<BurnholdBuildingPiece> climb = new ArrayList<>();
            for (BurnholdBuildingPiece r = room; r != null; r = below.get(r)) climb.add(r);
            List<Path> ways = new ArrayList<>(this.paths);
            this.rooms.clear();
            this.rooms.addAll(climb);
            for (BurnholdBuildingPiece r : climb) r.doors = 0;
            this.paths.clear();
            this.walkways.clear();
            for (Path p : ways) if (this.ends(p)) this.walk(p);
            this.walk(top);
            this.complete = true;
        }
        if (!this.complete) return;
        // Then rooms everywhere, each joined to the nearest already there.
        int wanted = this.big ? 62 : 24;
        for (int t = 0; t < 12000 && this.rooms.size() < wanted; t++) {
            BurnholdBuildingPiece room = this.candidate(null);
            if (room == null) continue;
            Path way = this.wayTo(room);
            if (way == null) continue;
            this.rooms.add(room);
            this.walk(way);
        }
    }

    /** True if both its ends still have something there. */
    private boolean ends(Path p) {
        int n = 0;
        for (BlockPos e : new BlockPos[] {p.a, p.b}) {
            boolean met = e.equals(this.portalStep);
            for (BurnholdBuildingPiece r : this.rooms) for (Direction d : Direction.Type.HORIZONTAL) met |= r.doorstep(d).equals(e);
            if (met) n++;
        }
        return n == 2;
    }

    /** Somewhere a room could go: at x, z, floor if given, else on an island, in the cavern's wall, or hanging in the open. */
    private @Nullable BurnholdBuildingPiece candidate(int @Nullable [] at) {
        int pick = this.rng.nextInt(this.big ? 100 : 72);
        int[] size = SIZES[at != null ? pick % (this.big ? 4 : 2) : pick < 22 ? 0 : pick < 38 ? 1 : pick < 55 ? 2 : pick < 72 ? 3 : pick < 82 ? 4 : pick < 88 ? 5 : pick < 95 ? 6 : 7];
        boolean turn = this.rng.nextBoolean();
        int w = turn ? size[1] : size[0], l = turn ? size[0] : size[1], h = size[2];
        double what = this.rng.nextDouble();
        int x, z, floor, kind;
        if (at != null) {
            x = at[0];
            z = at[1];
            floor = at[2];
            kind = this.hung();
            if (!this.clear(x, floor, z, w, l, h)) return null;
        } else if (what < 0.42) {
            BurnholdIslandPiece is = this.islands.get(this.rng.nextInt(this.islands.size()));
            if (is == this.cover || is == this.shore) return null;
            if (is.radius < 11) w = l = 5;   // a small room for a small island
            x = is.cx + this.rng.nextInt(is.radius + 1) - is.radius / 2;
            z = is.cz + this.rng.nextInt(is.radius + 1) - is.radius / 2;
            floor = is.ground;
            kind = BurnholdBuildingPiece.STANDING;
            if (!is.holds(x - w / 2, z - l / 2, x - w / 2 + w - 1, z - l / 2 + l - 1)) return null;
        } else {
            // Evenly through the whole space.
            floor = this.lake + 4 + this.rng.nextInt(Math.max(1, this.top - (this.big ? 20 : 15) - (this.lake + 4)));
            double a = this.rng.nextDouble() * Math.PI * 2;
            boolean dug = what > 0.84;
            if (dug) {
                // Facing the middle nearly square on, half in the rock.
                a = Math.PI / 2 * this.rng.nextInt(4) + (this.rng.nextDouble() - 0.5) * 1.1;
                double r = this.cavern.radius * 0.4;
                while (r < this.cavern.radius * 1.2 && this.cavern.open(this.cavern.cx + (int) Math.round(Math.cos(a) * r), floor + 1,
                        this.cavern.cz + (int) Math.round(Math.sin(a) * r))) r++;
                r += (Math.abs(Math.cos(a)) > 0.7 ? w : l) / 2.0 - 1;
                x = this.cavern.cx + (int) Math.round(Math.cos(a) * r);
                z = this.cavern.cz + (int) Math.round(Math.sin(a) * r);
                kind = BurnholdBuildingPiece.DUG;
            } else {
                double r = Math.sqrt(this.rng.nextDouble()) * (this.cavern.radiusAt(floor) * 0.86 - Math.max(w, l) / 2.0);
                x = this.cavern.cx + (int) Math.round(Math.cos(a) * r);
                z = this.cavern.cz + (int) Math.round(Math.sin(a) * r);
                kind = this.hung();
                if (!this.clear(x, floor, z, w, l, h)) return null;
            }
        }
        BlockBox box = new BlockBox(x - w / 2, floor, z - l / 2, x - w / 2 + w - 1, floor + h, z - l / 2 + l - 1);
        // Clear of the other rooms, the End Gate room, the islands, the lavafalls and the walkways already there.
        int apart = this.big ? 6 : 4;
        BlockBox around = new BlockBox(box.getMinX() - apart, box.getMinY() - 5, box.getMinZ() - apart, box.getMaxX() + apart, box.getMaxY() + 5, box.getMaxZ() + apart);
        for (BurnholdBuildingPiece o : this.rooms) if (around.intersects(inner(o))) return null;
        if (around.intersects(this.portalBox)) return null;
        // Room to come out of its door.
        if (at == null && box.getMinY() < this.portalBox.getMaxY() + 6 && box.getMinX() < this.portalStep.getX() + 10 && box.getMaxX() > this.portalStep.getX() - 10
                && box.getMaxZ() > this.portalStep.getZ() && box.getMinZ() < this.portalStep.getZ() + 14) return null;
        double half = Math.hypot(w, l) / 2;
        for (BurnholdIslandPiece is : this.islands) {
            if (kind == BurnholdBuildingPiece.STANDING && is.ground == floor && Math.hypot(is.cx - x, is.cz - z) < is.radius) continue;
            if (Math.hypot(is.cx - x, is.cz - z) > is.radius * 1.2 + half) continue;
            if (floor < is.ground + 4 && floor + h + 2 > is.ground - is.depth - 7) return null;
        }
        if (this.underFall(x, floor, z, half + 3)) return null;
        BlockBox near = new BlockBox(box.getMinX() - 3, box.getMinY() - 6, box.getMinZ() - 3, box.getMaxX() + 3, box.getMaxY() + 2, box.getMaxZ() + 3);
        for (Path p : this.paths) for (double[] q : p.points) if (in(near, q)) return null;
        // A pillar would block a walkway already passing overhead; bars it goes through.
        if (kind == BurnholdBuildingPiece.PILLAR) {
            for (Path p : this.paths) for (double[] q : p.points) {
                if (q[1] > floor && Math.abs(q[0] - x) < 4 && Math.abs(q[2] - z) < 4) kind = BurnholdBuildingPiece.BARRED;
            }
        }
        return new BurnholdBuildingPiece(box.getMinX(), box.getMinZ(), floor, w, l, h, kind, 0, this.rng.nextFloat() < 0.93F, this.tier(floor), this.top + 3, this.rng.nextLong());
    }

    private int hung() {
        return this.rng.nextFloat() < 0.4F ? BurnholdBuildingPiece.PILLAR : BurnholdBuildingPiece.BARRED;
    }

    /** All in the open cavern, with a little to spare. */
    private boolean clear(int x, int floor, int z, int w, int l, int h) {
        for (int[] c : new int[][] {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}}) {
            int ex = x + c[0] * (w / 2 + 1), ez = z + c[1] * (l / 2 + 1);
            if (!this.cavern.open(ex, floor - 1, ez) || !this.cavern.open(ex, floor + h + 1, ez)) return false;
        }
        return true;
    }

    /** 0 near the top, 2 near the bottom. */
    private int tier(int floor) {
        double t = (floor - this.lake) / (double) Math.max(1, this.top - this.lake);
        return t < 0.33 ? 2 : t < 0.6 ? 1 : 0;
    }

    /** The room itself, less what it hangs by. */
    private static BlockBox inner(BurnholdBuildingPiece r) {
        return new BlockBox(r.x0, r.floor, r.z0, r.x0 + r.width - 1, r.floor + r.height, r.z0 + r.length - 1);
    }

    private static boolean in(BlockBox b, double[] q) {
        return q[0] >= b.getMinX() && q[0] <= b.getMaxX() && q[1] >= b.getMinY() && q[1] <= b.getMaxY() && q[2] >= b.getMinZ() && q[2] <= b.getMaxZ();
    }

    // ------------------------------------------------------------------ walkways

    /** A walkway to this new room from the nearest place already joined up, or null. */
    private @Nullable Path wayTo(BurnholdBuildingPiece room) {
        List<BurnholdBuildingPiece> near = new ArrayList<>();
        for (BurnholdBuildingPiece o : this.rooms) if (reachable(o.midX() - room.midX(), o.floor - room.floor, o.midZ() - room.midZ())) near.add(o);
        near.sort(Comparator.comparingDouble(o -> Math.hypot(o.midX() - room.midX(), o.midZ() - room.midZ())));
        for (int i = 0; i < near.size() && i < 6; i++) {
            Path p = this.path(near.get(i), room, null);
            if (p != null) return p;
        }
        return this.fromCover(room);
    }

    /** A walkway to this room from the rim of the island under the volcano (in up to four places), or null. */
    private @Nullable Path fromCover(BurnholdBuildingPiece room) {
        int fromCover = 0;
        for (Path p : this.paths) if (this.cover.on(p.a.getX(), p.a.getZ()) && p.a.getY() == this.cover.ground) fromCover++;
        double dx = room.midX() - this.cover.cx, dz = room.midZ() - this.cover.cz, d = Math.hypot(dx, dz);
        if (fromCover >= 4 || d < this.cover.radius + 3 || room.floor > this.cover.ground || room.floor < this.cover.ground - 24) return null;
        // Straight out from the rim, or slantwise from further round it (a longer, gentler way down).
        double dir = Math.atan2(dz, dx);
        for (double turn : new double[] {0, 0.6, -0.6, 1.1, -1.1}) {
            double ux = Math.cos(dir + turn), uz = Math.sin(dir + turn), r = this.cover.radius * 0.7;
            while (this.cover.on(this.cover.cx + (int) Math.round(ux * (r + 1)), this.cover.cz + (int) Math.round(uz * (r + 1)))) r++;
            Path p = this.path(room, null, new BlockPos(this.cover.cx + (int) Math.round(ux * r), this.cover.ground, this.cover.cz + (int) Math.round(uz * r)));
            if (p != null) return p;
        }
        return null;
    }

    private static boolean reachable(double dx, double dy, double dz) {
        double flat = Math.hypot(dx, dz);
        return flat < 52 && Math.abs(dy) < flat * SLOPE;
    }

    private static Direction toward(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** A walkway from room a to room b (or to a doorstep), if there's a clear, gentle enough way. */
    private @Nullable Path path(BurnholdBuildingPiece a, @Nullable BurnholdBuildingPiece b, @Nullable BlockPos step) {
        double tx = b != null ? b.midX() : step.getX(), tz = b != null ? b.midZ() : step.getZ();
        Direction out = toward(tx - a.midX(), tz - a.midZ());
        BlockPos from = a.doorstep(out), to = b != null ? b.doorstep(toward(a.midX() - tx, a.midZ() - tz)) : step;
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ(), dy = to.getY() - from.getY(), flat = Math.hypot(dx, dz);
        if (flat < 5 || flat > 40 || Math.abs(dy) > flat * SLOPE) return null;
        // It has to leave each door outward, not along the wall.
        if (dx * out.getOffsetX() + dz * out.getOffsetZ() < flat * 0.5) return null;
        if (b != null) {
            Direction in = toward(a.midX() - tx, a.midZ() - tz);
            if (-dx * in.getOffsetX() - dz * in.getOffsetZ() < flat * 0.5) return null;
        }
        int n = (int) Math.ceil(flat);
        double[][] pts = new double[n + 1][];
        double sx = -dz / flat, sz = dx / flat;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double x = from.getX() + dx * t, y = from.getY() + dy * t, z = from.getZ() + dz * t;
            pts[i] = new double[] {x, y, z};
            boolean atEnd = i < 3 || i > n - 3;
            // Through open cavern all the way, both sides, with headroom.
            for (int side = atEnd ? 0 : -2; side <= (atEnd ? 0 : 2); side += 2) {
                int ex = (int) Math.round(x + sx * side), ez = (int) Math.round(z + sz * side);
                if (!this.cavern.open(ex, (int) y + 1, ez) || !atEnd && !this.cavern.open(ex, (int) y + 4, ez) || y < this.lake + 1) return null;
            }
            if (this.underFall(x, y, z, 4)) return null;
            for (BurnholdIslandPiece is : this.islands) {
                if (y >= is.ground - 0.01 || y + 6 < is.ground - Math.max(is.depth * 1.2, 7)) continue;
                if (step != null && is == this.cover && i > n - 4) continue;   // stepping off the rim
                for (int side = -2; side <= 2; side += 2) if (is.on((int) Math.round(x + sx * side), (int) Math.round(z + sz * side))) return null;
            }
            for (BurnholdBuildingPiece o : this.rooms) if (o != a && o != b && this.blocks(o, x, y, z)) return null;
            if (step != this.portalStep && x > this.portalBox.getMinX() - 3 && x < this.portalBox.getMaxX() + 3 && z > this.portalBox.getMinZ() - 3
                    && z < this.portalBox.getMaxZ() + 6 && y < this.portalBox.getMaxY() + 2) return null;
        }
        // Not through (or right over or under) another walkway, except where they share a door.
        for (Path o : this.paths) {
            BlockPos shared = o.a.equals(from) || o.b.equals(from) ? from : o.a.equals(to) || o.b.equals(to) ? to : null;
            for (double[] p : pts) {
                if (shared != null && Math.hypot(p[0] - shared.getX(), p[2] - shared.getZ()) < 8) continue;
                for (double[] q : o.points) {
                    double ex = p[0] - q[0], ez = p[2] - q[2];
                    if (ex * ex + ez * ez < 18 && Math.abs(p[1] - q[1]) < 7) return null;
                }
            }
        }
        return new Path(from, to, pts);
    }

    /** True where a walkway would run into this room or the pillar it hangs by. */
    private boolean blocks(BurnholdBuildingPiece o, double x, double y, double z) {
        if (y > o.floor - 6 && y < o.floor + o.height + 2 && x > o.x0 - 4 && x < o.x0 + o.width + 3 && z > o.z0 - 4 && z < o.z0 + o.length + 3) return true;
        return o.kind == BurnholdBuildingPiece.PILLAR && y > o.floor && Math.abs(x - o.midX()) < 3 && Math.abs(z - o.midZ()) < 3;
    }

    /** Builds it: the walkway, and a doorway at each end. */
    private void walk(Path p) {
        this.paths.add(p);
        this.walkways.add(new BurnholdBridgePiece(p.a, p.b, this.rng.nextFloat() < 0.65F, this.rng.nextFloat() < 0.6F, this.rng.nextLong()));
        for (BurnholdBuildingPiece r : this.rooms) {
            for (Direction d : Direction.Type.HORIZONTAL) {
                BlockPos s = r.doorstep(d);
                if (s.equals(p.a) || s.equals(p.b)) r.doors |= 1 << d.getHorizontal();
            }
        }
    }

    /** More ways round: walkways between neighbours that aren't joined yet. */
    private void addLoops() {
        int wanted = this.rooms.size() * 2 / 5;
        for (int t = 0; t < 2500 && wanted > 0; t++) {
            BurnholdBuildingPiece a = this.rooms.get(this.rng.nextInt(this.rooms.size())), b = this.rooms.get(this.rng.nextInt(this.rooms.size()));
            if (a == b || !reachable(a.midX() - b.midX(), a.floor - b.floor, a.midZ() - b.midZ())) continue;
            Path p = this.path(a, b, null);
            if (p == null) continue;
            boolean already = false;
            for (Path o : this.paths) if (o.a.equals(p.a) && o.b.equals(p.b) || o.a.equals(p.b) && o.b.equals(p.a)) already = true;
            if (already) continue;
            this.walk(p);
            wanted--;
        }
    }

    /** For testing: how it came out. */
    @Override
    public String toString() {
        int chests = 0, dug = 0, standing = 0;
        for (BurnholdBuildingPiece r : this.rooms) {
            chests += r.chests().size();
            if (r.kind == BurnholdBuildingPiece.DUG) dug++;
            if (r.kind == BurnholdBuildingPiece.STANDING) standing++;
        }
        return "islands " + this.islands.size() + ", rooms " + this.rooms.size() + " (dug " + dug + ", on islands " + standing + "), chests " + chests
                + ", walkways " + this.walkways.size() + ", End Gate " + (this.complete ? "reached" : "NOT REACHED");
    }
}
