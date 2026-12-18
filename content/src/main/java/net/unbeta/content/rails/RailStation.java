package net.unbeta.content.rails;

import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CropBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.FurnaceBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.SignBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.text.Text;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.unbeta.content.village.StructureBlocks;

/**
 * A train station, built around a junction of the rail network (a first design).
 *
 * <p>The ground is levelled 20 blocks each way along the main track. On one side of the track: a long platform
 * under a wooden canopy, with the station house (a chest of travellers' goods inside) and a three-storey
 * apartment house opening straight onto it: one home on each floor, where a village would have three houses.
 * Nobody lives there: Unbeta has no villagers. On the other side: a short platform, a well, a wheat field and lamp posts. Signs on the platform
 * give the station's name. About 1 in 7 was abandoned long ago: mossy, holed, dark, its windows out, cobwebs in
 * every room, and its signs say Closed. Half the stations have two chunks already sullied: a zombie waiting in each.
 *
 * <p>Laid out along the main track ("u", toward the east) and across it ("v", toward the south), heights counted
 * from the rails; where the main track runs north-south instead, everything is turned to match.
 */
final class RailStation {

    private RailStation() {}

    public static final Identifier LOOT = new Identifier("unbeta-content", "chests/train_station");
    /** The top-floor tenant's chest: better things, and a cart part. */
    public static final Identifier LOOT_EXTRA = new Identifier("unbeta-content", "chests/train_station_apartment");
    private static final int EXTRA_CHEST_CHANCE = 25;
    /** Out of 100 lamp post places, how many have one. */
    private static final int LAMP_CHANCE = 40;
    /** Out of 100 stations, how many have two chunks already sullied (a zombie waiting in each). */
    private static final int SULLIED_CHANCE = 50;

    /** Chunks to sully, made while the world is being made and handed to the server's own thread to note. */
    static final java.util.concurrent.ConcurrentLinkedQueue<Object[]> SULLY = new java.util.concurrent.ConcurrentLinkedQueue<>();

    private static final int REACH = RailPlan.STATION_REACH;
    private static final int NORTH_EDGE = -17, SOUTH_EDGE = 15;

    private static final String[] FIRST = {"Oak", "Stone", "Red", "Mill", "Ash", "Black", "Green", "Iron", "Cold", "High",
            "Low", "Salt", "Elm", "Fox", "Crow", "Dun", "Marl", "Wex", "Bram", "Holl", "Pine", "Clay", "Gold", "Sand"};
    private static final String[] LAST = {"field", "ford", "ton", "wick", "bury", "dale", "mere", "stead", "combe", "gate",
            "well", "bridge", "holt", "cross", "haven", "moor", "wood", "ridge"};

    /** The station's name, from its place alone. */
    static String name(RailPlan.Node node) {
        int a = (int) Math.floorMod(node.seed >>> 8, FIRST.length), b = (int) Math.floorMod(node.seed >>> 24, LAST.length);
        return FIRST[a] + LAST[b];
    }

    /** Out of 100 stations, how many were abandoned long ago (as some villages are). */
    private static final int ABANDONED_CHANCE = 15;
    private static final boolean ALL_ABANDONED = Boolean.getBoolean("unbeta.rails.allAbandoned");

    /** True for a station long abandoned: mossy, holed, dark, its windows out and cobwebs everywhere. */
    static boolean abandoned(RailPlan.Node node) {
        // (-Dunbeta.rails.allAbandoned=true, a test aid: every station is.)
        return ALL_ABANDONED || RailPlan.pointHash(node.seed, 0, 31) < ABANDONED_CHANCE;
    }

    static String kind(RailPlan.Node node) {
        if (abandoned(node)) return "Closed";
        int count = node.count();
        return count >= 3 ? "Junction" : count == 1 ? "Terminus" : "Station";
    }

