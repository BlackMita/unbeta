package net.unbeta.content.icehold;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The whole of one Icehold, block by block, worked out at once from its seed; each chunk then copies its own slice
 * (IceholdPiece). A floating island of snow over white stone and ice, with three great buildings on three hills round a
 * frozen lake: the Spire (a tall ice tower in a crown of lesser ones), the Frost Hall (a colonnade under broad, tiered
 * roofs of ice) and the Ring (a round open temple of ice columns). Ice shards lean out from its rim, frosted trees stand
 * on its slopes and splinters of it float about. Under each building a shaft leads down to the glacier halls, and those
 * to the Frozen Heart, under the lake, whose light comes down to it through ice, water and glass: there stands the vault.
 *
 * <p>Nothing here knows of the game: blocks are the small numbers below.
 */
public final class IceholdPlan {

    /** From the middle to each side, and from bottom to top. */
    public static final int HALF = 84, HEIGHT = 127;
    private static final int W = HALF * 2 + 1;

    public static final byte NONE = 0, AIR = 1, SNOW = 2, WHITE = 3, ICE = 4, PACKED = 5, GLASS = 6, WATER = 7, GLOW = 8,
            LADDER = 9 /* ..12: facing south, west, north, east */, DRIFT = 13 /* ..15: one to three layers of snow */,
            FRAME = 16 /* ..19: facing as ladders */, VAULT = 20, STAIR = 21 /* ..24: rising toward, as ladders */, SLAB = 25, BLUE = 26 /* pressed snow */;

    /** S, W, N, E. */
    public static final int[] DX = {0, -1, 0, 1}, DZ = {1, 0, -1, 0};

    /** What a chest has, in Skyholds' own terms: a storeroom's, a workshop's, a library's. */
    public record Chest(int x, int y, int z, int facing, int loot) {}

    private final byte[] blocks = new byte[W * W * HEIGHT];
    public final List<Chest> chests = new ArrayList<>();
    public int[] vault;
    /** The buildings, for whatever haunts them: {x, floor, z, radius}. */
    public final List<int[]> places = new ArrayList<>();
    /** Doorsteps, for checking that all of it can be walked to. */
    public final List<int[]> doors = new ArrayList<>();

    private final long seed;
    private final Random random;
    private final int[] top = new int[W * W];

    private static final int GROUND = 44, HALLS = 25, LAKE_R = 12;
    private int lakeY;

