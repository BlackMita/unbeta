package net.unbeta.content.burnhold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.loot.LootTables;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.unbeta.content.stronghold.StrongholdVault;

import java.util.ArrayList;
import java.util.List;

/**
 * One of a burnhold's rooms: a ruined box of stone brick and blackstone, standing on an island, hung in the open cavern
 * (from a pillar, or from iron bars at its corners, up to whatever is over it), or dug into the cavern's wall. It has a
 * doorway for every walkway that meets it, and almost always a loot chest (never a mimic): the lower, the better.
 */
public final class BurnholdBuildingPiece extends StructurePiece {

    private static final BlockState AIR = Blocks.CAVE_AIR.getDefaultState();
    private static final BlockState BARS = Blocks.IRON_BARS.getDefaultState();
    static final int STANDING = 0, BARRED = 1, PILLAR = 2, DUG = 3;
    static final Identifier SMALL_LOOT = new Identifier("unbeta", "chests/burnhold_small");

    /** floor: the floor's own y. tier 0 plain, 1 good, 2 best (bottom of the burnhold). doors: a bit for each side. */
    final int x0, z0, floor, width, length, height, tier, kind;
    int doors;
    final boolean chest;
    final long seed;

    BurnholdBuildingPiece(int x0, int z0, int floor, int width, int length, int height, int kind, int doors,
                          boolean chest, int tier, int hangTop, long seed) {
        super(Burnholds.BUILDING, 0, new BlockBox(x0 - (kind == DUG ? 2 : 0), floor - (kind == STANDING ? 5 : 0), z0 - (kind == DUG ? 2 : 0),
                x0 + width - 1 + (kind == DUG ? 2 : 0), Math.max(floor + height, kind == BARRED || kind == PILLAR ? hangTop : Integer.MIN_VALUE),
                z0 + length - 1 + (kind == DUG ? 2 : 0)));
        this.x0 = x0;
        this.z0 = z0;
        this.floor = floor;
        this.width = width;
        this.length = length;
        this.height = height;
        this.kind = kind;
        this.doors = doors;
        this.chest = chest;
        this.tier = tier;
        this.seed = seed;
    }