    static void build(RailPen pen, RailPlan.Node node) {
        if (!pen.near(node.x, node.z, REACH + 1)) return;
        new Build(pen, node).run();
    }

    private static final class Build {
        final RailPen pen;
        final RailPlan.Node node;
        final boolean turned;
        /** A side line crosses the main track on the north (v below 0) or south side. */
        final boolean crossNorth, crossSouth;

        /** Long abandoned (see abandoned()). */
        final boolean old;

        Build(RailPen pen, RailPlan.Node node) {
            this.pen = pen;
            this.node = node;
            this.old = abandoned(node);
            this.turned = !node.alongX;
            this.crossNorth = node.alongX && node.sides[RailPlan.N];
            this.crossSouth = node.alongX && node.sides[RailPlan.S];
        }

        int wx(int u, int v) {
            return this.node.x + (this.turned ? v : u);
        }

        int wz(int u, int v) {
            return this.node.z + (this.turned ? u : v);
        }

        boolean in(int u, int v) {
            return this.pen.in(this.wx(u, v), this.wz(u, v));
        }

        BlockState turn(BlockState state) {
            return this.turned ? state.mirror(BlockMirror.LEFT_RIGHT).rotate(BlockRotation.CLOCKWISE_90) : state;
        }

        /** A hashed number from 0 to 99 for a place and a purpose. */
        int roll(int u, int y, int v, int salt) {
            return RailPlan.pointHash(this.node.seed, (u * 131 + y) * 131 + v, salt);
        }

        /** Puts a block (the nearest Unbeta block, where it is not one), turned to the station's lie. */
        void put(int u, int y, int v, BlockState state) {
            if (!this.in(u, v)) return;
            if (this.old && y >= 0) state = this.decay(u, y, v, state);
            if (state == null) return;
            // The swap answers null for a block that is fine as it is, air for one to leave out.
            BlockState swapped = StructureBlocks.swap(state);
            BlockState use = swapped == null ? state : swapped;
            if (use.isAir()) return;
            this.pen.set(this.wx(u, v), this.node.y + y, this.wz(u, v), this.turn(use));
        }

        /** What time has left of a block in an abandoned station: null where it is gone. */
        BlockState decay(int u, int y, int v, BlockState state) {
            int r = this.roll(u, y, v, 21);
            if (state.isOf(Blocks.COBBLESTONE)) return r < 45 ? Blocks.MOSSY_COBBLESTONE.getDefaultState() : state;
            if (state.isOf(Blocks.GLASS_PANE)) return r < 65 ? null : state;
            if (state.isOf(Blocks.OAK_PLANKS)) return r < 9 ? null : state;
            if (state.isOf(Blocks.OAK_SLAB) || state.isOf(Blocks.OAK_STAIRS)) return r < 12 ? null : state;
            if (state.isOf(Blocks.OAK_FENCE)) return r < 15 ? null : state;
            if (state.isOf(Blocks.WHEAT)) return r < 75 ? null : state.with(CropBlock.AGE, r % 2);
            if (state.isOf(Blocks.FARMLAND)) return r < 50 ? Blocks.COARSE_DIRT.getDefaultState() : state;
            if (state.isOf(Blocks.RED_BED)) return null;
            return state;
        }

        void air(int u, int y, int v) {
            if (this.in(u, v)) this.pen.set(this.wx(u, v), this.node.y + y, this.wz(u, v), Blocks.AIR.getDefaultState());
        }

        void fill(int u0, int y0, int v0, int u1, int y1, int v1, BlockState state) {
            for (int u = u0; u <= u1; u++) {
                for (int v = v0; v <= v1; v++) {
                    if (!this.in(u, v)) continue;
                    for (int y = y0; y <= y1; y++) this.put(u, y, v, state);
                }
            }
        }

        BlockPos pos(int u, int y, int v) {
            return new BlockPos(this.wx(u, v), this.node.y + y, this.wz(u, v));
        }

