package net.unbeta.content.cube;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameRules;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.WorldPreset;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cube planet mode (ported from the Cubism mod by Coolpick, MIT): the overworld is one cube, each of its six faces
 * a beta world, stored side by side (see {@link CubeLayout}). A world is a cube when it was made with the
 * "Cube Planet" world type, whose overworld has the cube dimension type and the cube terrain settings. Its size
 * comes from the game rule unbetaCubeChunks when the world is first made, and is then saved with the world, so a
 * later change of the rule cannot tear the planet apart.
 */
public final class Cube {

    private Cube() {}

    private static final Logger LOG = LoggerFactory.getLogger("Unbeta Cube");

    public static final RegistryKey<WorldPreset> PRESET = RegistryKey.of(RegistryKeys.WORLD_PRESET, new Identifier("unbeta-content", "cube"));
    public static final RegistryKey<DimensionType> DIMENSION_TYPE = RegistryKey.of(RegistryKeys.DIMENSION_TYPE, new Identifier("unbeta-content", "cube_overworld"));
    public static final RegistryKey<ChunkGeneratorSettings> SETTINGS = RegistryKey.of(RegistryKeys.CHUNK_GENERATOR_SETTINGS, new Identifier("unbeta-content", "cube"));

    public static final String RULE_NAME = "unbetaCubeChunks";
    public static GameRules.Key<GameRules.IntRule> RULE;

    /** The cube of the running server's overworld, or null when it is not a cube world. */
    private static volatile @Nullable CubeLayout layout;

    public static @Nullable CubeLayout layout() {
        return layout;
    }

    public static boolean active() {
        return layout != null;
    }

    /** The cube of a world: the overworld of a cube world, else null (the Nether and the End stay as they are). */
    public static @Nullable CubeLayout of(World world) {
        CubeLayout l = layout;
        return l != null && world.getRegistryKey() == World.OVERWORLD ? l : null;
    }

    public static boolean isCubeWorld(ServerWorld overworld) {
        return overworld.getDimensionEntry().matchesKey(DIMENSION_TYPE);
    }

    public static void register() {
        RULE = GameRuleRegistry.register(RULE_NAME, GameRules.Category.MISC,
                GameRuleFactory.createIntRule(Integer.getInteger("unbeta.cube.defaultChunks", CubeSizes.DEFAULT), CubeSizes.MIN, 4096, (server, rule) -> keepSaved(server)));

        ServerWorldEvents.LOAD.register((server, world) -> {
            if (world.getRegistryKey() != World.OVERWORLD) return;
            if (!isCubeWorld(world)) {
                layout = null;
                return;
            }
            Saved saved = world.getPersistentStateManager().getOrCreate(Saved::read, Saved::new, "unbeta_cube");
            if (saved.chunks <= 0) {
                saved.chunks = Math.max(CubeSizes.MIN, world.getGameRules().getInt(RULE));
                saved.markDirty();
            }
            layout = new CubeLayout(saved.chunks);
            if (world.getGameRules().getInt(RULE) != saved.chunks) world.getGameRules().get(RULE).set(saved.chunks, server);
            LOG.info("Cube planet: {} chunks across a face ({} blocks), {} blocks from the surface to the center.",
                    layout.diameterChunks, layout.radius * 2, layout.radius);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> layout = null);
    }

    /** The size of a cube world is fixed once made: a change of the game rule is put back. */
    private static void keepSaved(MinecraftServer server) {
        CubeLayout l = layout;
        if (l == null) return;
        GameRules.IntRule rule = server.getOverworld().getGameRules().get(RULE);
        if (rule.get() != l.diameterChunks) {
            rule.set(l.diameterChunks, server);
            LOG.warn("The size of a cube planet is fixed when the world is made; {} stays {}.", RULE_NAME, l.diameterChunks);
        }
    }

    /** The cube size saved with the world. */
    private static final class Saved extends PersistentState {
        int chunks;

        static Saved read(NbtCompound nbt) {
            Saved s = new Saved();
            s.chunks = nbt.getInt("chunks");
            return s;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            nbt.putInt("chunks", this.chunks);
            return nbt;
        }
    }
}
