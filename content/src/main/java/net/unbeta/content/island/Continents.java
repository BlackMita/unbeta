package net.unbeta.content.island;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.unbeta.content.UnbetaContent;
import net.unbeta.content.cube.Cube;
import org.jetbrains.annotations.Nullable;

/**
 * Worlds of continents and oceans, by the Continents datapack (Stardust Labs; shipped whole and unchanged in
 * unbeta_bundled_datapacks, and put in a world only when chosen as it is made). The pack says how far inland each place of the
 * overworld is, for the game's own terrain; Beta terrain takes no notice of that. So, while the pack is on, its map is
 * asked here, and Moderner Beta's ground is sunk wherever it says sea. Land is left as Beta makes it.
 */
public final class Continents {

    private Continents() {}

    /** The datapack's file, in the jar and in a world's datapacks folder; the game lists it as file/... */
    public static final String FILE = "DATA_PACK_Continents_v1.1.14.zip", PACK = "file/" + FILE;

    /** The game's own levels of "how far inland": the shore, land proper, and where the sea is at its full depth. */
    private static final double SHORE = -0.19, LAND = -0.11, SEA = -0.34;
    /** What the ground's density drops by out at sea, and gains inland (which closes most of Beta's own small seas). */
    private static final double SINK = 150, LIFT = 28;

    private static volatile @Nullable DensityFunction inland;

    public static void register() {
        ServerWorldEvents.LOAD.register((server, world) -> {
            if (world.getRegistryKey() == World.OVERWORLD) read(world);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> inland = null);
    }

    private static void read(ServerWorld world) {
        inland = null;
        var registries = world.getRegistryManager();
        // However it was put on (the switch, the Data Packs screen, a server's settings): if it's there, it counts.
        if (!registries.get(RegistryKeys.DENSITY_FUNCTION).containsId(new Identifier("continents", "islands"))) return;
        ChunkGeneratorSettings vanilla = registries.get(RegistryKeys.CHUNK_GENERATOR_SETTINGS).get(ChunkGeneratorSettings.OVERWORLD);
        if (vanilla == null) return;
        inland = NoiseConfig.create(vanilla, registries.getWrapperOrThrow(RegistryKeys.NOISE_PARAMETERS), world.getSeed()).getNoiseRouter().continents();
        if (active()) UnbetaContent.LOG.info("[Unbeta] Continents: on");
    }

    /** A cube planet or an island has its own seas. */
    public static boolean active() {
        return inland != null && !Cube.active() && !Island.active();
    }

    /** How far inland: about -0.19 is the shore, more is land, less is sea. */
    private static double inland(double x, double z) {
        DensityFunction f = inland;
        return f == null ? 1 : f.sample(new DensityFunction.UnblendedNoisePos((int) Math.floor(x), 0, (int) Math.floor(z)));
    }

    private static double smooth(double from, double to, double v) {
        double t = Math.max(0, Math.min(1, (v - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    /** What is added to Moderner Beta's terrain density here. */
    public static double densityOffset(double x, double z) {
        double c = inland(x, z);
        return LIFT * smooth(SHORE, LAND, c) - SINK * smooth(SHORE, SEA, c);
    }
}
