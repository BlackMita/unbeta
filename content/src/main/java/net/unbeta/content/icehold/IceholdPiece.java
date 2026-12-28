package net.unbeta.content.icehold;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EndPortalFrameBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.unbeta.content.burntchest.BurntChests;
import net.unbeta.content.stronghold.StrongholdVault;

/** All of an Icehold but its chests: each chunk copies its slice of the plan. */
public final class IceholdPiece extends StructurePiece {

    private static BlockState[] states;

    final int cx, cz;
    final long seed;

    public IceholdPiece(int cx, int cz, long seed) {
        super(Icehold.PIECE, 0, new BlockBox(cx - IceholdPlan.HALF, Icehold.BASE, cz - IceholdPlan.HALF,
                cx + IceholdPlan.HALF, Icehold.BASE + IceholdPlan.HEIGHT - 1, cz + IceholdPlan.HALF));
        this.cx = cx;
        this.cz = cz;
        this.seed = seed;
    }

    public IceholdPiece(NbtCompound nbt) {
        super(Icehold.PIECE, nbt);
        this.cx = nbt.getInt("CX");
        this.cz = nbt.getInt("CZ");
        this.seed = nbt.getLong("Seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putInt("CX", this.cx);
        nbt.putInt("CZ", this.cz);
        nbt.putLong("Seed", this.seed);
    }

    public BlockPos vaultPos() {
        int[] v = IceholdPlan.of(this.seed).vault;
        return new BlockPos(this.cx + v[0], Icehold.BASE + v[1], this.cz + v[2]);
    }

    private static Block ours(String id) {
        return Registries.BLOCK.get(new Identifier("unbeta", id));
    }

    private static BlockState[] states() {
        if (states != null) return states;
        BlockState[] s = new BlockState[32];
        s[IceholdPlan.AIR] = Blocks.AIR.getDefaultState();
        s[IceholdPlan.SNOW] = Blocks.SNOW_BLOCK.getDefaultState();
        s[IceholdPlan.WHITE] = ours("white_stone").getDefaultState();
        s[IceholdPlan.ICE] = Blocks.ICE.getDefaultState();
        s[IceholdPlan.PACKED] = Blocks.PACKED_ICE.getDefaultState();
        s[IceholdPlan.GLASS] = Blocks.GLASS.getDefaultState();
        s[IceholdPlan.WATER] = Blocks.WATER.getDefaultState();
        s[IceholdPlan.GLOW] = Blocks.GLOWSTONE.getDefaultState();
        s[IceholdPlan.VAULT] = BurntChests.BLOCK.getDefaultState().with(ChestBlock.FACING, IceholdStructure.side(0));
        s[IceholdPlan.SLAB] = ours("white_stone_slab").getDefaultState();
        s[IceholdPlan.BLUE] = Blocks.SNOW_BLOCK.getDefaultState();   // pressed snow: floors and shelves
        for (int i = 0; i < 4; i++) {
            s[IceholdPlan.LADDER + i] = Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, IceholdStructure.side(i));
            s[IceholdPlan.FRAME + i] = Blocks.END_PORTAL_FRAME.getDefaultState().with(EndPortalFrameBlock.FACING, IceholdStructure.side(i));
            s[IceholdPlan.STAIR + i] = ours("white_stone_stairs").getDefaultState().with(StairsBlock.FACING, IceholdStructure.side(i));
            if (i < 3) s[IceholdPlan.DRIFT + i] = Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, i + 1);
        }
        return states = s;
    }

    @Override
    public void generate(StructureWorldAccess world, StructureAccessor structures, ChunkGenerator generator,
                         Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
        IceholdPlan plan = IceholdPlan.of(this.seed);
        BlockState[] is = states();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int x0 = Math.max(this.boundingBox.getMinX(), box.getMinX()), x1 = Math.min(this.boundingBox.getMaxX(), box.getMaxX());
        int z0 = Math.max(this.boundingBox.getMinZ(), box.getMinZ()), z1 = Math.min(this.boundingBox.getMaxZ(), box.getMaxZ());
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = 0; y < IceholdPlan.HEIGHT; y++) {
                    byte b = plan.get(x - this.cx, y, z - this.cz);
                    if (b == IceholdPlan.NONE || Icehold.BASE + y < box.getMinY() || Icehold.BASE + y > box.getMaxY()) continue;
                    world.setBlockState(pos.set(x, Icehold.BASE + y, z), is[b], 2);
                }
            }
        }
        BlockPos vault = this.vaultPos();
        if (box.contains(vault)) StrongholdVault.onVaultPlaced(world, vault, random);
    }
}
