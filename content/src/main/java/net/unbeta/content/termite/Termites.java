package net.unbeta.content.termite;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.PersistentState;

/** Termites: registering them, where they come from, and which wood players put down (that never hides any). */
public final class Termites {

    private Termites() {}

    public static EntityType<TermiteEntity> TERMITE;
    public static Item SPAWN_EGG;

    /** Chance (1 in this) that breaking wood nobody put there lets out a termite. */
    static final int FROM_WOOD = 40;

    public static void register() {
        TERMITE = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "termite"),
                FabricEntityTypeBuilder.<TermiteEntity>create(SpawnGroup.CREATURE, TermiteEntity::new)
                        .dimensions(EntityDimensions.fixed(0.4F, 0.3F)).trackRangeChunks(6).build());
        FabricDefaultAttributeRegistry.register(TERMITE, TermiteEntity.createAttributes());
        SPAWN_EGG = Registry.register(Registries.ITEM, new Identifier("unbeta", "termite_spawn_egg"),
                new SpawnEggItem(TERMITE, 0x8B5A3C, 0xD8B48C, new Item.Settings()));
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(SPAWN_EGG));

        // Now and then by day, in little groups, as other animals do.
        SpawnRestriction.register(TERMITE, SpawnRestriction.Location.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                (type, world, reason, pos, random) -> {
                    // Not while the world is being made: built on the spider, a termite reaches past the new chunk then.
                    if (reason == SpawnReason.CHUNK_GENERATION) return false;
                    if (reason == SpawnReason.NATURAL) {
                        if (!world.toServerWorld().isDay()) return false;
                        if (world.getLightLevel(LightType.SKY, pos) < 8) return false;
                    }
                    return world.getBlockState(pos.down()).isSolidBlock(world, pos.down());
                });
        BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), SpawnGroup.CREATURE, TERMITE, 2, 1, 3);

        // Breaking wood nobody put there (trees, old buildings) may let one out.
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
            if (!(world instanceof ServerWorld sw) || !wood(state)) return;
            boolean placed = Memory.get(sw).placed.remove(pos.asLong());
            if (placed) {
                Memory.get(sw).markDirty();
                return;
            }
            if (player.isCreative() || sw.random.nextInt(FROM_WOOD) != 0) return;
            TermiteEntity t = TERMITE.create(sw);
            if (t == null) return;
            t.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, sw.random.nextFloat() * 360, 0);
            sw.spawnEntity(t);
        });
    }

    /** Wood that counts for where termites come from: logs, planks and wooden stairs, slabs and fences. */
    public static boolean wood(BlockState state) {
        return state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.PLANKS) || state.isIn(BlockTags.WOODEN_STAIRS)
                || state.isIn(BlockTags.WOODEN_SLABS) || state.isIn(BlockTags.WOODEN_FENCES);
    }

    /** A player put wood down here (BlockItemPlaceMixin). */
    public static void remember(ServerWorld world, BlockPos pos) {
        Memory m = Memory.get(world);
        if (m.placed.add(pos.asLong())) m.markDirty();
    }

    /** This wood is gone. */
    public static void forget(ServerWorld world, BlockPos pos) {
        Memory m = Memory.get(world);
        if (m.placed.remove(pos.asLong())) m.markDirty();
    }

    /** Where players have put wood down, so breaking it never lets out a termite. */
    static final class Memory extends PersistentState {
        final LongOpenHashSet placed = new LongOpenHashSet();

        static Memory get(ServerWorld world) {
            return world.getPersistentStateManager().getOrCreate(Memory::read, Memory::new, "unbeta_placed_wood");
        }

        private static Memory read(NbtCompound nbt) {
            Memory m = new Memory();
            for (long p : nbt.getLongArray("Placed")) m.placed.add(p);
            return m;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            nbt.putLongArray("Placed", this.placed.toLongArray());
            return nbt;
        }
    }
}
