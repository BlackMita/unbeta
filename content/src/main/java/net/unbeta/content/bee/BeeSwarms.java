package net.unbeta.content.bee;

import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.entity.BeehiveBlockEntity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

/** Bee swarms: registering them, their hives, and what makes them angry. */
public final class BeeSwarms {

    private BeeSwarms() {}

    public static EntityType<BeeSwarmEntity> SWARM;
    public static SoundEvent BUZZ_SOUND;
    public static SoundEvent ANGRY_SOUND;

    /** Most swarms one hive keeps. */
    public static final int PER_HIVE = 3;

    public static void register() {
        SWARM = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta", "bee_swarm"),
                FabricEntityTypeBuilder.<BeeSwarmEntity>create(SpawnGroup.CREATURE, BeeSwarmEntity::new)
                        .dimensions(EntityDimensions.fixed(0.9F, 0.9F)).fireImmune().trackRangeChunks(8).trackedUpdateRate(2).build());
        FabricDefaultAttributeRegistry.register(SWARM, BeeSwarmEntity.createAttributes());
        // Nests on tree trunks: about one chunk in four with trees has one.
        Identifier nest = new Identifier("unbeta", "bee_nest");
        Registry.register(Registries.FEATURE, nest, new BeeNestFeature());
        net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(net.fabricmc.fabric.api.biome.v1.BiomeSelectors.foundInOverworld(),
                net.minecraft.world.gen.GenerationStep.Feature.VEGETAL_DECORATION,
                net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.PLACED_FEATURE, nest));
        BUZZ_SOUND = sound("entity.bee_swarm.buzz");
        ANGRY_SOUND = sound("entity.bee_swarm.angry");

        // Going at a hive or nest angers the swarms around it.
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!world.isClient && world.getBlockState(pos).getBlock() instanceof BeehiveBlock) angerAround((ServerWorld) world, pos, player);
            return ActionResult.PASS;
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
            if (!world.isClient && state.getBlock() instanceof BeehiveBlock) angerAround((ServerWorld) world, pos, player);
        });
    }

    private static SoundEvent sound(String name) {
        Identifier id = new Identifier("unbeta", name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }

    static void angerAround(ServerWorld world, BlockPos hive, PlayerEntity player) {
        if (player.isCreative() || player.isSpectator()) return;
        for (BeeSwarmEntity s : world.getEntitiesByClass(BeeSwarmEntity.class, new Box(hive).expand(16), e -> true)) {
            if (hive.equals(s.home()) || s.squaredDistanceTo(hive.toCenterPos()) < 10 * 10) s.angerAt(player);
        }
    }

    /** Open flames: fire of any kind (obsidian fire too), Burnt's burning blocks, and lit torches, jack o'lanterns and campfires. */
    public static boolean isFlame(BlockState state) {
        Block b = state.getBlock();
        if (state.isAir()) return false;
        if (b instanceof AbstractFireBlock) return true;
        if (state.contains(Properties.LIT) && state.get(Properties.LIT)) {
            if (b instanceof net.unbeta.content.torch.UnbetaTorchBlock || b instanceof net.unbeta.content.torch.UnbetaWallTorchBlock
                    || b instanceof net.minecraft.block.CampfireBlock) return true;
        }
        if (b instanceof net.unbeta.content.jackolantern.UnbetaLitJackOLanternBlock) return true;
        Identifier id = Registries.BLOCK.getId(b);
        if (id.getNamespace().equals("burnt")) {
            String p = id.getPath();
            return p.contains("fire") || p.contains("flame") || p.contains("blazing") || p.contains("burning") || p.contains("ember");
        }
        return false;
    }

    /** A swarm came home with nectar: the hive fills a step (to look at only). */
    static void addHoney(ServerWorld world, BlockPos hive) {
        BlockState s = world.getBlockState(hive);
        if (!(s.getBlock() instanceof BeehiveBlock)) return;
        int level = s.get(BeehiveBlock.HONEY_LEVEL);
        if (level < BeehiveBlock.FULL_HONEY_LEVEL) world.setBlockState(hive, s.with(BeehiveBlock.HONEY_LEVEL, level + 1), Block.NOTIFY_ALL);
    }

    /**
     * Every so often a hive lets out a new swarm, up to three, by day, in fair weather and out of the cold, with someone
     * not too far off.
     */
    public static void hiveTick(World w, BlockPos pos, BlockState state) {
        if (!(w instanceof ServerWorld world)) return;
        long t = world.getTime() + (pos.asLong() & 0xFFF);
        if (t % 400 != 0) return;
        if (!world.isDay() || world.isRaining() || world.getBiome(pos).value().isCold(pos)) return;
        if (world.getClosestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 64, false) == null) return;
        int mine = world.getEntitiesByClass(BeeSwarmEntity.class, new Box(pos).expand(48), s -> pos.equals(s.home())).size();
        if (mine >= PER_HIVE) return;
        Direction facing = state.contains(Properties.HORIZONTAL_FACING) ? state.get(Properties.HORIZONTAL_FACING) : Direction.NORTH;
        BlockPos out = pos.offset(facing);
        if (BeeSwarmEntity.blocks(world, out) || !world.getFluidState(out).isEmpty()) return;
        BeeSwarmEntity swarm = SWARM.create(world);
        if (swarm == null) return;
        swarm.refreshPositionAndAngles(out.getX() + 0.5, out.getY() + 0.05, out.getZ() + 0.5, facing.asRotation(), 0);
        swarm.initialize(world, world.getLocalDifficulty(out), SpawnReason.STRUCTURE, null, null);
        swarm.setHome(pos);
        world.spawnEntity(swarm);
    }

    /**
     * Now and then a swarm builds a new nest on the side of a log close by, if its chunk has no hive or nest in it,
     * and moves in.
     */
    static void tryNewNest(ServerWorld world, BeeSwarmEntity swarm) {
        BlockPos c = swarm.getBlockPos();
        for (int i = 0; i < 24; i++) {
            BlockPos log = c.add(swarm.getRandom().nextInt(13) - 6, swarm.getRandom().nextInt(9) - 4, swarm.getRandom().nextInt(13) - 6);
            if (!world.isChunkLoaded(log)) continue;
            BlockState ls = world.getBlockState(log);
            if (!ls.isIn(BlockTags.LOGS) || !(ls.getBlock() instanceof PillarBlock) || ls.get(PillarBlock.AXIS) != Direction.Axis.Y) continue;
            Direction side = Direction.Type.HORIZONTAL.random(swarm.getRandom());
            BlockPos spot = log.offset(side);
            if (!world.getBlockState(spot).isAir() || !world.getBlockState(spot.offset(side)).isAir()) continue;
            if (hasHive(world.getWorldChunk(spot))) return;
            world.setBlockState(spot, Blocks.BEE_NEST.getDefaultState().with(BeehiveBlock.FACING, side), Block.NOTIFY_ALL);
            swarm.setHome(spot);
            return;
        }
    }

    private static boolean hasHive(WorldChunk chunk) {
        for (var be : chunk.getBlockEntities().values()) if (be instanceof BeehiveBlockEntity) return true;
        return false;
    }

    /** Spiders hunt bees before anything else. */
    public static boolean isPrey(LivingEntity e) {
        return e instanceof BeeSwarmEntity;
    }
}