        boolean track(int u, int v) {
            if (Math.abs(v) <= 1) return true;
            if (Math.abs(u) <= 1) return v < 0 ? this.crossNorth : this.crossSouth;
            return false;
        }

        void run() {
            this.ground();
            this.platforms();
            this.stationHouse();
            this.apartments();
            this.yard();
            if (this.old) this.cobwebs();
            this.sully();
        }

        /**
         * Half the stations have two of their chunks sullied: a zombie waiting to rise in each when someone comes.
         * Noted once, by the chunk the junction is in.
         */
        void sully() {
            if (!this.pen.in(this.node.x, this.node.z) || this.roll(0, 0, 0, 37) >= SULLIED_CHANCE) return;
            var key = this.pen.world.toServerWorld().getRegistryKey();
            net.minecraft.util.math.ChunkPos a = new net.minecraft.util.math.ChunkPos(this.node.x >> 4, this.node.z >> 4);
            net.minecraft.util.math.ChunkPos b = new net.minecraft.util.math.ChunkPos(this.wx(-10, -7) >> 4, this.wz(-10, -7) >> 4);
            if (b.equals(a)) b = new net.minecraft.util.math.ChunkPos(this.wx(10, -7) >> 4, this.wz(10, -7) >> 4);
            if (b.equals(a)) b = new net.minecraft.util.math.ChunkPos(this.wx(18, 8) >> 4, this.wz(18, 8) >> 4);
            SULLY.add(new Object[] {key, a});
            if (!b.equals(a)) SULLY.add(new Object[] {key, b});
        }

