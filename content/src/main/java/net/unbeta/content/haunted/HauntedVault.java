package net.unbeta.content.haunted;

import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.structure.PoolStructurePiece;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureStart;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.structure.pool.SinglePoolElement;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.unbeta.content.burntchest.BurntChests;
import net.unbeta.content.mimic.MimicChests;
import net.unbeta.content.mixin.PoolPieceTemplatesAccess;
import net.unbeta.content.mixin.SinglePoolElementInvoker;
import net.unbeta.content.specs.Enderspecs;
import net.unbeta.content.stronghold.StrongholdVault;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A Haunted Village's chests. One of the houses' chests is the vault (a locked Burnt Chest); another, chest or mimic,
 * has its key; and half of all but the vault are mimics. All of it follows from the village's layout, so every chunk
 * agrees, whatever order they are made in.
 */
public final class HauntedVault {

    private HauntedVault() {}

    private record Layout(BlockPos vault, BlockPos key, Set<BlockPos> mimics, List<BlockPos> all) {}

    private static final Map<StructureStart, Layout> LAYOUTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Identifier LOOT = new Identifier("minecraft", "chests/village/village_plains_house");
    private static final Identifier SPECS = new Identifier("unbeta", "enderspecs"), TOTEM = new Identifier("unbeta", "blood_totem");

    /** The prize of a stronghold on the ground (Darkhold or Haunted Village): a fixed 50/50 for each vault. */
    public static Identifier prize(BlockPos vault) {
        long roll = vault.asLong() * 0xA0761D6478BD642FL;
        roll ^= roll >>> 31;
        return (roll & 1L) == 0 ? SPECS : TOTEM;
    }

    /** Every chest (or barrel, which becomes one) in the village's buildings, in the order they were laid out. */
    static List<BlockPos> chests(List<StructurePiece> pieces) {
        List<BlockPos> out = new ArrayList<>();
        for (StructurePiece p : pieces) {
            if (!(p instanceof PoolStructurePiece piece) || !(piece.getPoolElement() instanceof SinglePoolElement element)) continue;
            StructureTemplate template = ((SinglePoolElementInvoker) element).unbeta$structure(((PoolPieceTemplatesAccess) piece).unbeta$templates());
            StructurePlacementData turned = new StructurePlacementData().setRotation(piece.getRotation());
            for (Block block : new Block[] {Blocks.CHEST, Blocks.BARREL}) {
                List<BlockPos> here = new ArrayList<>();
                for (StructureTemplate.StructureBlockInfo info : template.getInfosForBlock(piece.getPos(), turned, block)) here.add(info.pos().toImmutable());
                Collections.sort(here);
                for (BlockPos at : here) if (!out.contains(at)) out.add(at);
            }
        }
        return out;
    }

    private static Layout layout(StructureStart start) {
        return LAYOUTS.computeIfAbsent(start, s -> {
            List<BlockPos> all = chests(s.getChildren());
            if (all.isEmpty()) return new Layout(null, null, Set.of(), all);
            java.util.Random random = new java.util.Random(s.getPos().toLong() * 0x9E3779B97F4A7C15L ^ all.get(0).asLong());
            List<BlockPos> mixed = new ArrayList<>(all);
            Collections.shuffle(mixed, random);
            BlockPos vault = mixed.remove(0);
            BlockPos key = mixed.isEmpty() ? null : mixed.get(random.nextInt(mixed.size()));
            int half = mixed.size() / 2 + (mixed.size() % 2 == 1 && random.nextBoolean() ? 1 : 0);
            return new Layout(vault, key, new HashSet<>(mixed.subList(0, half)), all);
        });
    }

    /** The vault plan, in the same shape as every other stronghold's (see StrongholdVault). */
    public static StrongholdVault.Plan plan(StructureStart start) {
        Layout l = layout(start);
        if (l.vault == null) return null;
        UUID id = l.key == null ? null : UUID.nameUUIDFromBytes(("unbeta:haunted_vault:" + l.vault.asLong()).getBytes(StandardCharsets.UTF_8));
        return new StrongholdVault.Plan(l.vault, l.key, id, prize(l.vault));
    }

    /** The buildings of this chunk are up: turns their chests into what the layout says. */
    static void finish(StructureWorldAccess world, Random random, BlockBox box) {
        StructureStart start = StrongholdVault.CURRENT.get();
        if (start == null) return;
        Layout l = layout(start);
        for (BlockPos pos : l.all) {
            if (!box.contains(pos)) continue;
            BlockState was = world.getBlockState(pos);
            Direction facing = was.getBlock() instanceof ChestBlock ? was.get(ChestBlock.FACING)
                    : was.getBlock() instanceof BarrelBlock && was.get(BarrelBlock.FACING).getAxis().isHorizontal() ? was.get(BarrelBlock.FACING) : Direction.NORTH;
            if (pos.equals(l.vault)) {
                world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2);
                world.setBlockState(pos, BurntChests.BLOCK.getDefaultState().with(ChestBlock.FACING, facing), 2);
                StrongholdVault.onVaultPlaced(world, pos, random);
                continue;
            }
            if (l.mimics.contains(pos) && MimicChests.place(world, pos, facing)) continue;
            if (!(was.getBlock() instanceof ChestBlock)) world.setBlockState(pos, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, facing), 2);
            if (world.getBlockEntity(pos) instanceof LootableContainerBlockEntity chest && !chest.createNbt().contains("LootTable")) {
                chest.setLootTable(LOOT, random.nextLong());
            }
            StrongholdVault.onChestPlaced(world, pos, random);
        }
    }
}
