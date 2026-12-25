package net.unbeta.content.serpent;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.Heightmap;
import net.minecraft.world.ServerWorldAccess;

/** Bone Serpents: registering them, their bodies and skulls, and where they live. */
public final class BoneSerpents {

    private BoneSerpents() {}

    public static EntityType<BoneSerpentEntity> SERPENT;
    public static EntityType<BoneSerpentPartEntity> PART;
    public static BoneSerpentSkullBlock SKULL;
    public static BlockEntityType<BoneSerpentSkullBlockEntity> SKULL_ENTITY;
    public static Item SPAWN_EGG;

    /** At most this many in one area (128 blocks around). */
    public static final int CROWD = 2;

    public static void register() {
        SERPENT = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "bone_serpent"),
                FabricEntityTypeBuilder.<BoneSerpentEntity>create(SpawnGroup.MONSTER, BoneSerpentEntity::new)
                        .dimensions(EntityDimensions.fixed(1.0F, 0.85F)).fireImmune().trackRangeChunks(10).trackedUpdateRate(1).build());
        PART = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "bone_serpent_part"),
                FabricEntityTypeBuilder.<BoneSerpentPartEntity>create(SpawnGroup.MISC, BoneSerpentPartEntity::new)
                        .dimensions(EntityDimensions.fixed(0.85F, 0.85F)).fireImmune().disableSaving().disableSummon()
                        .trackRangeChunks(10).trackedUpdateRate(1).build());
        FabricDefaultAttributeRegistry.register(SERPENT, BoneSerpentEntity.createAttributes());
        SKULL = Registry.register(Registries.BLOCK, new Identifier("unbeta", "bone_serpent_skull"),
                new BoneSerpentSkullBlock(AbstractBlock.Settings.create().mapColor(MapColor.WHITE_GRAY).strength(-1.0F, 3600000.0F)
                        .sounds(BlockSoundGroup.BONE).nonOpaque().dropsNothing().pistonBehavior(PistonBehavior.BLOCK)));
        SKULL_ENTITY = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier("unbeta", "bone_serpent_skull"),
                FabricBlockEntityTypeBuilder.create(BoneSerpentSkullBlockEntity::new, SKULL).build());
        SPAWN_EGG = Registry.register(Registries.ITEM, new Identifier("unbeta", "bone_serpent_spawn_egg"),
                new SpawnEggItem(SERPENT, 0xE3D7BD, 0x3B3633, new Item.Settings()));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(SPAWN_EGG));

        // Now and then in a big, deep ocean (and never more than two in one area).
        SpawnRestriction.register(SERPENT, SpawnRestriction.Location.IN_WATER, Heightmap.Type.OCEAN_FLOOR,
                (type, world, reason, pos, random) -> {
                    if (reason != SpawnReason.NATURAL && reason != SpawnReason.CHUNK_GENERATION) return true;
                    if (!world.getFluidState(pos).isIn(FluidTags.WATER) || !world.getFluidState(pos.up(10)).isIn(FluidTags.WATER)) return false;
                    if (pos.getY() > world.toServerWorld().getSeaLevel() - 14) return false;
                    return !crowded(world, pos);
                });
        BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld().and(ctx -> ctx.getBiomeKey().getValue().getPath().contains("ocean")),
                SpawnGroup.MONSTER, SERPENT, 1, 1, 1);
    }

    /** True if there are already CROWD serpents (or more) close by. */
    public static boolean crowded(ServerWorldAccess world, BlockPos pos) {
        return world.getEntitiesByClass(BoneSerpentEntity.class, new Box(pos).expand(128), e -> true).size() >= CROWD;
    }

    /** One or two serpents for a burnhold's bottom lake (BurnholdCavernPiece). */
    public static void stock(ServerWorldAccess world, BlockPos at, int count) {
        for (int i = 0; i < count; i++) {
            BoneSerpentEntity s = SERPENT.create(world.toServerWorld());
            if (s == null) return;
            s.refreshPositionAndAngles(at.getX() + 0.5 + i * 3, at.getY(), at.getZ() + 0.5, i * 90, 0);
            world.spawnEntity(s);
        }
    }

}
