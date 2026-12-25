package net.unbeta.content.burnhold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.BlockHalf;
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

/**
 * A little stone-brick building in the burnhold: standing on an island, or hanging under one (held up by a pillar of
 * brick to the rock above). A doorway, barred windows, a slab roof, and often a loot chest: the lower in the
 * burnhold, the better the loot.
 */
public final class BurnholdBuildingPiece extends StructurePiece {

    private static final BlockState AIR = Blocks.CAVE_AIR.getDefaultState();
    private static final BlockState BARS = Blocks.IRON_BARS.getDefaultState();

    /** floor: the floor's own y. tier 0 plain, 1 good, 2 best (bottom of the burnhold). */
    final int x0, z0, floor, width, length, height, tier;
    final boolean hanging, chest;
    final Direction door;
    final long seed;

    BurnholdBuildingPiece(int x0, int z0, int floor, int width, int length, int height, boolean hanging, Direction door,
                          boolean chest, int tier, int hangTop, long seed) {
        super(Burnholds.BUILDING, 0, new BlockBox(x0, floor, z0, x0 + width - 1, Math.max(floor + height, hanging ? hangTop : 0), z0 + length - 1));
        this.x0 = x0;
        this.z0 = z0;
        this.floor = floor;
        this.width = width;
        this.length = length;
        this.height = height;
        this.hanging = hanging;
        this.door = door;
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
        this.hanging = nbt.getBoolean("Hanging");
        this.door = Direction.fromHorizontal(nbt.getInt("Door"));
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
        nbt.putBoolean("Hanging", hanging);
        nbt.putInt("Door", door.getHorizontal());
        nbt.putBoolean("Chest", chest);
        nbt.putInt("Tier", tier);
        nbt.putLong("Seed", seed);
    }

    /** Where its loot chest stands (null: none). */
    public BlockPos chestPos() {
        if (!this.chest) return null;
        Direction back = this.door.getOpposite();
        int cx = this.x0 + this.width / 2, cz = this.z0 + this.length / 2;
        return new BlockPos(cx + back.getOffsetX() * (this.width / 2 - 1), this.floor + 1, cz + back.getOffsetZ() * (this.length / 2 - 1));
    }

    /** Just outside its doorway, at floor level + 0 (where a bridge meets it). */
    public BlockPos doorstep() {
        int cx = this.x0 + this.width / 2, cz = this.z0 + this.length / 2;
        int ox = this.door.getOffsetX() * (this.width / 2 + 1), oz = this.door.getOffsetZ() * (this.length / 2 + 1);
        return new BlockPos(cx + ox, this.floor, cz + oz);
    }

    private BlockState brick(int x, int y, int z) {
        double h = BurnNoise.hash(x, y, z, this.seed);
        return h < 0.2 ? Blocks.CRACKED_STONE_BRICKS.getDefaultState() : h < 0.3 ? Blocks.MOSSY_STONE_BRICKS.getDefaultState()
                : Blocks.STONE_BRICKS.getDefaultState();
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BlockPos.Mutable p = new BlockPos.Mutable();
        int x1 = this.x0 + this.width - 1, z1 = this.z0 + this.length - 1, roof = this.floor + this.height;
        int cx = this.x0 + this.width / 2, cz = this.z0 + this.length / 2;
        for (int x = this.x0; x <= x1; x++) {
            for (int z = this.z0; z <= z1; z++) {
                boolean wall = x == this.x0 || x == x1 || z == this.z0 || z == z1;
                boolean corner = (x == this.x0 || x == x1) && (z == this.z0 || z == z1);
                for (int y = this.floor; y <= roof; y++) {
                    if (!chunkBox.contains(p.set(x, y, z))) continue;
                    BlockState state;
                    if (y == this.floor) state = this.brick(x, y, z);
                    else if (y == roof) state = corner ? this.brick(x, y, z)
                            : Blocks.STONE_BRICK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
                    else if (wall) {
                        boolean window = !corner && y == this.floor + 2 && BurnNoise.hash(x, 0, z, this.seed + 1) < 0.35;
                        state = window ? BARS : this.brick(x, y, z);
                    } else state = AIR;
                    world.setBlockState(p, state, 2);
                }
            }
        }
        // Standing in an island's lava lake: brick footings down to the lake's floor.
        if (!this.hanging) {
            for (int x = this.x0; x <= x1; x++) {
                for (int z = this.z0; z <= z1; z++) {
                    for (int y = this.floor - 1; y >= this.floor - 4; y--) {
                        if (chunkBox.contains(p.set(x, y, z)) && !world.getFluidState(p).isEmpty()) world.setBlockState(p, this.brick(x, y, z), 2);
                    }
                }
            }
        }
        // The doorway (2 high), facing its bridge.
        int dx = cx + this.door.getOffsetX() * (this.width / 2), dz = cz + this.door.getOffsetZ() * (this.length / 2);
        for (int y = this.floor + 1; y <= this.floor + 2; y++) {
            if (chunkBox.contains(p.set(dx, y, dz))) world.setBlockState(p, AIR, 2);
        }
        // Hanging: a brick pillar up to the island above.
        if (this.hanging) {
            for (int y = roof + 1; y <= this.boundingBox.getMaxY(); y++) {
                if (!chunkBox.contains(p.set(cx, y, cz))) continue;
                if (!world.getBlockState(p).isAir()) break;
                world.setBlockState(p, this.brick(cx, y, cz), 2);
            }
        }
        // A step out of the door, for whoever arrives without a bridge.
        BlockPos step = this.doorstep();
        if (chunkBox.contains(step) && world.getBlockState(step).isAir()) world.setBlockState(step, this.brick(step.getX(), step.getY(), step.getZ()), 2);
        // The chest, against the back wall, facing the door.
        BlockPos chestAt = this.chestPos();
        if (chestAt != null && chunkBox.contains(chestAt)) {
            Identifier loot = this.tier >= 1 ? LootTables.STRONGHOLD_CORRIDOR_CHEST : LootTables.STRONGHOLD_CROSSING_CHEST;
            BlockState state = Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, this.door);
            this.addChest(world, chunkBox, random, chestAt, loot, state);
            if (this.tier >= 2) {
                // The best: a second chest beside it.
                BlockPos second = chestAt.offset(this.door.rotateYClockwise());
                if (chunkBox.contains(second) && world.getBlockState(second).isAir()) {
                    this.addChest(world, chunkBox, random, second, LootTables.STRONGHOLD_CORRIDOR_CHEST, state);
                }
            }
        }
        if (this.tier >= 2 && chunkBox.contains(p.set(cx, this.floor + 1, cz)) && world.getBlockState(p).isAir()) {
            world.setBlockState(p, Blocks.STONE_BRICK_STAIRS.getDefaultState().with(StairsBlock.FACING, this.door).with(StairsBlock.HALF, BlockHalf.BOTTOM), 2);
        }
    }

    /** All its chest positions (for the vault's key). */
    public java.util.List<BlockPos> chests() {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        BlockPos c = this.chestPos();
        if (c != null) {
            out.add(c);
            if (this.tier >= 2) out.add(c.offset(this.door.rotateYClockwise()));
        }
        return out;
    }
}
