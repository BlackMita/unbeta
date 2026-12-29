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
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cube planet mode (ported from the Cubism mod by Coolpick, MIT): the overworld is one cube, each of its six faces
 * a beta world, stored side by side (see {@link CubeLayout}). A world is a cube when it was made with the
 * "Cube Planet" world type (Unbeta's minecraft:normal preset, the default), whose overworld has the cube dimension type and the cube terrain settings. Its size
 * comes from the game rule unbetaCubeChunks when the world is first made, and is then saved with the world, so a
 * later change of the rule cannot tear the planet apart.
 */
public final class Cube {

    private Cube() {}

    private static final Logger LOG = LoggerFactory.getLogger("Unbeta Cube");

    public static final RegistryKey<DimensionType> DIMENSION_TYPE = RegistryKey.of(RegistryKeys.DIMENSION_TYPE, new Identifier("unbeta", "cube_overworld"));
    public static final RegistryKey<ChunkGeneratorSettings> SETTINGS = RegistryKey.of(RegistryKeys.CHUNK_GENERATOR_SETTINGS, new Identifier("unbeta", "cube"));

    public static final String RULE_NAME = "unbetaCubeChunks";
    public static GameRules.Key<GameRules.IntRule> RULE;
    /** Generate the whole planet when the world is first opened (see CubePregen). */
    public static GameRules.Key<GameRules.BooleanRule> PREGEN_RULE;

    /** The cube of the running server's overworld, or null when it is not a cube world. */
    private static volatile @Nullable CubeLayout layout;

    public static @Nullable CubeLayout layout() {
        CubeLayout preview = PREVIEW.get();
        return preview != null ? preview : layout;
    }

    public static boolean active() {
        return layout() != null;
    }

    /**
     * The planet being previewed by this thread (Customize Planet, before the world exists): while set, the cube's
     * terrain, climate and structure rules work for it, as they will in the world.
     */
    private static final ThreadLocal<CubeLayout> PREVIEW = new ThreadLocal<>();

    public static void preview(@Nullable CubeLayout l) {
        if (l == null) PREVIEW.remove();
        else PREVIEW.set(l);
    }

    /** The cube that the server told this client about when it joined, or null. */
    private static volatile @Nullable CubeLayout clientLayout;

    public static void setClientLayout(@Nullable CubeLayout l) {
        clientLayout = l;
    }

    /** The cube of a world: the overworld of a cube world, else null (the Nether and the End stay as they are). */
    public static @Nullable CubeLayout of(World world) {
        CubeLayout l = world.isClient() ? clientLayout : layout;
        return l != null && world.getRegistryKey() == World.OVERWORLD ? l : null;
    }

    /** Tells a joining player's game the size of the cube planet (0 when the world is not one). */
    public static final Identifier LAYOUT_PACKET = new Identifier("unbeta", "cube_layout");
    /** From a player's game: "I crossed an edge" (from, to, position before and after, look). */
    public static final Identifier CROSS_PACKET = new Identifier("unbeta", "cube_cross");
    /** From a player's game: "the boat I steer crossed an edge" (from, to, its position before and after, looks). */
    public static final Identifier CROSS_VEHICLE_PACKET = new Identifier("unbeta", "cube_cross_vehicle");

    public static boolean isCubeWorld(ServerWorld overworld) {
        return overworld.getDimensionEntry().matchesKey(DIMENSION_TYPE);
    }

    /** The planet type (CubePresets.Preset, by number): set in Customize Planet when the world is made. */
    public static GameRules.Key<GameRules.IntRule> TYPE_RULE;
    /** The face a new game starts on (CubeSpawn): one of CubeLayout.FACES by number, or CubeSpawn.RANDOM. */
    public static GameRules.Key<GameRules.IntRule> START_RULE;

    public static void register() {
        RULE = GameRuleRegistry.register(RULE_NAME, GameRules.Category.MISC,
                GameRuleFactory.createIntRule(Integer.getInteger("unbeta.cube.defaultChunks", CubeSizes.DEFAULT), CubeSizes.MIN, 4096, (server, rule) -> keepSaved(server)));
        CubeHoldPlacement.register();
        TYPE_RULE = GameRuleRegistry.register("unbetaCubePlanetType", GameRules.Category.MISC,
                GameRuleFactory.createIntRule(Integer.getInteger("unbeta.cube.planetType", 0), 0, 64));
        START_RULE = GameRuleRegistry.register("unbetaCubeStartFace", GameRules.Category.MISC,
                GameRuleFactory.createIntRule(Integer.getInteger("unbeta.cube.startFace", 0), 0, CubeSpawn.RANDOM));
        PREGEN_RULE = GameRuleRegistry.register("unbetaCubePregenerate", GameRules.Category.MISC,
                GameRuleFactory.createBooleanRule(Boolean.getBoolean("unbeta.cube.pregen")));

        ServerWorldEvents.LOAD.register((server, world) -> {
            if (world.getRegistryKey() != World.OVERWORLD) return;
            if (!isCubeWorld(world)) {
                layout = null;
                return;
            }
            Saved saved = saved(world);
            if (saved.chunks <= 0) {
                saved.chunks = Math.max(CubeSizes.MIN, world.getGameRules().getInt(RULE));
                saved.markDirty();
            }
            layout = new CubeLayout(saved.chunks);
            CubePresets.set(CubePresets.Preset.byIndex(world.getGameRules().getInt(TYPE_RULE)));
            CubePresets.seed(world.getSeed());
            if (world.getGameRules().getInt(RULE) != saved.chunks) world.getGameRules().get(RULE).set(saved.chunks, server);
            LOG.info("Cube planet: {} chunks across a face ({} blocks), {} blocks from the surface to the center.",
                    layout.diameterChunks, layout.radius * 2, layout.radius);
        });
        ServerWorldEvents.LOAD.register((server, world) -> {
            if (world.getRegistryKey() != net.minecraft.world.World.OVERWORLD) return;
            HoldPlan.open(CubeHolds.testerFor(world.getRegistryManager(), world.getChunkManager().getChunkGenerator(),
                    world.getChunkManager().getStructurePlacementCalculator(), world.getStructureTemplateManager(), world));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> HoldPlan.open(null));
        if (System.getProperty("unbeta.holds.survey") != null) ServerLifecycleEvents.SERVER_STARTED.register(HoldSurvey::run);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            layout = null;
            CubePresets.set(CubePresets.Preset.NORMAL);
        });
        if (Boolean.getBoolean("unbeta.planet.measure")) {
            ServerLifecycleEvents.SERVER_STARTED.register(server -> PlanetSampler.measure(server.getOverworld()));
        }
        if (Boolean.getBoolean("unbeta.cube.previewTest")) {
            ServerLifecycleEvents.SERVER_STARTED.register(server -> PlanetSampler.selfTest(server.getOverworld()));
        }
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            CubeLayout l = layout;
            net.minecraft.network.PacketByteBuf buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            buf.writeVarInt(l == null ? 0 : l.diameterChunks);
            sender.sendPacket(LAYOUT_PACKET, buf);
        });
        CubeServer.register();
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

    /** What is saved with a cube world: its size, and how far its pre-generation got. */
    public static Saved saved(ServerWorld overworld) {
        return overworld.getPersistentStateManager().getOrCreate(Saved::read, Saved::new, "unbeta_cube");
    }

    /** The cube size saved with the world. */
    public static final class Saved extends PersistentState {
        int chunks;
        /** Chunk columns pre-generated so far, in CubePregen's order; -1 once all are done. */
        public int pregenerated;

        static Saved read(NbtCompound nbt) {
            Saved s = new Saved();
            s.chunks = nbt.getInt("chunks");
            s.pregenerated = nbt.getInt("pregenerated");
            return s;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            nbt.putInt("chunks", this.chunks);
            nbt.putInt("pregenerated", this.pregenerated);
            return nbt;
        }
    }
}
