package net.unbeta.content.enderpost;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/** The Enderpost: the Darkhold's stationary, unkillable, experience-hungry watcher. */
public final class EnderpostRegistry {

    public static EntityType<EnderpostEntity> ENDERPOST;

    private EnderpostRegistry() {}

    public static void register() {
        ENDERPOST = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "enderpost"),
                FabricEntityTypeBuilder.<EnderpostEntity>create(SpawnGroup.MONSTER, EnderpostEntity::new)
                        .dimensions(EntityDimensions.fixed(0.9F, 3.0F))
                        .fireImmune().trackRangeChunks(8).trackedUpdateRate(1).build());
        FabricDefaultAttributeRegistry.register(ENDERPOST, EnderpostEntity.createAttributes());
    }
}