    private static final Map<Long, IceholdPlan> KNOWN = new LinkedHashMap<>(8, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, IceholdPlan> eldest) {
            return this.size() > 4;
        }
    };

    public static IceholdPlan of(long seed) {
        synchronized (KNOWN) {
            return KNOWN.computeIfAbsent(seed, IceholdPlan::new);
        }
    }

    // ------------------------------------------------------------------ the grid

    private static boolean in(int x, int y, int z) {
        return x >= -HALF && x <= HALF && z >= -HALF && z <= HALF && y >= 0 && y < HEIGHT;
    }

    private static int at(int x, int y, int z) {
        return ((x + HALF) * W + z + HALF) * HEIGHT + y;
    }

    public byte get(int x, int y, int z) {
        return in(x, y, z) ? this.blocks[at(x, y, z)] : NONE;
    }

    private void set(int x, int y, int z, int b) {
        if (in(x, y, z)) this.blocks[at(x, y, z)] = (byte) b;
    }

    private boolean solid(int x, int y, int z) {
        byte b = this.get(x, y, z);
        return b == SNOW || b == WHITE || b == ICE || b == PACKED || b == GLASS || b == GLOW || b == BLUE;
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, int b) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++) this.set(x, y, z, b);
    }

    private int top(int x, int z) {
        return Math.abs(x) > HALF || Math.abs(z) > HALF ? -1 : this.top[(x + HALF) * W + z + HALF];
    }

    // ------------------------------------------------------------------ noise

    private double hash(int x, int y, int z, int k) {
        long h = this.seed + k * 7919L ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h = (h ^ h >>> 33) * 0xFF51AFD7ED558CCDL;
        h = (h ^ h >>> 33) * 0xC4CEB9FE1A85EC53L;
        return ((h ^ h >>> 33) >>> 11) * 0x1.0p-53;
    }

    private double noise(double x, double z, double cell, int k) {
        x /= cell;
        z /= cell;
        int gx = (int) Math.floor(x), gz = (int) Math.floor(z);
        double fx = x - gx, fz = z - gz, sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        double a = this.hash(gx, 0, gz, k), b = this.hash(gx + 1, 0, gz, k), c = this.hash(gx, 0, gz + 1, k), d = this.hash(gx + 1, 0, gz + 1, k);
        return (a + (b - a) * sx) * (1 - sz) + (c + (d - c) * sx) * sz;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    // ------------------------------------------------------------------ all of it

    /** A hill with a level top for a building: where, how high, how wide the top. */
    private record Hill(int x, int z, int height, int flat, int slope) {
        double dist(double px, double pz) {
            return Math.hypot(px - this.x, pz - this.z);
        }
    }

    private final Hill spire, hall, ring;

    private IceholdPlan(long seed) {
        this.seed = seed;
        this.random = new Random(seed);
        double turn = this.random.nextDouble() * Math.PI * 2;
        int hand = this.random.nextBoolean() ? 1 : -1;
        this.spire = this.hill(turn, 33, 11 + this.random.nextInt(3), 17, 15);
        this.hall = this.hill(turn + hand * (2.05 + this.random.nextDouble() * 0.2), 34, 5 + this.random.nextInt(3), 17, 12);
        this.ring = this.hill(turn - hand * (2.05 + this.random.nextDouble() * 0.2), 34, 7 + this.random.nextInt(3), 17, 14);
        this.lakeY = GROUND - 2;
        this.land();
        this.splinters();
        this.lake();
        this.heart();
        int a = this.spire(this.spire), b = this.hall(this.hall), c = this.ring(this.ring);
        this.shaftAndHall(this.spire, a, 0);
        this.shaftAndHall(this.hall, b, 1);
        this.shaftAndHall(this.ring, c, 2);
        this.shards();
        this.trees();
        this.drifts();
    }

    private Hill hill(double angle, double out, int height, int flat, int slope) {
        return new Hill((int) Math.round(Math.cos(angle) * out), (int) Math.round(Math.sin(angle) * out), GROUND + height, flat, slope);
    }

    // ------------------------------------------------------------------ the island

    /** How far out the island goes this way. */
    private double rim(double angle) {
        double x = Math.cos(angle) * 40, z = Math.sin(angle) * 40;
        return 56 + 9 * this.noise(x + 200, z + 200, 17, 1) + 5 * this.noise(x + 300, z, 6, 2);
    }

    private void land() {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                int i = (x + HALF) * W + z + HALF;
                this.top[i] = -1;
                double d = Math.hypot(x, z), rim = this.rim(Math.atan2(z, x));
                if (d > rim) continue;
                double t = d / rim;
                double h = GROUND + (this.noise(x, z, 14, 3) - 0.5) * 5 + (this.noise(x, z, 6, 4) - 0.5) * 1.6;
                // The rim drops away in steps.
                h -= 7 * smooth((t - 0.82) / 0.18);
                for (Hill hill : new Hill[] {this.spire, this.hall, this.ring}) {
                    double near = smooth(1 - (hill.dist(x, z) - hill.flat) / hill.slope);
                    h += (hill.height - h) * near;
                }
                double lake = smooth(1 - (d - LAKE_R) / 9);
                h += (GROUND - 2 - h) * lake;
                int y = (int) Math.round(h);
                this.top[i] = y;
                // Bulging cliffs, then a long ragged taper.
                double deep = 5 + 37 * Math.pow(1 - t, 0.62) * (0.72 + 0.5 * this.noise(x, z, 11, 5)) + 5 * this.noise(x, z, 4, 6);
                int bottom = Math.max(1, (int) Math.round(GROUND - 4 * smooth((t - 0.7) / 0.3) - deep));
                bottom = Math.min(bottom, y - 3);
                int snow = 1 + (int) (this.noise(x, z, 5, 7) * 3);
                for (int k = bottom; k <= y; k++) {
                    int b = k > y - snow ? SNOW : WHITE;
                    if (b == WHITE) {
                        // Bands of blue through the stone, and more ice toward the bottom.
                        double band = this.noise(x + k * 0.9, z - k * 0.6, 9, 8);
                        if (band > 0.74) b = PACKED;
                        else if (k - bottom < 5 && this.hash(x, k, z, 9) < 0.4) b = this.hash(x, k, z, 10) < 0.6 ? PACKED : ICE;
                    }
                    this.set(x, k, z, b);
                }
                // Icicles under it.
                if (this.hash(x, 1, z, 11) < 0.035) {
                    int len = 3 + (int) (this.hash(x, 2, z, 11) * 11);
                    for (int k = 1; k <= len; k++) {
                        this.set(x, bottom - k, z, PACKED);
                        if (k <= len / 3) this.set(x + (this.hash(x, 3, z, 11) < 0.5 ? 1 : -1), bottom - k, z, ICE);
                    }
                }
            }
        }
    }

    /** Pieces that have broken away and hang about it. */
    private void splinters() {
        int n = 6 + this.random.nextInt(4);
        for (int i = 0; i < n; i++) {
            double angle = Math.PI * 2 * (i + this.random.nextDouble() * 0.6) / n;
            int r = 3 + this.random.nextInt(4);
            double out = Math.min(this.rim(angle) + 6 + r + this.random.nextInt(6), HALF - r - 1);
            int cx = (int) Math.round(Math.cos(angle) * out), cz = (int) Math.round(Math.sin(angle) * out), cy = 26 + this.random.nextInt(30);
            double deep = r * (1.4 + this.random.nextDouble());
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    double t = Math.hypot(x, z) / (r * (0.8 + 0.3 * this.hash(cx + x, cy, cz + z, 12)));
                    if (t > 1) continue;
                    int down = (int) Math.round(deep * (1 - t) + 1);
                    for (int k = 0; k <= down; k++) this.set(cx + x, cy - k, cz + z, k == 0 ? SNOW : this.hash(cx + x, cy - k, cz + z, 13) < 0.5 ? PACKED : WHITE);
                }
            }
            if (r > 4) this.spike(cx, cy, cz, this.random.nextDouble() * 6.28, 0.35, 7 + this.random.nextInt(5), 1.6);
        }
    }

    private void lake() {
        for (int x = -LAKE_R - 2; x <= LAKE_R + 2; x++) {
            for (int z = -LAKE_R - 2; z <= LAKE_R + 2; z++) {
                double d = Math.hypot(x, z) + (this.noise(x, z, 4, 14) - 0.5) * 3;
                if (d > LAKE_R) continue;
                int floor = this.lakeY - (d > LAKE_R - 2 ? 1 : d > LAKE_R - 4 ? 2 : 3);
                for (int k = this.lakeY + 1; k <= this.lakeY + 6; k++) this.set(x, k, z, NONE);
                this.set(x, this.lakeY, z, this.hash(x, 0, z, 15) < 0.16 ? PACKED : ICE);
                for (int k = floor; k < this.lakeY; k++) this.set(x, k, z, WATER);
                this.set(x, floor - 1, z, PACKED);
                this.top[(x + HALF) * W + z + HALF] = -2;
            }
        }
    }

    // ------------------------------------------------------------------ below

    /** The Frozen Heart: a dome under the lake, lit through its bed, the End Gate and the vault on a dais in the middle. */
    private void heart() {
        int r = 13, floor = HALLS, roof = this.lakeY - 5;
        for (int x = -r - 1; x <= r + 1; x++) {
            for (int z = -r - 1; z <= r + 1; z++) {
                double d = Math.hypot(x, z);
                if (d > r + 1.4) continue;
                int high = floor + 5 + (int) Math.round((roof - floor - 5) * Math.sqrt(Math.max(0, 1 - d * d / (r * r))));
                for (int k = floor; k <= high + 1; k++) {
                    int b;
                    if (k == floor) b = d < 5.5 ? WHITE : (Math.floorMod((int) Math.round(d), 3) == 0 ? BLUE : PACKED);
                    else if (d > r - 0.4 || k > high) b = this.hash(x, k, z, 16) < 0.25 ? WHITE : PACKED;
                    else b = AIR;
                    if (k > high && k >= this.lakeY - 4 && d < 8) continue;   // the lake's bed: glazed below
                    this.set(x, k, z, b);
                }
                if (d < 7.5) for (int k = roof; k < this.lakeY - 3; k++) this.set(x, k, z, k == this.lakeY - 4 ? GLASS : AIR);
            }
        }
        // Ribs up the wall, each with a light frozen in its foot.
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * (i + 0.5) / 12;
            int x = (int) Math.round(Math.cos(a) * (r - 1)), z = (int) Math.round(Math.sin(a) * (r - 1));
            for (int k = floor + 1; k <= floor + 5; k++) this.set(x, k, z, k == floor + 2 || k == floor + 5 ? GLOW : WHITE);
        }
        // Lights round the edge of the lake's bed, and in the floor about the dais.
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            this.set((int) Math.round(Math.cos(a) * 8.6), roof + 1, (int) Math.round(Math.sin(a) * 8.6), GLOW);
            this.set((int) Math.round(Math.cos(a) * 7), floor, (int) Math.round(Math.sin(a) * 7), GLOW);
        }
        // The dais: two steps, the frame ring (facing in), packed ice where the gate would be, and the vault.
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (Math.abs(x) + Math.abs(z) < 7) this.set(x, floor + 1, z, WHITE);
        for (int i = 0; i < 4; i++) for (int k = -1; k <= 1; k++) this.set(DX[i] * 5 + DZ[i] * k, floor + 1, DZ[i] * 5 + DX[i] * k, STAIR + (i + 2) % 4);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                boolean ex = Math.abs(x) == 2, ez = Math.abs(z) == 2;
                if (ex && ez) continue;
                this.set(x, floor + 2, z, ex || ez ? FRAME + (z == -2 ? 0 : x == 2 ? 1 : z == 2 ? 2 : 3) : PACKED);
            }
        }
        this.vault = new int[] {0, floor + 3, 0};
        this.set(0, floor + 3, 0, VAULT);
        this.places.add(new int[] {0, floor + 1, 0, 11});
    }

    /** From a building's floor a shaft with a ladder down to the glacier halls, and a hall from there to the Heart, a side room off it. */
    private void shaftAndHall(Hill hill, int floor, int which) {
        int sx = hill.x, sz = hill.z, face = 0;
        // The shaft: 3 x 3, its ladder on the wall away from the Heart.
        double best = -2;
        for (int i = 0; i < 4; i++) {
            double dot = (DX[i] * -sx + DZ[i] * -sz) / Math.hypot(sx, sz);
            if (dot > best) {
                best = dot;
                face = i;
            }
        }
        // The hall: bends once, straight along each way, 5 wide and 5 high, ribbed.
        boolean alongX = DX[face] != 0;
        int mx = alongX ? 0 : sx, mz = alongX ? sz : 0;
        this.hallway(sx, sz, mx, mz);
        this.hallway(mx, mz, 0, 0);
        // The side room, off the middle of the longer stretch.
        int len = alongX ? Math.abs(sx) : Math.abs(sz);
        int px = alongX ? sx + DX[face] * (len / 2 - 5) : sx, pz = alongX ? sz : sz + DZ[face] * (len / 2 - 5);
        int side = (face + (Math.abs(px + DX[(face + 1) % 4] * 8) + Math.abs(pz + DZ[(face + 1) % 4] * 8) > Math.abs(px) + Math.abs(pz) ? 1 : 3)) % 4;
        this.sideRoom(px, pz, side, which);

        fill(sx - 2, HALLS, sz - 2, sx + 2, floor - 1, sz + 2, PACKED);
        fill(sx - 1, HALLS + 1, sz - 1, sx + 1, floor + 1, sz + 1, AIR);
        // Open again to the hall.
        fill(sx - 1 + DX[face], HALLS + 1, sz - 1 + DZ[face], sx + 1 + DX[face], HALLS + 4, sz + 1 + DZ[face], AIR);
        int back = (face + 2) % 4, lx = sx + DX[back], lz = sz + DZ[back];
        for (int k = HALLS + 1; k <= floor; k++) {
            this.set(lx + DX[back], k, lz + DZ[back], WHITE);
            this.set(lx, k, lz, LADDER + face);
        }
        // A kerb about the hole, open on the ladder's side, and a light at its foot.
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != 2) continue;
                this.set(sx + x, floor, sz + z, WHITE);
                boolean open = x * DX[back] + z * DZ[back] == 2 && Math.abs(x * DZ[back] + z * DX[back]) <= 1;
                if (!open) this.set(sx + x, floor + 1, sz + z, SLAB);
                else this.set(sx + x, floor + 1, sz + z, AIR);
            }
        }
        this.set(sx, HALLS, sz, GLOW);
    }

    private void hallway(int x0, int z0, int x1, int z1) {
        int dx = Integer.signum(x1 - x0), dz = Integer.signum(z1 - z0), n = Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0));
        for (int i = -2; i <= n + 2; i++) {
            int x = x0 + dx * i, z = z0 + dz * i;
            if (n == 0) return;
            boolean rib = Math.floorMod(x * dx + z * dz, 5) == 0;
            for (int s = -3; s <= 3; s++) {
                for (int k = HALLS; k <= HALLS + 6; k++) {
                    int px = x + dz * s, pz = z + dx * s;
                    if (Math.hypot(px, pz) < 12.5) continue;      // the Heart is there already
                    int up = k - HALLS;
                    boolean hollow = Math.abs(s) <= 2 && up >= 1 && up <= (Math.abs(s) == 2 ? 4 : 5);
                    if (hollow) {
                        if (i < 0 || i > n) {
                            if (Math.max(Math.abs(px - x0), Math.abs(pz - z0)) > 2 && Math.max(Math.abs(px - x1), Math.abs(pz - z1)) > 2) continue;
                        }
                        this.set(px, k, pz, rib && (Math.abs(s) == 2 || up == 5) ? WHITE : AIR);
                    } else if (this.get(px, k, pz) != AIR) {
                        this.set(px, k, pz, up == 0 ? (s == 0 ? BLUE : PACKED) : rib ? (up == 2 && this.hash(px, k, pz, 17) < 0.6 ? GLOW : WHITE) : this.hash(px, k, pz, 18) < 0.3 ? ICE : PACKED);
                    }
                }
            }
        }
        // Through the Heart's wall.
        if (x1 == 0 && z1 == 0) {
            for (int i = 0; i <= n; i++) {
                int x = x0 + dx * i, z = z0 + dz * i;
                double d = Math.hypot(x, z);
                if (d > 16 || d < 11) continue;
                for (int s = -2; s <= 2; s++) for (int k = 1; k <= 4; k++) this.set(x + dz * s, HALLS + k, z + dx * s, Math.abs(s) == 2 || k == 4 ? WHITE : AIR);
            }
        }
    }

    private void sideRoom(int x, int z, int side, int which) {
        int cx = x + DX[side] * 7, cz = z + DZ[side] * 7;
        for (int a = -4; a <= 4; a++) {
            for (int b = -4; b <= 4; b++) {
                for (int k = 0; k <= 6; k++) {
                    boolean wall = Math.max(Math.abs(a), Math.abs(b)) == 4 || k == 0 || k == 6;
                    if (wall && this.get(cx + a, HALLS + k, cz + b) == AIR) continue;
                    this.set(cx + a, HALLS + k, cz + b, !wall ? AIR : k == 0 && (a + b & 1) == 0 ? WHITE : this.hash(cx + a, k, cz + b, 19) < 0.35 ? WHITE : PACKED);
                }
            }
        }
        for (int i = 2; i <= 4; i++) for (int s = -1; s <= 1; s++) for (int k = 1; k <= 3; k++)
            this.set(x + DX[side] * i + DZ[side] * s, HALLS + k, z + DZ[side] * i + DX[side] * s, AIR);
        // Shelves of ice in the corners, a light in the roof, and the chests on the far wall.
        for (int a : new int[] {-3, 3}) for (int b : new int[] {-3, 3}) fill(cx + a, HALLS + 1, cz + b, cx + a, HALLS + 5, cz + b, this.hash(cx + a, 0, cz + b, 20) < 0.5 ? ICE : WHITE);
        this.set(cx, HALLS + 6, cz, GLOW);
        int in = (side + 2) % 4;
        for (int s : which == 1 ? new int[] {-1, 1} : new int[] {0}) {
            this.chest(cx + DX[side] * 3 + DZ[side] * s, HALLS + 1, cz + DZ[side] * 3 + DX[side] * s, in, which == 1 ? 0 : 1);
        }
        this.places.add(new int[] {cx, HALLS + 1, cz, 3});
    }

    private void chest(int x, int y, int z, int facing, int loot) {
        this.set(x, y, z, AIR);
        this.chests.add(new Chest(x, y, z, facing, loot));
    }

    // ------------------------------------------------------------------ the Spire

    /** The way from a hill to the lake, of the four. */
    private int toLake(Hill h) {
        if (Math.abs(h.x) >= Math.abs(h.z)) return h.x > 0 ? 1 : 3;
        return h.z > 0 ? 2 : 0;
    }

    /** A round tower: pillars of white stone with ice between, a gallery at each floor and a tall white cap. Returns the top of its walls. */
    private void tower(int cx, int cz, int base, int r, int storeys, int storey, int cap, int door) {
        int high = base + storeys * storey;
        for (int x = -r - 2; x <= r + 2; x++) {
            for (int z = -r - 2; z <= r + 2; z++) {
                double d = Math.hypot(x, z);
                double turn = Math.atan2(z, x) / (Math.PI * 2) * (r > 4 ? 8 : 4);
                boolean pillar = Math.abs(turn - Math.round(turn)) < (r > 4 ? 0.13 : 0.2);
                // Down into the ground.
                if (d <= r + 0.4) for (int k = base - 1; k > base - 8 && this.get(cx + x, k, cz + z) <= AIR; k--) this.set(cx + x, k, cz + z, WHITE);
                for (int k = base; k <= high; k++) {
                    int up = Math.floorMod(k - base, storey);
                    boolean floor = up == 0;
                    if (d <= r + 0.4 && d > r - 0.6) {
                        boolean window = r > 4 && !pillar && up >= 3 && up <= storey - 3;
                        this.set(cx + x, k, cz + z, floor || pillar ? WHITE : window ? GLASS : this.hash(cx + x, k, cz + z, 21) < 0.3 ? ICE : PACKED);
                    } else if (d < r) {
                        this.set(cx + x, k, cz + z, floor ? (d < 1.2 && k > base ? GLOW : PACKED) : AIR);
                    } else if (d <= r + 1.5 && k > base && (floor || up == storey - 1 && pillar)) {
                        // The gallery, with icicles from its edge.
                        this.set(cx + x, k, cz + z, WHITE);
                        if (floor && this.hash(cx + x, k, cz + z, 22) < 0.3 && d > r + 0.8) this.set(cx + x, k - 1, cz + z, ICE);
                    }
                }
                for (int k = 0; k <= cap; k++) {
                    double w = (r + 1.3) * Math.pow(1 - k / (double) cap, 1.35) + (k < cap ? 0.35 : 0);
                    if (d > w || k == 0 && d > r + 1.5) continue;
                    boolean shell = d > w - 1.3 || k > cap - 4;
                    this.set(cx + x, high + 1 + k, cz + z, !shell ? AIR : Math.floorMod(k, 5) == 4 ? PACKED : WHITE);
                }
            }
        }
        for (int k = 0; k < 3; k++) this.set(cx, high + cap + k, cz, k == 2 ? ICE : PACKED);
        if (door < 0) return;
        // The door, two high arches wide open.
        for (int i = r - 1; i <= r + 2; i++) {
            for (int s = -2; s <= 2; s++) {
                for (int k = 1; k <= 5; k++) {
                    boolean gap = Math.abs(s) <= 1 && k <= 4;
                    int px = cx + DX[door] * i + DZ[door] * s, pz = cz + DZ[door] * i + DX[door] * s;
                    if (gap) this.set(px, base + k, pz, AIR);
                    else if (i == r || i == r + 1) this.set(px, base + k, pz, WHITE);
                }
                this.set(cx + DX[door] * i + DZ[door] * s, base, cz + DZ[door] * i + DX[door] * s, WHITE);
            }
        }
    }

    private int spire(Hill h) {
        int cx = h.x, cz = h.z, base = h.height, door = this.toLake(h), storey = 10, storeys = 4;
        this.clearAbove(cx, cz, 16, base);
        this.tower(cx, cz, base, 7, storeys, storey, 23, door);
        // Its crown of lesser towers, tied to it by flying arches.
        double from = Math.atan2(DZ[door], DX[door]) + Math.PI / 7;
        for (int i = 0; i < 7; i++) {
            double a = from + Math.PI * 2 * i / 7;
            int r = i % 2 == 0 ? 2 : 3;
            int tx = cx + (int) Math.round(Math.cos(a) * 13), tz = cz + (int) Math.round(Math.sin(a) * 13);
            int floors = 2 + (int) (this.hash(i, 0, 0, 23) * 3);
            this.tower(tx, tz, base, r, floors, 7, 14 + (int) (this.hash(i, 1, 0, 23) * 6), -1);
            int from2 = base + floors * 7 - 2;
            for (int s = 0; s <= 7; s++) {
                int x = cx + (int) Math.round(Math.cos(a) * (13 - r - s * (6.0 - r) / 7)), z = cz + (int) Math.round(Math.sin(a) * (13 - r - s * (6.0 - r) / 7));
                if (Math.hypot(x - cx, z - cz) < 7.6) continue;
                int y = from2 + (int) Math.round(s * 0.7);
                this.set(x, y, z, WHITE);
                this.set(x, y - 1, z, this.hash(x, y, z, 24) < 0.5 ? ICE : WHITE);
            }
        }
        // A ladder up through every floor, by the wall across from the door.
        int back = (door + 2) % 4, lx = cx + DX[back] * 5 + DZ[back] * 2, lz = cz + DZ[back] * 5 + DX[back] * 2;
        for (int k = base + 1; k <= base + storeys * storey; k++) {
            for (int i = 1; i <= 1; i++) this.set(lx + DX[back], k, lz + DZ[back], WHITE);
            this.set(lx, k, lz, LADDER + door);
        }
        // What is on the floors: a frozen library, and at the top the best of it.
        for (int f = 1; f < storeys; f++) {
            int y = base + f * storey;
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 4 + Math.PI / 2 * i;
                int x = cx + (int) Math.round(Math.cos(a) * 4.6), z = cz + (int) Math.round(Math.sin(a) * 4.6);
                if (Math.abs(x - lx) + Math.abs(z - lz) < 3) continue;
                fill(x, y + 1, z, x, y + 3 + (int) (this.hash(x, y, z, 25) * 3), z, this.hash(x, y, z, 26) < 0.5 ? ICE : BLUE);
            }
            if (f % 2 == 1) this.chest(cx + DX[door] * 5, y + 1, cz + DZ[door] * 5, back, f == 1 ? 1 : 2);
            this.places.add(new int[] {cx, y + 1, cz, 5});
        }
        this.places.add(new int[] {cx, base + 1, cz, 5});
        this.doors.add(new int[] {cx + DX[door] * 9, base + 1, cz + DZ[door] * 9});
        return base;
    }

    // ------------------------------------------------------------------ the Frost Hall

    private int hall(Hill h) {
        int cx = h.x, cz = h.z, base = h.height + 2, door = this.toLake(h);
        this.clearAbove(cx, cz, 18, h.height);
        // Along: the way across the door; deep: toward it.
        int ax = Math.abs(DZ[door]), az = Math.abs(DX[door]);
        // The platform, stepped, with stairs before the door.
        this.block(cx, cz, ax, az, 14, 10, h.height - 6, h.height + 1, WHITE);
        this.block(cx, cz, ax, az, 14, 10, base, base, PACKED);
        for (int a = -14; a <= 14; a++) for (int b = -10; b <= 10; b++) if (Math.abs(a) == 14 || Math.abs(b) == 10) this.set(cx + ax * a + az * b, base, cz + az * a + ax * b, WHITE);
        for (int s = -3; s <= 3; s++) {
            for (int i = 0; i < 2; i++) {
                int x = cx + DX[door] * (11 + i) + ax * s, z = cz + DZ[door] * (11 + i) + az * s;
                for (int k = h.height - 5; k <= h.height - i + 1; k++) this.set(x, k, z, WHITE);
                this.set(x, base - i, z, STAIR + (door + 2) % 4);
                for (int k = 1; k <= 4; k++) this.set(x, base - i + k, z, NONE);
            }
        }
        // Three tiers: pillars and walls of ice under wide roofs whose corners turn up.
        int[][] tiers = {{12, 8, 9}, {8, 5, 7}, {4, 3, 6}};
        int y = base;
        for (int t = 0; t < 3; t++) {
            int A = tiers[t][0], B = tiers[t][1], high = tiers[t][2];
            for (int a = -A; a <= A; a++) {
                for (int b = -B; b <= B; b++) {
                    int x = cx + ax * a + az * b, z = cz + az * a + ax * b;
                    boolean pa = Math.abs(a) == A, pb = Math.abs(b) == B;
                    for (int k = 1; k <= high; k++) {
                        if (!pa && !pb) {
                            this.set(x, y + k, z, AIR);
                            continue;
                        }
                        boolean pillar = pa && pb || pb && Math.floorMod(a, 4) == 0 || pa && Math.floorMod(b, 4) == 0;
                        this.set(x, y + k, z, pillar || k == high ? WHITE : t == 0 ? (k == 1 ? PACKED : k > high - 3 ? ICE : GLASS) : k == 1 ? WHITE : AIR);
                    }
                }
            }
            // The roof: broad, thin, clear at its edge.
            int over = 4 - t;
            for (int a = -A - over; a <= A + over; a++) {
                for (int b = -B - over; b <= B + over; b++) {
                    int x = cx + ax * a + az * b, z = cz + az * a + ax * b;
                    int ea = Math.abs(a) - A, eb = Math.abs(b) - B;
                    int lift = Math.max(0, Math.min(ea, eb)) * 2 / 3 + (Math.max(ea, eb) == over ? 1 : 0);
                    boolean edge = Math.max(ea, eb) >= over - 1;
                    boolean hole = t < 2 && Math.abs(a) < tiers[t + 1][0] && Math.abs(b) < tiers[t + 1][1] && t == 1;
                    if (hole) continue;
                    this.set(x, y + high + 1 + lift, z, edge ? ICE : Math.floorMod(a, 4) == 0 || Math.floorMod(b, 4) == 0 ? WHITE : PACKED);
                    if (edge && lift > 0 && Math.max(ea, eb) == over) this.set(x, y + high + lift, z, ICE);
                }
            }
            y += high + 1;
        }
        for (int k = 1; k <= 5; k++) this.set(cx, y + k, cz, k == 5 ? ICE : WHITE);
        // The door, and one across from it on the far side.
        for (int way : new int[] {1, -1}) for (int s = -1; s <= 1; s++) for (int k = 1; k <= 4; k++)
            this.set(cx + DX[door] * 8 * way + ax * s, base + k, cz + DZ[door] * 8 * way + az * s, AIR);
        // Inside: two rows of ice pillars, long tables, lights in the pillars' heads, and a way up to the loft.
        for (int a = -8; a <= 8; a += 4) {
            for (int b : new int[] {-4, 4}) {
                int x = cx + ax * a + az * b, z = cz + az * a + ax * b;
                fill(x, base + 1, z, x, base + 9, z, ICE);
                this.set(x, base + 1, z, WHITE);
                this.set(x, base + 8, z, GLOW);
            }
        }
        for (int way : new int[] {-1, 1}) {
            for (int a = 4; a <= 9; a++) this.set(cx + ax * a * way, base + 1, cz + az * a * way, a == 4 || a == 9 ? WHITE : SLAB);
            // The chest at the head of each table, facing it.
            int facing = 0;
            for (int i = 0; i < 4; i++) if (DX[i] == -ax * way && DZ[i] == -az * way) facing = i;
            this.chest(cx + ax * 11 * way, base + 1, cz + az * 11 * way, facing, 0);
        }
        int lx = cx + ax * -7 + az * 7, lz = cz + az * -7 + ax * 7;
        // By the wall that isn't the door's: b = +7 or -7 both have a wall behind; the ladder faces inward.
        int in = 0;
        for (int i = 0; i < 4; i++) if (DX[i] == -az && DZ[i] == -ax) in = i;
        for (int k = 1; k <= 10; k++) {
            this.set(lx - DX[in], base + k, lz - DZ[in], WHITE);
            this.set(lx, base + k, lz, LADDER + in);
        }
        for (int k = 11; k <= 12; k++) this.set(lx, base + k, lz, NONE);
        // From the roof into the loft.
        for (int k = 1; k <= 3; k++) for (int s = -1; s <= 1; s++) this.set(cx + az * 5 + ax * s, base + 10 + k, cz + ax * 5 + az * s, AIR);
        this.chest(cx + ax * 6, base + 11, cz + az * 6, this.facing(-ax, -az), 1);
        this.places.add(new int[] {cx, base + 1, cz, 9});
        this.places.add(new int[] {cx, base + 11, cz, 6});
        this.doors.add(new int[] {cx + DX[door] * 14, h.height + 1, cz + DZ[door] * 14});
        return base;
    }

    private int facing(int dx, int dz) {
        for (int i = 0; i < 4; i++) if (DX[i] == dx && DZ[i] == dz) return i;
        return 0;
    }

    private void block(int cx, int cz, int ax, int az, int A, int B, int y0, int y1, int b) {
        for (int a = -A; a <= A; a++) for (int c = -B; c <= B; c++) for (int k = y0; k <= y1; k++) this.set(cx + ax * a + az * c, k, cz + az * a + ax * c, b);
    }

    // ------------------------------------------------------------------ the Ring

    private int ring(Hill h) {
        int cx = h.x, cz = h.z, base = h.height + 3;
        this.clearAbove(cx, cz, 17, h.height);
        for (int x = -17; x <= 17; x++) {
            for (int z = -17; z <= 17; z++) {
                double d = Math.hypot(x, z);
                int px = cx + x, pz = cz + z;
                // Steps all round it.
                for (int s = 0; s < 3; s++) if (d <= 16.4 - s * 1.2) for (int k = h.height - 5; k <= h.height + 1 + s; k++) this.set(px, k, pz, WHITE);
                if (d < 12.5) this.set(px, base, pz, Math.floorMod((int) Math.round(d), 4) == 0 ? BLUE : d < 8 ? PACKED : WHITE);
                // The two crowns: heavy white rings, broken along the top, hung with icicles.
                this.crown(px, pz, d, 11.5, base + 15, 3, 27);
                this.crown(px, pz, d, 8.5, base + 27, 3, 28);
            }
        }
        for (int i = 0; i < 14; i++) this.column(cx, cz, 11.5, Math.PI * 2 * (i + 0.5) / 14, base + 1, base + 14, true);
        for (int i = 0; i < 10; i++) this.column(cx, cz, 8.5, Math.PI * 2 * i / 10, base + 18, base + 26, false);
        // Between the crowns: a ring to stand the upper columns on.
        for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) {
            double d = Math.hypot(x, z);
            if (d >= 6.5 && d <= 11) this.set(cx + x, base + 17, cz + z, d < 7.5 ? ICE : WHITE);
        }
        // Four braziers of cold light, and the chests between them.
        for (int i = 0; i < 4; i++) {
            int x = cx + (DX[i] + DZ[i]) * 5, z = cz + (DZ[i] - DX[i]) * 5;
            this.set(x, base + 1, z, WHITE);
            this.set(x, base + 2, z, GLOW);
            this.set(x, base + 3, z, ICE);
        }
        int door = this.toLake(h), side = (door + 1) % 4;
        this.chest(cx + DX[side] * 8, base + 1, cz + DZ[side] * 8, (side + 2) % 4, 0);
        this.chest(cx - DX[side] * 8, base + 1, cz - DZ[side] * 8, side, 1);
        this.places.add(new int[] {cx, base + 1, cz, 9});
        this.doors.add(new int[] {cx + DX[door] * 18, h.height + 1, cz + DZ[door] * 18});
        return base;
    }

    private void crown(int x, int z, double d, double r, int y, int high, int k) {
        double off = Math.abs(d - r);
        if (off > 2.6) return;
        for (int i = 0; i < high; i++) if (off <= 1.2 + i * 0.6) this.set(x, y + i, z, WHITE);
        if (this.hash(x, 0, z, k) < 0.42) this.set(x, y + high, z, WHITE);
        if (this.hash(x, 1, z, k) < 0.15) this.set(x, y + high + 1, z, this.get(x, y + high, z) == WHITE ? WHITE : NONE);
        if (off > 1.6 && this.hash(x, 2, z, k) < 0.4) for (int i = 1; i <= 1 + (int) (this.hash(x, 3, z, k) * 3); i++) if (this.get(x, y + high - 1, z) == WHITE) this.set(x, y + high - 1 - i, z, i == 1 ? WHITE : ICE);
    }

    private void column(int cx, int cz, double r, double a, int y0, int y1, boolean thick) {
        int x = cx + (int) Math.round(Math.cos(a) * r), z = cz + (int) Math.round(Math.sin(a) * r);
        for (int k = y0; k <= y1; k++) {
            boolean foot = k == y0 || k == y1;
            for (int i = 0; i < (thick ? 4 : 1); i++) {
                int px = x + (i & 1), pz = z + (i >> 1);
                this.set(px, k, pz, foot ? WHITE : this.hash(px, k, pz, 29) < 0.3 ? ICE : PACKED);
            }
        }
    }

    /** Open sky over a building's plot (nothing of the slope left on it). */
    private void clearAbove(int cx, int cz, int r, int floor) {
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (Math.hypot(x, z) <= r)
            for (int k = floor + 1; k < floor + 12; k++) this.set(cx + x, k, cz + z, NONE);
    }

    // ------------------------------------------------------------------ shards, trees, drifts

    private boolean free(double x, double z, double room) {
        return this.spire.dist(x, z) > 18 + room && this.hall.dist(x, z) > 19 + room && this.ring.dist(x, z) > 18 + room && Math.hypot(x, z) > LAKE_R + 3 + room;
    }

    /** A leaning blade of ice. lean: how far it goes sideways for each block up. */
    private void spike(int x, int y, int z, double way, double lean, int len, double wide) {
        double norm = Math.sqrt(1 + lean * lean);
        for (double s = -5; s <= len; s += 0.5) {
            double cx = x + Math.cos(way) * lean / norm * s, cy = y + s / norm, cz = z + Math.sin(way) * lean / norm * s;
            double w = wide * Math.pow(1 - Math.max(0, s) / (len + 1), 0.8);
            int r = (int) Math.ceil(w);
            for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) for (int k = -r; k <= r; k++) {
                if (Math.abs(i) + Math.abs(j) + Math.abs(k) * 0.7 > w + 0.3) continue;
                int px = (int) Math.round(cx + i), py = (int) Math.round(cy + k), pz = (int) Math.round(cz + j);
                byte was = this.get(px, py, pz);
                if (was == NONE || was == SNOW && s > 0) this.set(px, py, pz, Math.abs(i) + Math.abs(j) > w - 0.8 && this.hash(px, py, pz, 30) < 0.4 ? ICE : PACKED);
            }
        }
    }

    private void shards() {
        int groups = 9 + this.random.nextInt(4);
        for (int g = 0; g < groups; g++) {
            double angle = Math.PI * 2 * (g + this.random.nextDouble() * 0.7) / groups;
            double out = this.rim(angle) - 5 - this.random.nextInt(5);
            for (int i = 0; i < 1 + this.random.nextInt(3); i++) {
                double a = angle + (this.random.nextDouble() - 0.5) * 0.22, d = out - this.random.nextInt(4);
                int x = (int) Math.round(Math.cos(a) * d), z = (int) Math.round(Math.sin(a) * d);
                if (this.top(x, z) < 0 || !this.free(x, z, -3)) continue;
                int len = 11 + this.random.nextInt(20);
                double lean = 0.45 + this.random.nextDouble() * 0.75;
                // Not past the edge of what there is room for.
                double reach = d + len * lean / Math.sqrt(1 + lean * lean);
                if (reach > HALF - 3) len = (int) (len * 0.6);
                this.spike(x, this.top(x, z), z, a + (this.random.nextDouble() - 0.5) * 0.5, lean, len, 1.6 + len * 0.055);
            }
        }
        for (int i = 0; i < 5; i++) {
            double a = this.random.nextDouble() * Math.PI * 2, d = 18 + this.random.nextInt(26);
            int x = (int) Math.round(Math.cos(a) * d), z = (int) Math.round(Math.sin(a) * d);
            if (this.top(x, z) > 0 && this.free(x, z, 1)) this.spike(x, this.top(x, z), z, this.random.nextDouble() * 6.28, 0.3, 6 + this.random.nextInt(8), 1.5);
        }
    }

    private void trees() {
        List<int[]> there = new ArrayList<>();
        for (int i = 0; i < 700 && there.size() < 46; i++) {
            double a = this.random.nextDouble() * Math.PI * 2, d = 15 + this.random.nextDouble() * 44;
            int x = (int) Math.round(Math.cos(a) * d), z = (int) Math.round(Math.sin(a) * d), y = this.top(x, z);
            if (y < 0 || !this.free(x, z, 0) || this.get(x, y, z) != SNOW || this.get(x, y + 1, z) != NONE) continue;
            if (there.stream().anyMatch(t -> Math.hypot(t[0] - x, t[1] - z) < 4.2)) continue;
            there.add(new int[] {x, z});
            int trunk = 2 + this.random.nextInt(2), crown = 6 + this.random.nextInt(8);
            for (int k = 1; k <= trunk + crown - 2; k++) this.leaf(x, y + k, z, PACKED);
            for (int k = 0; k < crown; k++) {
                // Skirts: wide, then drawn in, again and again up to the tip.
                double w = (1 - k / (double) crown) * 3.4 * (k % 3 == 0 ? 1 : k % 3 == 1 ? 0.72 : 0.45) + 0.35;
                int r = (int) Math.ceil(w);
                for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                    double e = Math.hypot(dx, dz);
                    if (e > w || e == 0 && k < crown - 2) continue;
                    this.leaf(x + dx, y + trunk + k, z + dz, this.hash(x + dx, y + k, z + dz, 31) < 0.62 ? SNOW : ICE);
                }
            }
            this.leaf(x, y + trunk + crown, z, ICE);
        }
    }

    private void leaf(int x, int y, int z, int b) {
        if (this.get(x, y, z) == NONE) this.set(x, y, z, b);
    }

    /** Loose snow lying on what can hold it, deeper in the lee of things. */
    private void drifts() {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                for (int y = HEIGHT - 2; y > 0; y--) {
                    byte b = this.get(x, y, z);
                    if (b == NONE) continue;
                    if ((b == SNOW || b == WHITE) && this.hash(x, y, z, 32) < 0.7) {
                        int walls = 0;
                        for (int i = 0; i < 4; i++) if (this.solid(x + DX[i], y + 1, z + DZ[i])) walls++;
                        this.set(x, y + 1, z, DRIFT + Math.min(2, walls));
                    }
                    break;
                }
            }
        }
    }
}
