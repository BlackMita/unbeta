package net.unbeta.content.rails;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.PlacedFeature;

public final class RailRegistry {

    public static final String MOD_ID = "unbeta-content";
    public static final Identifier FEATURE_ID = new Identifier(MOD_ID, "rail_segment");

    public static final RegistryKey<PlacedFeature> PLACED_KEY =
            RegistryKey.of(RegistryKeys.PLACED_FEATURE, new Identifier(MOD_ID, "rail_segment"));

    public static Feature<DefaultFeatureConfig> RAIL_SEGMENT;

    private RailRegistry() {}

    public static void register() {
        RAIL_SEGMENT = Registry.register(Registries.FEATURE, FEATURE_ID,
                new RailSegmentFeature(DefaultFeatureConfig.CODEC));

        // The plan is kept while a world is open, and forgotten with it.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> RailPlan.clear());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> RailPlan.clear());

        CrossingRails.register();
        // Stations' sullied chunks, noted on the server's own thread (the world is made on others).
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            Object[] e;
            while ((e = RailStation.SULLY.poll()) != null) {
                @SuppressWarnings("unchecked")
                var key = (net.minecraft.registry.RegistryKey<net.minecraft.world.World>) e[0];
                net.minecraft.server.world.ServerWorld world = server.getWorld(key);
                if (world == null) continue;
                var state = net.unbeta.content.zombie.SulliedChunkState.getOrCreate(world);
                net.minecraft.util.math.ChunkPos pos = (net.minecraft.util.math.ChunkPos) e[1];
                if (!state.hasMemory(pos)) state.remember(pos, net.unbeta.content.zombie.SulliedChunkState.ZOMBIE);
            }
        });
        RailCheck.register();

        // Rails belong to the overworld only. Built in the last step, after the trees, so the lines are cut clear
        // through them (the plan itself never looks at the world, only at the shape of the land).
        BiomeModifications.addFeature(
                BiomeSelectors.foundInOverworld(),
                GenerationStep.Feature.TOP_LAYER_MODIFICATION,
                PLACED_KEY);
    }
}
