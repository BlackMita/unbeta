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
 * A train station, built around a junction of the rail network. No two alike: from its own seed, which end and side its
 * buildings stand on, what they're built of (oak, cobble, brick, stone brick; sandstone in the sand, spruce in the snow),
 * how long and deep the station house is, one to three storeys of apartments, gable or flat roofs, the canopy's length,
 * and what's across the track (a field, a well, a garden, a pond, or nothing). The ground is the biome's own: sand in the
 * desert, snow on the grass where it snows. About one in six is underground on the deep network: a hall cut into the
 * rock, a ticket office, a ladder up to daylight.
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

    public static final Identifier LOOT = new Identifier("unbeta", "chests/train_station");
    /** The top-floor tenant's chest: better things, and a cart part. */
    public static final Identifier LOOT_EXTRA = new Identifier("unbeta", "chests/train_station_apartment");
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
        if (node.deep) return "Underground";
        int count = node.count();
        return count >= 3 ? "Junction" : count == 1 ? "Terminus" : "Station";
    }

    static void build(RailPen pen, RailPlan.Node node) {
        if (!pen.near(node.x, node.z, REACH + 1)) return;
        new Build(pen, node).run();
    }

    /** What a station is built of: walls, its foundation, roofs, logs at the corners, the canopy. */
    private record Palette(BlockState wall, BlockState base, BlockState roofStairs, BlockState slab, BlockState log, boolean flatRoof) {}

    private static BlockState stairs(net.minecraft.block.Block b) {
        return b.getDefaultState();
    }

    private static final class Build {
        final RailPen pen;
        final RailPlan.Node node;
        final boolean turned;
        /** Mirrored along the track (u) or across it (v): which end and which side things stand on. */
        final boolean flipU, flipV;
        /** A side line crosses the main track on the near (v below 0) or far side. */
        final boolean crossNorth, crossSouth;
        /** Long abandoned (see abandoned()). */
        final boolean old;

        // ---- What makes this station unlike the others: all from its own seed and its biome. ----
        final Palette pal;
        /** Ground: its top, what's under it, and snow on it. */
        final BlockState top, under;
        final boolean snowy;
        /** The station house: from u 4, this long; this deep (from v -4 back). */
        final int houseLen, houseDepth;
        /** The apartment house: this wide (ending at u -7), this deep, this many storeys. */
        final int aptWidth, aptDepth, storeys;
        /** The canopy reaches this far each way along the platform. */
        final int canopy;
        /** Across the track: what's in the left and right halves of the yard (0 field, 1 well, 2 garden, 3 pond, 4 nothing). */
        final int yardLeft, yardRight;

        Build(RailPen pen, RailPlan.Node node) {
            this.pen = pen;
            this.node = node;
            this.old = abandoned(node);
            this.turned = !node.alongX;
            this.flipU = this.roll(0, 1, 0, 41) < 50;
            this.flipV = this.roll(0, 2, 0, 41) < 50;
            this.crossNorth = node.alongX && node.sides[this.flipV ? RailPlan.S : RailPlan.N];
            this.crossSouth = node.alongX && node.sides[this.flipV ? RailPlan.N : RailPlan.S];

            var biome = pen.world.getBiome(new BlockPos(node.x, node.y, node.z));
            String id = biome.getKey().map(k -> k.getValue().getPath()).orElse("");
            boolean sandy = !node.deep && (id.contains("desert") || id.contains("beach"));
            // Beta's snow comes from its own climate, not the biome's weather: its snowy biomes go by name.
            this.snowy = !node.deep && (id.contains("tundra") || id.contains("taiga") || id.contains("ice") || id.contains("snow") || id.contains("frozen")
                    || biome.value().getPrecipitation(new BlockPos(node.x, node.y, node.z)) == net.minecraft.world.biome.Biome.Precipitation.SNOW);
            this.top = sandy ? Blocks.SAND.getDefaultState()
                    : Blocks.GRASS_BLOCK.getDefaultState().with(net.minecraft.block.SnowyBlock.SNOWY, this.snowy);
            this.under = sandy ? Blocks.SANDSTONE.getDefaultState() : Blocks.COBBLESTONE.getDefaultState();

            int p = this.roll(0, 3, 0, 43);
            BlockState oakLog = Blocks.OAK_LOG.getDefaultState(), spruce = Blocks.SPRUCE_LOG.getDefaultState(), birch = Blocks.BIRCH_LOG.getDefaultState();
            BlockState planks = Blocks.OAK_PLANKS.getDefaultState(), cobble = Blocks.COBBLESTONE.getDefaultState();
            if (sandy) {
                this.pal = new Palette(Blocks.SANDSTONE.getDefaultState(), Blocks.SANDSTONE.getDefaultState(), stairs(Blocks.OAK_STAIRS),
                        Blocks.SANDSTONE_SLAB.getDefaultState(), p < 50 ? oakLog : Blocks.SANDSTONE.getDefaultState(), true);
            } else if (this.snowy) {
                this.pal = new Palette(p < 50 ? planks : cobble, cobble, stairs(p < 50 ? Blocks.COBBLESTONE_STAIRS : Blocks.OAK_STAIRS),
                        Blocks.COBBLESTONE_SLAB.getDefaultState(), spruce, false);
            } else if (node.deep) {
                this.pal = new Palette(Blocks.STONE_BRICKS.getDefaultState(), Blocks.STONE_BRICKS.getDefaultState(), stairs(Blocks.STONE_BRICK_STAIRS),
                        Blocks.STONE_BRICK_SLAB.getDefaultState(), Blocks.STONE_BRICKS.getDefaultState(), true);
            } else if (p < 35) {
                this.pal = new Palette(planks, cobble, stairs(Blocks.OAK_STAIRS), Blocks.OAK_SLAB.getDefaultState(), p < 15 ? birch : oakLog, false);
            } else if (p < 55) {
                this.pal = new Palette(cobble, cobble, stairs(Blocks.OAK_STAIRS), Blocks.OAK_SLAB.getDefaultState(), spruce, false);
            } else if (p < 75) {
                this.pal = new Palette(Blocks.BRICKS.getDefaultState(), cobble, stairs(Blocks.BRICK_STAIRS), Blocks.BRICK_SLAB.getDefaultState(), oakLog, this.roll(0, 4, 0, 43) < 30);
            } else {
                this.pal = new Palette(Blocks.STONE_BRICKS.getDefaultState(), cobble, stairs(Blocks.STONE_BRICK_STAIRS), Blocks.STONE_BRICK_SLAB.getDefaultState(),
                        p < 88 ? oakLog : Blocks.STONE_BRICKS.getDefaultState(), this.roll(0, 4, 0, 43) < 30);
            }
            this.houseLen = new int[] {7, 9, 11}[this.roll(0, 5, 0, 45) % 3];
            this.houseDepth = this.roll(0, 6, 0, 45) < 50 ? 5 : 7;
            this.aptWidth = this.roll(0, 7, 0, 45) < 40 ? 5 : 7;
            this.aptDepth = this.roll(0, 8, 0, 45) < 50 ? 5 : 7;
            this.storeys = 1 + this.roll(0, 9, 0, 45) % 3;
            this.canopy = 10 + this.roll(0, 10, 0, 45) % 6;
            int yl = this.roll(0, 11, 0, 47) % 5, yr = this.roll(0, 12, 0, 47) % 5;
            if (yl == yr && yl < 3) yr = (yr + 1 + this.roll(0, 13, 0, 47) % 3) % 5;   // never the same thing on both sides
            // A wheat field wants water and warmth: none in the snow or the sand, a garden there instead (or a pond in the sand).
            if (sandy || this.snowy) {
                if (yl == 0) yl = sandy ? 3 : 1;
                if (yr == 0) yr = sandy ? 1 : 4;
            }
            this.yardLeft = yl;
            this.yardRight = yr;
        }

        int wx(int u, int v) {
            if (this.flipU) u = -u;
            if (this.flipV) v = -v;
            return this.node.x + (this.turned ? v : u);
        }

        int wz(int u, int v) {
            if (this.flipU) u = -u;
            if (this.flipV) v = -v;
            return this.node.z + (this.turned ? u : v);
        }

        boolean in(int u, int v) {
            return this.pen.in(this.wx(u, v), this.wz(u, v));
        }

        BlockState turn(BlockState state) {
            if (this.flipU) state = state.mirror(BlockMirror.FRONT_BACK);
            if (this.flipV) state = state.mirror(BlockMirror.LEFT_RIGHT);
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
            if (state.isOf(Blocks.STONE_BRICKS)) return r < 30 ? Blocks.CRACKED_STONE_BRICKS.getDefaultState() : r < 45 ? Blocks.MOSSY_STONE_BRICKS.getDefaultState() : state;
            if (state.isOf(Blocks.GLASS_PANE)) return r < 65 ? null : state;
            if (state.isOf(Blocks.OAK_PLANKS) || state.isOf(Blocks.BRICKS) || state.isOf(Blocks.SANDSTONE)) return r < 9 ? null : state;
            if (state.getBlock() instanceof SlabBlock || state.getBlock() instanceof StairsBlock) return r < 12 ? null : state;
            if (state.isOf(Blocks.OAK_FENCE)) return r < 15 ? null : state;
            if (state.isOf(Blocks.WHEAT)) return r < 75 ? null : state.with(CropBlock.AGE, r % 2);
            if (state.isOf(Blocks.FARMLAND)) return r < 50 ? Blocks.DIRT.getDefaultState() : state;
            if (state.isOf(Blocks.RED_BED)) return null;
            return state;
        }

        void air(int u, int y, int v) {
            if (this.in(u, v)) this.pen.set(this.wx(u, v), this.node.y + y, this.wz(u, v), Blocks.AIR.getDefaultState());
        }

        void fill(int u0, int y0, int v0, int u1, int y1, int v1, BlockState state) {
            for (int u = Math.min(u0, u1); u <= Math.max(u0, u1); u++) {
                for (int v = Math.min(v0, v1); v <= Math.max(v0, v1); v++) {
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

        /** The rooms, for cobwebs: {u0, u1, v0, v1, y0, y1}. */
        final java.util.List<int[]> rooms = new java.util.ArrayList<>();

        void run() {
            if (this.node.deep) {
                this.hall();
                this.platforms();
                this.office();
                this.shaft();
            } else {
                this.ground();
                this.platforms();
                this.stationHouse();
                this.apartments();
                this.yard();
                if (this.snowy) this.snow();
            }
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
            this.rooms.add(new int[] {-this.canopy, this.canopy, -3, -2, 3, 3});
            for (int[] r : this.rooms) {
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

        // ---- The ground: level, its top as the biome's (grass, sand, snowy grass), gravel under the tracks. ----
        void ground() {
            BlockState gravel = Blocks.GRAVEL.getDefaultState();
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
                    this.pen.set(x, y - 1, z, this.track(u, v) ? gravel : this.top);
                    // Sand needs holding up: three more of it, then the sandstone.
                    if (this.top.isOf(Blocks.SAND)) for (int oy = 2; oy <= 3; oy++) if (!this.pen.solid(x, y - oy, z)) this.pen.set(x, y - oy, z, this.under);
                    for (int oy = 2; oy <= 14; oy++) {
                        if (this.pen.solid(x, y - oy, z)) break;
                        this.pen.set(x, y - oy, z, this.under);
                    }
                }
            }
        }

        /** Snow lies over the open ground, as it does all around. */
        void snow() {
            BlockState layer = Blocks.SNOW.getDefaultState();
            for (int u = -REACH; u <= REACH; u++) {
                for (int v = NORTH_EDGE; v <= SOUTH_EDGE; v++) {
                    if (!this.in(u, v) || this.track(u, v)) continue;
                    int x = this.wx(u, v), z = this.wz(u, v), y = this.node.y;
                    if (this.pen.get(x, y, z).isAir() && this.pen.get(x, y - 1, z).isOf(Blocks.GRASS_BLOCK)) this.pen.set(x, y, z, layer);
                }
            }
        }

        // ---- Platforms, the canopy, benches, name signs. ----
        void platforms() {
            BlockState planks = this.node.deep ? Blocks.STONE_BRICKS.getDefaultState() : Blocks.OAK_PLANKS.getDefaultState();
            int far = this.node.deep ? 15 : 10;
            for (int u = -15; u <= 15; u++) {
                boolean rails = Math.abs(u) <= 1;
                if (!(rails && this.crossNorth)) this.fill(u, 0, -3, u, 0, -2, planks);
                if (Math.abs(u) <= far && !(rails && this.crossSouth)) this.fill(u, 0, 2, u, 0, 3, planks);
            }
            BlockState stairs = this.node.deep ? Blocks.STONE_BRICK_STAIRS.getDefaultState() : Blocks.OAK_STAIRS.getDefaultState();
            for (int v = -3; v <= -2; v++) {
                this.put(16, 0, v, stairs.with(StairsBlock.FACING, Direction.WEST));
                this.put(-16, 0, v, stairs.with(StairsBlock.FACING, Direction.EAST));
            }
            for (int v = 2; v <= 3; v++) {
                this.put(far + 1, 0, v, stairs.with(StairsBlock.FACING, Direction.WEST));
                this.put(-far - 1, 0, v, stairs.with(StairsBlock.FACING, Direction.EAST));
            }
            if (!this.node.deep) {
                this.put(5, 0, 4, stairs.with(StairsBlock.FACING, Direction.NORTH));
                this.put(-5, 0, 4, stairs.with(StairsBlock.FACING, Direction.NORTH));
                // The canopy: posts along the platform's edge, a roof out over the track's side.
                this.fill(-this.canopy, 4, -3, this.canopy, 4, -1, this.pal.slab);
                BlockState post = this.roll(0, 14, 0, 45) < 50 ? Blocks.OAK_FENCE.getDefaultState() : this.pal.log;
                for (int u = -this.canopy + 1; u < this.canopy; u += 5) {
                    if (Math.abs(u) <= 2) continue;
                    this.fill(u, 1, -2, u, 3, -2, post);
                }
                // Benches against the station house.
                BlockState bench = Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.NORTH);
                for (int u : new int[] {5, 6, 4 + this.houseLen - 3, 4 + this.houseLen - 2}) this.put(u, 1, -3, bench);
            }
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

        /** Walls of a box (corners as logs), floor of base, windows, and a door at the middle of the side toward the track. */
        void box(int u0, int u1, int v0, int v1, int f, int h, boolean ground, boolean doorHere) {
            BlockState planks = Blocks.OAK_PLANKS.getDefaultState();
            this.fill(u0, f, v0, u1, f, v1, ground ? this.pal.base : planks);
            if (ground) this.fill(u0 + 1, f, v0 + 1, u1 - 1, f, v1 - 1, planks);
            for (int u = u0; u <= u1; u++) {
                for (int v = v0; v <= v1; v++) {
                    boolean edgeU = u == u0 || u == u1, edgeV = v == v0 || v == v1;
                    if (!edgeU && !edgeV) continue;
                    this.fill(u, f + 1, v, u, f + h, v, edgeU && edgeV ? this.pal.log : this.pal.wall);
                }
            }
            int mid = (u0 + u1) / 2, vm = (v0 + v1) / 2;
            for (int u : new int[] {u0 + 2, u1 - 2}) {
                if (u == mid && doorHere) continue;
                this.put(u, f + 2, v1, this.pane(true));
                this.put(u, f + 2, v0, this.pane(true));
            }
            this.put(u0, f + 2, vm, this.pane(false));
            this.put(u1, f + 2, vm, this.pane(false));
            if (doorHere) this.door(mid, f + 1, v1, Direction.NORTH);
            this.rooms.add(new int[] {u0 + 1, u1 - 1, v0 + 1, v1 - 1, f + 1, f + h - 1});
        }

        /** A roof over a box: a gable with its ridge along the track, or flat with a low rim. */
        void roof(int u0, int u1, int v0, int v1, int y, boolean flat) {
            if (flat) {
                this.fill(u0, y, v0, u1, y, v1, Blocks.OAK_PLANKS.getDefaultState());
                for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) if (u == u0 || u == u1 || v == v0 || v == v1) this.put(u, y + 1, v, this.pal.slab);
                return;
            }
            BlockState st = this.pal.roofStairs;
            int rows = (v1 - v0 + 3) / 2;
            for (int k = 0; k < rows; k++) {
                this.fill(u0 - 1, y + k, v0 - 1 + k, u1 + 1, y + k, v0 - 1 + k, st.with(StairsBlock.FACING, Direction.SOUTH));
                this.fill(u0 - 1, y + k, v1 + 1 - k, u1 + 1, y + k, v1 + 1 - k, st.with(StairsBlock.FACING, Direction.NORTH));
            }
            if ((v1 - v0) % 2 == 0) this.fill(u0 - 1, y + rows, (v0 + v1) / 2, u1 + 1, y + rows, (v0 + v1) / 2, this.pal.slab.with(SlabBlock.TYPE, SlabType.BOTTOM));
            for (int j = 1; j < rows; j++) {
                this.fill(u0, y + j, v0 + j, u0, y + j, v1 - j, this.pal.wall);
                this.fill(u1, y + j, v0 + j, u1, y + j, v1 - j, this.pal.wall);
            }
        }

        // ---- The station house: from u 4, its length and depth its own, its door onto the platform. ----
        void stationHouse() {
            int u0 = 4, u1 = 4 + this.houseLen - 1, v1 = -4, v0 = v1 - this.houseDepth + 1;
            this.box(u0, u1, v0, v1, 0, 4, true, true);
            this.roof(u0, u1, v0, v1, 4, this.pal.flatRoof || this.roll(0, 15, 0, 45) < 25);
            // Inside: the counter (a chest of travellers' goods), a work table, a furnace, light.
            this.chest(u0 + 1, 1, v0 + 1, Direction.SOUTH, LOOT);
            this.put(u0 + 2, 1, v0 + 1, Blocks.CRAFTING_TABLE.getDefaultState());
            this.put(u1 - 1, 1, v0 + 1, Blocks.FURNACE.getDefaultState().with(FurnaceBlock.FACING, Direction.SOUTH));
            if (this.roll(0, 16, 0, 45) < 40) this.put(u1 - 2, 1, v0 + 1, Blocks.BOOKSHELF.getDefaultState());
            this.torch((u0 + u1) / 2 + 1, 3, v0 + 1, Direction.SOUTH);
            this.torch((u0 + u1) / 2 - 1, 3, -3, Direction.SOUTH);
            this.torch((u0 + u1) / 2 + 1, 3, -3, Direction.SOUTH);
        }

        // ---- The apartment house: ending at u -7, one to three storeys, a home on each. ----
        void apartments() {
            int u1 = -7, u0 = u1 - this.aptWidth + 1, v1 = -4, v0 = v1 - this.aptDepth + 1;
            for (int k = 0; k < this.storeys; k++) {
                int f = 4 * k;
                this.box(u0, u1, v0, v1, f, 3, k == 0, k == 0);
                // A bed and light.
                this.put(u1 - 2, f + 1, v0 + 1, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.EAST).with(BedBlock.PART, BedPart.FOOT));
                this.put(u1 - 1, f + 1, v0 + 1, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.EAST).with(BedBlock.PART, BedPart.HEAD));
                this.torch(u1 - 1, f + 3, v1 - 2, Direction.WEST);
                if (k == 0) this.put(u1 - 1, f + 1, v1 - 1, Blocks.CRAFTING_TABLE.getDefaultState());
                // Now and then the top floor's tenant left a chest of better things behind, with a cart part.
                if (k == this.storeys - 1 && this.roll(0, 0, 0, 33) < EXTRA_CHEST_CHANCE) this.chest(u0 + 1, f + 1, v1 - 1, Direction.EAST, LOOT_EXTRA);
            }
            this.torch((u0 + u1) / 2 - 1, 3, -3, Direction.SOUTH);
            this.torch((u0 + u1) / 2 + 1, 3, -3, Direction.SOUTH);
            // A ladder up the inside of the far wall, through the floors.
            for (int y = 1; y <= 4 * this.storeys - 2; y++) this.put(u0 + 1, y, v0 + 1, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.EAST));
            int topY = 4 * this.storeys;
            this.roof(u0, u1, v0, v1, topY, this.storeys > 1 || this.pal.flatRoof);
            this.fill(u1 - 1, topY + 1, v0 + 1, u1 - 1, topY + 2, v0 + 1, this.pal.base);
        }

        // ---- Across the track: gravel paths, and on each side something of its own. ----
        void yard() {
            BlockState gravel = Blocks.GRAVEL.getDefaultState();
            for (int u = -10; u <= 10; u++) {
                if (!this.track(u, 5)) this.put(u, -1, 5, gravel);
            }
            this.piece(this.yardLeft, -1);
            this.piece(this.yardRight, 1);
            // Lamp posts, here and there: an unlit jack o'lantern on a tall post.
            BlockState fence = Blocks.OAK_FENCE.getDefaultState();
            for (int[] at : new int[][] {{-17, 4}, {17, 4}, {-3, 7}, {3, 7}, {-18, -5}, {18, -5}, {0, 12}, {-14, 14}, {14, 14}}) {
                if (this.roll(at[0], 0, at[1], 35) >= LAMP_CHANCE) continue;
                if (!this.pen.get(this.wx(at[0], at[1]), this.node.y, this.wz(at[0], at[1])).isAir()) continue;
                this.fill(at[0], 0, at[1], at[0], 2, at[1], fence);
                this.lantern(at[0], 3, at[1], at[1] > 0 ? Direction.NORTH : Direction.SOUTH);
            }
        }

        /** One half of the yard (side -1 or 1): a field, a well, a garden, a pond, or nothing. */
        void piece(int what, int side) {
            BlockState stone = this.pal.base, fence = Blocks.OAK_FENCE.getDefaultState(), gravel = Blocks.GRAVEL.getDefaultState();
            int a = side < 0 ? -12 : 4, b = side < 0 ? -4 : 12;
            int len = 5 + this.roll(side, 17, 0, 49) % 5, v0 = 7, v1 = v0 + len - 1;
            this.fill((a + b) / 2, -1, 6, (a + b) / 2, -1, 6, gravel);
            switch (what) {
                case 0 -> {
                    // Wheat, a ditch of water down the middle, logs around.
                    int ditch = (v0 + v1) / 2;
                    for (int u = a; u <= b; u++) {
                        for (int v = v0; v <= v1; v++) {
                            boolean rim = u == a || u == b || v == v0 || v == v1;
                            this.put(u, -2, v, stone);
                            if (rim) {
                                this.put(u, -1, v, this.pal.log == this.pal.wall ? stone : Blocks.OAK_LOG.getDefaultState());
                            } else if (v == ditch) {
                                this.put(u, -1, v, Blocks.WATER.getDefaultState());
                            } else {
                                this.put(u, -1, v, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                                int age = 2 + RailPlan.pointHash(this.node.seed, u * 31 + v, 9) % 6;
                                this.put(u, 0, v, Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, age));
                            }
                        }
                    }
                }
                case 1 -> {
                    // A well, somewhere in its half.
                    int cu = a + 1 + this.roll(side, 18, 0, 49) % (b - a - 1), cv = 9 + this.roll(side, 19, 0, 49) % 3;
                    for (int u = cu - 1; u <= cu + 1; u++) {
                        for (int v = cv - 1; v <= cv + 1; v++) {
                            boolean middle = u == cu && v == cv;
                            this.put(u, -2, v, stone);
                            this.put(u, -1, v, middle ? Blocks.WATER.getDefaultState() : stone);
                            if (middle) {
                                this.put(u, 0, v, Blocks.WATER.getDefaultState());
                            } else {
                                this.put(u, 0, v, stone);
                                if (u != cu && v != cv) this.fill(u, 1, v, u, 2, v, fence);
                            }
                            this.put(u, 3, v, this.pal.slab);
                        }
                    }
                }
                case 2 -> {
                    // A fenced garden of flowers.
                    BlockState[] flowers = {Blocks.POPPY.getDefaultState(), Blocks.DANDELION.getDefaultState(), Blocks.AZURE_BLUET.getDefaultState(),
                            Blocks.OXEYE_DAISY.getDefaultState(), Blocks.CORNFLOWER.getDefaultState()};
                    for (int u = a; u <= b; u++) {
                        for (int v = v0; v <= v1; v++) {
                            boolean rim = u == a || u == b || v == v0 || v == v1;
                            if (rim) {
                                if (!(v == v0 && u == (a + b) / 2)) this.put(u, 0, v, fence);
                            } else if (this.roll(u, 5, v, 51) < 55) {
                                this.put(u, 0, v, flowers[this.roll(u, 6, v, 51) % flowers.length]);
                            }
                        }
                    }
                }
                case 3 -> {
                    // A pond, its edge of the ground's own.
                    int cu = (a + b) / 2, cv = (v0 + v1) / 2;
                    double ru = (b - a) / 2.0, rv = (v1 - v0) / 2.0;
                    for (int u = a; u <= b; u++) {
                        for (int v = v0; v <= v1; v++) {
                            double d = Math.pow((u - cu) / ru, 2) + Math.pow((v - cv) / rv, 2);
                            if (d > 1) continue;
                            this.put(u, -2, v, d < 0.4 ? Blocks.WATER.getDefaultState() : stone);
                            this.put(u, -3, v, stone);
                            this.put(u, -1, v, Blocks.WATER.getDefaultState());
                        }
                    }
                }
                default -> {
                }
            }
        }

        // ---- Underground: a hall cut into the rock, a ticket office, a ladder up to the surface. ----
        void hall() {
            BlockState shell = this.pal.wall, air = Blocks.CAVE_AIR.getDefaultState(), gravel = Blocks.GRAVEL.getDefaultState();
            int len = REACH - 2, width = 7, height = 6;
            for (int u = -len - 1; u <= len + 1; u++) {
                for (int v = -width - 1; v <= width + 1; v++) {
                    if (!this.in(u, v)) continue;
                    boolean end = Math.abs(u) == len + 1, side = Math.abs(v) == width + 1;
                    for (int y = -1; y <= height + 1; y++) {
                        boolean opening = (end || side && this.track(u, v)) && this.track(u, v) && y >= 0 && y <= 2;
                        boolean hull = end || side || y == -1 || y == height + 1;
                        BlockState state = opening ? air : hull ? (y == -1 && this.track(u, v) ? gravel : shell) : air;
                        this.pen.set(this.wx(u, v), this.node.y + y, this.wz(u, v), state);
                    }
                }
            }
            // Pillars down each side, arches of stairs between.
            for (int u = -len + 3; u <= len - 3; u += 6) {
                if (Math.abs(u) <= 2) continue;
                for (int v : new int[] {-5, 5}) this.fill(u, 0, v, u, height, v, shell);
            }
            this.rooms.add(new int[] {-len, len, -width, width, 1, height});
            for (int u = -len + 2; u <= len - 2; u += 6) {
                this.torch(u, 3, -width, Direction.SOUTH);
                this.torch(u + 3, 3, width, Direction.NORTH);
            }
        }

        void office() {
            int u0 = 6 + this.roll(0, 20, 0, 45) % 4;
            this.fill(-15, 0, -7, 15, 0, -4, this.pal.base);
            this.fill(-15, 0, 4, 15, 0, 7, this.pal.base);
            this.chest(u0, 1, -7, Direction.SOUTH, LOOT);
            this.put(u0 + 1, 1, -7, Blocks.CRAFTING_TABLE.getDefaultState());
            this.put(u0 + 2, 1, -7, Blocks.FURNACE.getDefaultState().with(FurnaceBlock.FACING, Direction.SOUTH));
            BlockState bench = this.pal.roofStairs.with(StairsBlock.FACING, Direction.NORTH);
            for (int u = -u0 - 3; u <= -u0; u++) this.put(u, 1, -7, bench);
            for (int u = -3; u <= 3; u++) if (Math.abs(u) > 1 || !this.crossSouth) this.put(u, 1, 7, bench.with(StairsBlock.FACING, Direction.SOUTH));
        }

        /** A ladder from the hall straight up to daylight, lined where it passes caves. */
        void shaft() {
            int u = -14 + this.roll(0, 21, 0, 45) % 3, v = -6;
            if (!this.in(u, v)) return;
            int x = this.wx(u, v), z = this.wz(u, v);
            int surface = this.pen.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE_WG, x, z);
            BlockState ladder = Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.SOUTH);
            for (int y = this.node.y + 1; y <= Math.max(surface, this.node.y + 8); y++) {
                this.pen.set(x, y, z, this.turn(ladder));
                // Its wall, behind it (the hall's own wall, or the rock above).
                int bx = this.wx(u, v - 1), bz = this.wz(u, v - 1);
                if (this.in(u, v - 1) && !this.pen.solid(bx, y, bz)) this.pen.set(bx, y, bz, this.pal.wall);
                if (y > this.node.y + 7) {
                    for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}}) {
                        if (!this.in(u + d[0], v + d[1])) continue;
                        int sx = this.wx(u + d[0], v + d[1]), sz = this.wz(u + d[0], v + d[1]);
                        if (y < surface - 1 && !this.pen.solid(sx, y, sz)) this.pen.set(sx, y, sz, this.pal.wall);
                    }
                }
            }
            this.pen.set(x, surface + 1, z, Blocks.AIR.getDefaultState());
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

        void chest(int u, int y, int v, Direction facing, Identifier loot) {
            if (!this.in(u, v)) return;
            this.put(u, y, v, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, facing));
            BlockEntity be = this.pen.world.getBlockEntity(this.pos(u, y, v));
            if (be instanceof ChestBlockEntity chest) chest.setLootTable(loot, this.node.seed + u * 31L + y);
        }
    }
}