    public BurnholdBuildingPiece(NbtCompound nbt) {
        super(Burnholds.BUILDING, nbt);
        this.x0 = nbt.getInt("X0");
        this.z0 = nbt.getInt("Z0");
        this.floor = nbt.getInt("Floor");
        this.width = nbt.getInt("W");
        this.length = nbt.getInt("L");
        this.height = nbt.getInt("H");
        this.kind = nbt.getInt("Kind");
        this.doors = nbt.getInt("Doors");
        this.chest = nbt.getBoolean("Chest");
        this.tier = nbt.getInt("Tier");
        this.seed = nbt.getLong("Seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putInt("X0", x0);
        nbt.putInt("Z0", z0);
        nbt.putInt("Floor", floor);
        nbt.putInt("W", width);
        nbt.putInt("L", length);
        nbt.putInt("H", height);
        nbt.putInt("Kind", kind);
        nbt.putInt("Doors", doors);
        nbt.putBoolean("Chest", chest);
        nbt.putInt("Tier", tier);
        nbt.putLong("Seed", seed);
    }

    int midX() {
        return this.x0 + this.width / 2;
    }

    int midZ() {
        return this.z0 + this.length / 2;
    }

    boolean door(Direction side) {
        return (this.doors & 1 << side.getHorizontal()) != 0;
    }

    /** A side with no doorway if there is one: the chest stands against it. */
    private Direction back() {
        int first = (int) (BurnNoise.hash(0, 3, 0, this.seed) * 4);
        for (int i = 0; i < 4; i++) {
            Direction d = Direction.fromHorizontal(first + i);
            if (!this.door(d)) return d;
        }
        return Direction.fromHorizontal(first);
    }

    /** Its loot chests: against a wall, beside the middle (so never in a doorway's way). */
    public List<BlockPos> chests() {
        List<BlockPos> out = new ArrayList<>();
        if (!this.chest) return out;
        Direction back = this.back(), along = back.rotateYClockwise();
        BlockPos wall = new BlockPos(this.midX() + back.getOffsetX() * (this.width / 2 - 1), this.floor + 1, this.midZ() + back.getOffsetZ() * (this.length / 2 - 1));
        out.add(wall.offset(along));
        if (this.tier >= 2 && BurnNoise.hash(0, 4, 0, this.seed) < 0.4) out.add(wall.offset(along, -1));
        return out;
    }

    /** Just outside the doorway on this side, at the floor's own height (where a walkway meets it). */
    BlockPos doorstep(Direction side) {
        return new BlockPos(this.midX() + side.getOffsetX() * (this.width / 2 + 1), this.floor, this.midZ() + side.getOffsetZ() * (this.length / 2 + 1));
    }

    private boolean ruined(int x, int y, int z) {
        return BurnNoise.hash(x, y, z, this.seed + 6) < BurnholdBridgePiece.RUIN;
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BlockPos.Mutable p = new BlockPos.Mutable();
        int x1 = this.x0 + this.width - 1, z1 = this.z0 + this.length - 1, roof = this.floor + this.height;
        int cx = this.midX(), cz = this.midZ();
        List<BlockPos> chests = this.chests();
        for (int x = Math.max(this.x0, chunkBox.getMinX()); x <= Math.min(x1, chunkBox.getMaxX()); x++) {
            for (int z = Math.max(this.z0, chunkBox.getMinZ()); z <= Math.min(z1, chunkBox.getMaxZ()); z++) {
                boolean wall = x == this.x0 || x == x1 || z == this.z0 || z == z1;
                boolean corner = (x == this.x0 || x == x1) && (z == this.z0 || z == z1);
                // Bigger rooms have posts inside, holding up the roof.
                boolean post = this.width >= 9 && this.length >= 9 && Math.abs(x - cx) == this.width / 2 - 2 && Math.abs(z - cz) == this.length / 2 - 2;
                Direction side = x == this.x0 ? Direction.WEST : x == x1 ? Direction.EAST : z == this.z0 ? Direction.NORTH : Direction.SOUTH;
                boolean doorway = wall && !corner && this.door(side) && (side.getAxis() == Direction.Axis.X ? z == cz : x == cx);
                for (int y = this.floor; y <= roof; y++) {
                    if (!chunkBox.contains(p.set(x, y, z))) continue;
                    BlockState state;
                    // Rock and lava stay out: only what's in the open crumbles.
                    boolean gone = this.kind != DUG && this.ruined(x, y, z);
                    if (y == this.floor) {
                        boolean kept = this.kind == STANDING || corner || doorway || chests.contains(new BlockPos(x, y + 1, z)) || x == cx || z == cz;
                        state = gone && !kept ? AIR : BurnholdBridgePiece.masonry(x, y, z, this.seed);
                    } else if (y == roof) {
                        state = gone && !corner ? AIR : corner || wall && this.kind == DUG ? BurnholdBridgePiece.masonry(x, y, z, this.seed)
                                : this.kind == DUG ? BurnholdBridgePiece.masonry(x, y, z, this.seed) : BurnholdBridgePiece.slab(x, y, z, this.seed, SlabType.BOTTOM);
                    } else if (doorway && y <= this.floor + 3) {
                        state = AIR;
                    } else if (wall) {
                        boolean window = this.kind != DUG && !corner && y == this.floor + 2 && BurnNoise.hash(x, 0, z, this.seed + 1) < 0.35;
                        state = window ? BARS : gone && !corner ? AIR : BurnholdBridgePiece.masonry(x, y, z, this.seed);
                    } else {
                        state = post ? BurnholdBridgePiece.masonry(x, y, z, this.seed) : AIR;
                    }
                    world.setBlockState(p, state, 2);
                    if (state == BARS) world.getChunk(p).markBlockForPostProcessing(p);
                }
                if (this.kind == STANDING) {
                    // In an island's lava lake: footings down to the lake's floor.
                    for (int y = this.floor - 1; y >= this.floor - 5; y--) {
                        if (chunkBox.contains(p.set(x, y, z)) && !world.getFluidState(p).isEmpty()) world.setBlockState(p, BurnholdBridgePiece.masonry(x, y, z, this.seed), 2);
                    }
                } else if (this.kind == PILLAR && x == cx && z == cz || this.kind == BARRED && corner) {
                    // What it hangs by, up to whatever is over it.
                    for (int y = roof + 1; y <= this.boundingBox.getMaxY(); y++) {
                        if (!chunkBox.contains(p.set(x, y, z)) || !world.getBlockState(p).isAir()) break;
                        world.setBlockState(p, this.kind == PILLAR ? BurnholdBridgePiece.masonry(x, y, z, this.seed) : BARS, 2);
                    }
                }
            }
        }
        // Dug into the wall: no rock left hanging in front of its doorways.
        for (Direction d : Direction.Type.HORIZONTAL) {
            if (this.kind != DUG || !this.door(d)) continue;
            for (int out = 0; out < 2; out++) for (int side = -1; side <= 1; side++) for (int y = 1; y <= 3; y++) {
                BlockPos q = this.doorstep(d).offset(d, out).offset(d.rotateYClockwise(), side).up(y);
                if (chunkBox.contains(q) && world.getFluidState(q).isEmpty()) world.setBlockState(q, AIR, 2);
            }
        }
        // The loot: placed here rather than by addChest, which could make a mimic of it. Never one in a burnhold.
        for (BlockPos at : chests) {
            if (!chunkBox.contains(at)) continue;
            world.setBlockState(at, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, this.back().getOpposite()), 2);
            Identifier loot = this.tier >= 2 ? LootTables.STRONGHOLD_CORRIDOR_CHEST : this.tier == 1 ? LootTables.STRONGHOLD_CROSSING_CHEST : SMALL_LOOT;
            // Straight into the chest: the static setLootTable is where features' chests turn into mimics (LootChestMimicMixin).
            if (world.getBlockEntity(at) instanceof LootableContainerBlockEntity c) c.setLootTable(loot, random.nextLong());
            StrongholdVault.onChestPlaced(world, at, random);
        }
    }
}
