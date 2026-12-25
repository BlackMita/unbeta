package net.unbeta.content.endersnail;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;
import net.minecraft.world.Heightmap;

/** Endersnails and their shells: registering them, and where they turn up. */
public final class Endersnails {

    private Endersnails() {}

    public static EntityType<EndersnailEntity> SNAIL;
    public static EndersnailShellBlock SHELL;
    public static Item SHELL_ITEM;
    public static BlockEntityType<EndersnailShellBlockEntity> SHELL_ENTITY;
    public static Item SPAWN_EGG;

    /** How much bigger than its model it's drawn (and sized). */
    public static final float SCALE = 1.4F;

    /** Below this height they turn up far more often. */
    public static final int DEEP = 14;

    public static void register() {
        SNAIL = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "endersnail"),
                FabricEntityTypeBuilder.<EndersnailEntity>create(SpawnGroup.MONSTER, EndersnailEntity::new)
                        .dimensions(EntityDimensions.fixed(0.7F, 1.0F)).trackRangeChunks(8).build());
        FabricDefaultAttributeRegistry.register(SNAIL, EndersnailEntity.createAttributes());
        SHELL = Registry.register(Registries.BLOCK, new Identifier("unbeta", "endersnail_shell"),
                new EndersnailShellBlock(AbstractBlock.Settings.create().mapColor(MapColor.BLACK).strength(0.8F)
                        .sounds(BlockSoundGroup.BONE).nonOpaque()));
        SHELL_ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta", "endersnail_shell"),
                new BlockItem(SHELL, new Item.Settings()));
        SHELL_ENTITY = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier("unbeta", "endersnail_shell"),
                FabricBlockEntityTypeBuilder.create(EndersnailShellBlockEntity::new, SHELL).build());
        SPAWN_EGG = Registry.register(Registries.ITEM, new Identifier("unbeta", "endersnail_spawn_egg"),
                new SpawnEggItem(SNAIL, 0x161616, 0x3FD15A, new Item.Settings()));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(SPAWN_EGG));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(e -> e.add(SHELL_ITEM));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.INGREDIENTS).register(e -> e.add(SHELL_ITEM));

        // Now and then at night with the other monsters, and far more often deep down.
        SpawnRestriction.register(SNAIL, SpawnRestriction.Location.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                (type, world, reason, pos, random) -> HostileEntity.canSpawnInDark(type, world, reason, pos, random)
                        && (reason != SpawnReason.NATURAL || pos.getY() < DEEP || random.nextInt(5) == 0));
        BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), SpawnGroup.MONSTER, SNAIL, 10, 1, 3);
    }
}