        /** An abandoned station: cobwebs in the corners of every room and up under the canopy. */
        void cobwebs() {
            BlockState web = Blocks.COBWEB.getDefaultState();
            // The station house, each floor of the apartments, and the canopy (not over the track).
            int[][] rooms = {{5, 11, -9, -5, 1, 3}, {-12, -8, -9, -5, 1, 3}, {-12, -8, -9, -5, 5, 7}, {-12, -8, -9, -5, 9, 11},
                    {-15, 15, -3, -2, 3, 3}};
            for (int[] r : rooms) {
                for (int u = r[0]; u <= r[1]; u++) {
                    for (int v = r[2]; v <= r[3]; v++) {
                        for (int y = r[4]; y <= r[5]; y++) {
                            if (!this.in(u, v)) continue;
                            int x = this.wx(u, v), z = this.wz(u, v);
                            if (!this.pen.get(x, this.node.y + y, z).isAir()) continue;
                            // More near the walls and ceiling.
                            int walls = 0;
                            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}}) {
                                int nu = u + d[0], nv = v + d[2], ny = y + d[1];
                                if (this.in(nu, nv) && this.pen.solid(this.wx(nu, nv), this.node.y + ny, this.wz(nu, nv))) walls++;
                            }
                            if (this.roll(u, y, v, 23) < 4 + walls * 9) this.pen.set(x, this.node.y + y, z, web);
                        }
                    }
                }
            }
        }

        // ---- The ground: level, with a bed of gravel under the tracks. ----
        void ground() {
            BlockState grass = Blocks.GRASS_BLOCK.getDefaultState(), gravel = Blocks.GRAVEL.getDefaultState();
            BlockState stone = Blocks.COBBLESTONE.getDefaultState();
            for (int u = -REACH; u <= REACH; u++) {
                for (int v = NORTH_EDGE; v <= SOUTH_EDGE; v++) {
                    if (!this.in(u, v)) continue;
                    int x = this.wx(u, v), z = this.wz(u, v), y = this.node.y;
                    for (int oy = 30; oy >= 0; oy--) {
                        BlockState state = this.pen.get(x, y + oy, z);
                        if (state.isAir() || RailPen.structural(state)) continue;
                        // Hills go up to 14 blocks over the rails; trees, all the way.
                        if (oy <= 14 || state.isIn(net.minecraft.registry.tag.BlockTags.LEAVES) || state.isIn(net.minecraft.registry.tag.BlockTags.LOGS)) {
                            this.pen.set(x, y + oy, z, Blocks.AIR.getDefaultState());
                        }
                    }
                    this.pen.set(x, y - 1, z, this.track(u, v) ? gravel : grass);
                    for (int oy = 2; oy <= 14; oy++) {
                        if (this.pen.solid(x, y - oy, z)) break;
                        this.pen.set(x, y - oy, z, stone);
                    }
                }
            }
        }

        // ---- Platforms, the canopy, benches, name signs. ----
        void platforms() {
            BlockState planks = Blocks.OAK_PLANKS.getDefaultState();
            for (int u = -15; u <= 15; u++) {
                boolean rails = Math.abs(u) <= 1;
                if (!(rails && this.crossNorth)) this.fill(u, 0, -3, u, 0, -2, planks);
                if (Math.abs(u) <= 10 && !(rails && this.crossSouth)) this.fill(u, 0, 2, u, 0, 3, planks);
            }
            BlockState stairs = Blocks.OAK_STAIRS.getDefaultState();
            for (int v = -3; v <= -2; v++) {
                this.put(16, 0, v, stairs.with(StairsBlock.FACING, Direction.WEST));
                this.put(-16, 0, v, stairs.with(StairsBlock.FACING, Direction.EAST));
            }
            for (int v = 2; v <= 3; v++) {
                this.put(11, 0, v, stairs.with(StairsBlock.FACING, Direction.WEST));
                this.put(-11, 0, v, stairs.with(StairsBlock.FACING, Direction.EAST));
            }
            this.put(5, 0, 4, stairs.with(StairsBlock.FACING, Direction.NORTH));
            this.put(-5, 0, 4, stairs.with(StairsBlock.FACING, Direction.NORTH));
            // The canopy: posts along the platform's edge, a roof of slabs out over the track's side.
            BlockState slab = Blocks.OAK_SLAB.getDefaultState();
            this.fill(-15, 4, -3, 15, 4, -1, slab);
            for (int u : new int[] {-14, -9, -4, 4, 9, 14}) this.fill(u, 1, -2, u, 3, -2, Blocks.OAK_FENCE.getDefaultState());
            // Benches against the station house.
            BlockState bench = stairs.with(StairsBlock.FACING, Direction.NORTH);
            for (int u : new int[] {5, 6, 10, 11}) this.put(u, 1, -3, bench);
            this.sign(-13, 1, -3);
            this.sign(13, 1, -3);
            this.sign(0, 1, 3, true);
        }

        void sign(int u, int y, int v) {
            this.sign(u, y, v, false);
        }

        /** A standing sign with the station's name, facing the main track. */
        void sign(int u, int y, int v, boolean south) {
            if (south && this.crossSouth) u = 6;
            if (!this.in(u, v)) return;
            // A sign's rotation: 0 faces south, 8 north.
            this.put(u, y, v, Blocks.OAK_SIGN.getDefaultState().with(SignBlock.ROTATION, south ? 8 : 0));
            BlockEntity be = this.pen.world.getBlockEntity(this.pos(u, y, v));
            if (be instanceof SignBlockEntity sign) {
                SignText text = new SignText()
                        .withMessage(1, Text.literal(name(this.node)))
                        .withMessage(2, Text.literal(kind(this.node)));
                // Through its saved form: setting the text directly tells the world, and there is none yet.
                net.minecraft.nbt.NbtCompound nbt = sign.createNbt();
                SignText.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, text).result().ifPresent(e -> {
                    nbt.put("front_text", e);
                    nbt.put("back_text", e.copy());
                });
                nbt.putBoolean("is_waxed", true);
                sign.readNbt(nbt);
            }
        }

        // ---- The station house: u 4 to 12, v -10 to -4, its door onto the platform. ----
        void stationHouse() {
            int u0 = 4, u1 = 12, v0 = -10, v1 = -4;
            BlockState planks = Blocks.OAK_PLANKS.getDefaultState(), log = Blocks.OAK_LOG.getDefaultState();
            BlockState stone = Blocks.COBBLESTONE.getDefaultState();
            this.fill(u0, 0, v0, u1, 0, v1, stone);
            this.fill(u0 + 1, 0, v0 + 1, u1 - 1, 0, v1 - 1, planks);
            for (int u = u0; u <= u1; u++) {
                for (int v = v0; v <= v1; v++) {
                    boolean edgeU = u == u0 || u == u1, edgeV = v == v0 || v == v1;
                    if (!edgeU && !edgeV) continue;
                    this.fill(u, 1, v, u, 4, v, edgeU && edgeV ? log : planks);
                }
            }
            for (int u : new int[] {6, 10}) {
                this.put(u, 2, v1, this.pane(true));
                this.put(u, 2, v0, this.pane(true));
            }
            this.put(8, 2, v0, this.pane(true));
            this.put(u0, 2, -7, this.pane(false));
            this.put(u1, 2, -7, this.pane(false));
            this.door(8, 1, v1, Direction.NORTH);
            // The roof: a gable, its ridge along the track.
            BlockState stairs = Blocks.OAK_STAIRS.getDefaultState();
            for (int k = 0; k <= 3; k++) {
                this.fill(u0 - 1, 4 + k, v0 - 1 + k, u1 + 1, 4 + k, v0 - 1 + k, stairs.with(StairsBlock.FACING, Direction.SOUTH));
                this.fill(u0 - 1, 4 + k, v1 + 1 - k, u1 + 1, 4 + k, v1 + 1 - k, stairs.with(StairsBlock.FACING, Direction.NORTH));
            }
            this.fill(u0 - 1, 8, -7, u1 + 1, 8, -7, Blocks.OAK_SLAB.getDefaultState());
            for (int j = 1; j <= 3; j++) {
                this.fill(u0, 4 + j, v0 + j, u0, 4 + j, v1 - j, planks);
                this.fill(u1, 4 + j, v0 + j, u1, 4 + j, v1 - j, planks);
            }
            // Inside: the counter (a chest of travellers' goods), a work table, a furnace, light.
            this.chest(5, 1, -9, Direction.SOUTH, LOOT);
            this.put(6, 1, -9, Blocks.CRAFTING_TABLE.getDefaultState());
            this.put(11, 1, -9, Blocks.FURNACE.getDefaultState().with(FurnaceBlock.FACING, Direction.SOUTH));
            this.torch(9, 3, -9, Direction.SOUTH);
            this.torch(7, 3, -3, Direction.SOUTH);
            this.torch(9, 3, -3, Direction.SOUTH);
        }

        // ---- The apartment house: u -13 to -7, v -10 to -4, three storeys, a home on each. ----
        void apartments() {
            int u0 = -13, u1 = -7, v0 = -10, v1 = -4;
            BlockState planks = Blocks.OAK_PLANKS.getDefaultState(), log = Blocks.OAK_LOG.getDefaultState();
            BlockState stone = Blocks.COBBLESTONE.getDefaultState();
            for (int k = 0; k < 3; k++) {
                int f = 4 * k;
                this.fill(u0, f, v0, u1, f, v1, k == 0 ? stone : planks);
                if (k == 0) this.fill(u0 + 1, f, v0 + 1, u1 - 1, f, v1 - 1, planks);
                for (int u = u0; u <= u1; u++) {
                    for (int v = v0; v <= v1; v++) {
                        boolean edgeU = u == u0 || u == u1, edgeV = v == v0 || v == v1;
                        if (!edgeU && !edgeV) continue;
                        this.fill(u, f + 1, v, u, f + 3, v, edgeU && edgeV ? log : k == 0 ? stone : planks);
                    }
                }
                // Windows.
                this.put(-12, f + 2, v1, this.pane(true));
                this.put(-8, f + 2, v1, this.pane(true));
                if (k > 0) this.put(-10, f + 2, v1, this.pane(true));
                this.put(-11, f + 2, v0, this.pane(true));
                this.put(-9, f + 2, v0, this.pane(true));
                this.put(u1, f + 2, -7, this.pane(false));
                // A bed and light.
                this.put(-9, f + 1, -9, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.EAST).with(BedBlock.PART, BedPart.FOOT));
                this.put(-8, f + 1, -9, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.EAST).with(BedBlock.PART, BedPart.HEAD));
                this.torch(-8, f + 3, -6, Direction.WEST);
                if (k == 0) this.put(-8, f + 1, -5, Blocks.CRAFTING_TABLE.getDefaultState());
                // Now and then the top floor's tenant left a chest of better things behind, with a cart part.
                if (k == 2 && this.roll(0, 0, 0, 33) < EXTRA_CHEST_CHANCE) this.chest(-11, f + 1, -5, Direction.EAST, LOOT_EXTRA);
            }
            this.door(-10, 1, v1, Direction.NORTH);
            this.torch(-11, 3, -3, Direction.SOUTH);
            this.torch(-9, 3, -3, Direction.SOUTH);
            // A ladder up the inside of the west wall, through both floors.
            for (int y = 1; y <= 10; y++) this.put(-12, y, -9, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.EAST));
            // The roof: flat, with a low rim and a chimney.
            this.fill(u0, 12, v0, u1, 12, v1, planks);
            for (int u = u0; u <= u1; u++) {
                for (int v = v0; v <= v1; v++) {
                    if (u == u0 || u == u1 || v == v0 || v == v1) this.put(u, 13, v, Blocks.OAK_SLAB.getDefaultState());
                }
            }
            this.fill(-8, 13, -9, -8, 14, -9, stone);
        }

        // ---- The far side of the track: a well, a wheat field, lamp posts, gravel paths. ----
        void yard() {
            BlockState gravel = Blocks.GRAVEL.getDefaultState(), stone = Blocks.COBBLESTONE.getDefaultState();
            BlockState fence = Blocks.OAK_FENCE.getDefaultState();
            for (int u = -10; u <= 10; u++) {
                if (!this.track(u, 5)) this.put(u, -1, 5, gravel);
            }
            this.fill(-8, -1, 6, -8, -1, 7, gravel);
            this.fill(8, -1, 6, 8, -1, 6, gravel);
            // The well.
            for (int u = -9; u <= -7; u++) {
                for (int v = 8; v <= 10; v++) {
                    boolean middle = u == -8 && v == 9;
                    this.put(u, -2, v, stone);
                    this.put(u, -1, v, middle ? Blocks.WATER.getDefaultState() : stone);
                    if (middle) {
                        this.put(u, 0, v, Blocks.WATER.getDefaultState());
                    } else {
                        this.put(u, 0, v, stone);
                        if (u != -8 && v != 9) this.fill(u, 1, v, u, 2, v, fence);
                    }
                    this.put(u, 3, v, Blocks.OAK_SLAB.getDefaultState());
                }
            }
            // The field: wheat, a ditch of water down the middle, logs around.
            BlockState log = Blocks.OAK_LOG.getDefaultState();
            for (int u = 4; u <= 12; u++) {
                for (int v = 7; v <= 13; v++) {
                    boolean rim = u == 4 || u == 12 || v == 7 || v == 13;
                    this.put(u, -2, v, stone);
                    if (rim) {
                        this.put(u, -1, v, log);
                    } else if (v == 10) {
                        this.put(u, -1, v, Blocks.WATER.getDefaultState());
                    } else {
                        this.put(u, -1, v, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                        int age = 2 + RailPlan.pointHash(this.node.seed, u * 31 + v, 9) % 6;
                        this.put(u, 0, v, Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, age));
                    }
                }
            }
            // Lamp posts, here and there: an unlit jack o'lantern on a tall post.
            for (int[] at : new int[][] {{-17, 4}, {17, 4}, {-3, 7}, {3, 7}, {-18, -5}, {18, -5}}) {
                if (this.roll(at[0], 0, at[1], 35) >= LAMP_CHANCE) continue;
                this.fill(at[0], 0, at[1], at[0], 2, at[1], fence);
                this.lantern(at[0], 3, at[1], at[1] > 0 ? Direction.NORTH : Direction.SOUTH);
            }
        }

        // ---- Pieces ----

        void door(int u, int y, int v, Direction facing) {
            this.air(u, y, v);
            this.air(u, y + 1, v);
            if (this.old && this.roll(u, y, v, 27) < 50) return;
            BlockState door = Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.FACING, facing);
            this.put(u, y, v, door.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            this.put(u, y + 1, v, door.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }

        /** A torch on a wall, facing away from it (Unbeta's own torch, where it has one). */
        void torch(int u, int y, int v, Direction facing) {
            if (!this.in(u, v) || (this.old && this.roll(u, y, v, 25) < 80)) return;
            BlockState torch = RailSegmentFeature.unbetaWallTorch(facing);
            if (torch == null) torch = Blocks.WALL_TORCH.getDefaultState().with(net.minecraft.block.WallTorchBlock.FACING, facing);
            this.pen.set(this.wx(u, v), this.node.y + y, this.wz(u, v), this.turn(torch));
        }

        /** A glass pane set in a wall: joined along the wall (east-west when the wall runs along the track). */
        BlockState pane(boolean alongTrack) {
            BlockState p = Blocks.GLASS_PANE.getDefaultState();
            return alongTrack
                    ? p.with(net.minecraft.block.PaneBlock.EAST, true).with(net.minecraft.block.PaneBlock.WEST, true)
                    : p.with(net.minecraft.block.PaneBlock.NORTH, true).with(net.minecraft.block.PaneBlock.SOUTH, true);
        }

        /** An unlit Unbeta jack o'lantern on a lamp post, facing the track (gone, in an abandoned station, as often as not). */
        void lantern(int u, int y, int v, Direction facing) {
            if (!this.in(u, v) || (this.old && this.roll(u, y, v, 25) < 50)) return;
            BlockState lantern;
            try {
                lantern = net.unbeta.content.jackolantern.JackOLanternRegistry.UNLIT_BLOCK.getDefaultState()
                        .with(net.minecraft.block.HorizontalFacingBlock.FACING, facing);
            } catch (Throwable t) {
                lantern = Blocks.CARVED_PUMPKIN.getDefaultState().with(net.minecraft.block.HorizontalFacingBlock.FACING, facing);
            }
            this.pen.set(this.wx(u, v), this.node.y + y, this.wz(u, v), this.turn(lantern));
        }

        void standingTorch(int u, int y, int v) {
            if (!this.in(u, v) || (this.old && this.roll(u, y, v, 25) < 80)) return;
            BlockState torch = Blocks.TORCH.getDefaultState();
            try {
                if (net.unbeta.content.torch.UnbetaTorchRegistry.TORCH != null) torch = net.unbeta.content.torch.UnbetaTorchRegistry.TORCH.getDefaultState();
            } catch (Throwable ignored) {
            }
            this.pen.set(this.wx(u, v), this.node.y + y, this.wz(u, v), torch);
        }

        void chest(int u, int y, int v, Direction facing, Identifier loot) {
            if (!this.in(u, v)) return;
            this.put(u, y, v, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, facing));
            BlockEntity be = this.pen.world.getBlockEntity(this.pos(u, y, v));
            if (be instanceof ChestBlockEntity chest) chest.setLootTable(loot, this.node.seed + u * 31L + y);
        }
    }
}
