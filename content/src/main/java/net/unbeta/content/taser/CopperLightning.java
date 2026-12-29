package net.unbeta.content.taser;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lightning striking copper that's joined to more copper (a lightning rod on a copper block, or a
 * copper block touching others) runs through all of it. Everything touching that copper takes a
 * lightning strike's damage, and is thrown away from it twice as hard as a zombie cow's charge.
 * The taser's zap sounds once.
 *
 * <p>A Redstone Block that lightning strikes, or that touches copper (or a lightning rod) it runs through, goes off like
 * TNT, and leaves 3 to 6 redstone dust.
 */
public final class CopperLightning {

    private CopperLightning() {}

    private static final int MAX_COPPER = 1024;
    private static final int MAX_BLASTS = 48;
    private static final float DAMAGE = 5.0F;        // what a lightning strike does
    private static final double THROW = 5.0;         // a zombie cow's charge is 2.5

    public static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof LightningEntity bolt) strike(world, bolt);
        });
        ServerTickEvents.END_WORLD_TICK.register(CopperLightning::blow);
    }

    private static final Map<ServerWorld, Set<BlockPos>> FUSED = new java.util.WeakHashMap<>();

    /** Those struck this tick: all go off together, then all leave their dust (or one blast would burn the next one's). */
    private static void blow(ServerWorld world) {
        Set<BlockPos> all = FUSED.remove(world);
        if (all == null) return;
        all.removeIf(p -> !world.getBlockState(p).isOf(Blocks.REDSTONE_BLOCK));
        for (BlockPos p : all) world.setBlockState(p, Blocks.AIR.getDefaultState());
        for (BlockPos p : all) world.createExplosion(null, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 4, World.ExplosionSourceType.TNT);
        for (BlockPos p : all) {
            ItemEntity dust = new ItemEntity(world, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, new ItemStack(Items.REDSTONE, 3 + world.random.nextInt(4)));
            dust.setToDefaultPickupDelay();
            dust.setInvulnerable(true);     // the bolt is still striking: it would burn up
            world.spawnEntity(dust);
        }
    }

    private static void fuse(ServerWorld world, BlockPos pos) {
        Set<BlockPos> all = FUSED.computeIfAbsent(world, w -> new java.util.LinkedHashSet<>());
        if (all.size() < MAX_BLASTS && world.getBlockState(pos).isOf(Blocks.REDSTONE_BLOCK)) all.add(pos.toImmutable());
    }

    private static void strike(ServerWorld world, LightningEntity bolt) {
        BlockPos hit = BlockPos.ofFloored(bolt.getPos().subtract(0, 1.0E-6, 0));
        // Lightning fuses the sand it strikes into glass.
        net.minecraft.block.BlockState struck = world.getBlockState(hit);
        if (struck.isOf(net.minecraft.block.Blocks.SAND) || struck.isOf(net.minecraft.block.Blocks.RED_SAND)) {
            world.setBlockState(hit, net.minecraft.block.Blocks.GLASS.getDefaultState());
            return;
        }
        fuse(world, hit);
        if (!struck.isIn(Taser.CONDUCTS)) return;
        Set<BlockPos> copper = joined(world, hit);
        for (BlockPos p : copper) for (Direction d : Direction.values()) fuse(world, p.offset(d));
        if (copper.size() < 2) return;      // a lone copper block or a rod on nothing: just lightning

        Set<LivingEntity> shocked = new HashSet<>();
        List<BlockPos> touchedBy = new ArrayList<>();
        for (BlockPos p : copper) {
            for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new Box(p).expand(0.05),
                    e -> e.isAlive() && !e.isSpectator() && !(e instanceof PlayerEntity pl && pl.isCreative()))) {
                if (shocked.add(e)) touchedBy.add(p);
            }
        }
        world.playSound(null, hit, Taser.BUZZ, SoundCategory.WEATHER, 3.0F, 0.8F);
        int i = 0;
        for (LivingEntity e : shocked) {
            BlockPos from = touchedBy.get(i++);
            e.damage(world.getDamageSources().lightningBolt(), DAMAGE);
            Vec3d c = Vec3d.ofCenter(from);
            double dx = c.x - e.getX(), dz = c.z - e.getZ();
            if (dx * dx + dz * dz < 1.0E-4) {
                double a = world.random.nextDouble() * Math.PI * 2;
                dx = Math.cos(a);
                dz = Math.sin(a);
            }
            e.takeKnockback(THROW, dx, dz);
            e.velocityModified = true;
        }
    }

    /** Every copper block (and lightning rod) joined face to face with the one struck. */
    private static Set<BlockPos> joined(ServerWorld world, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        seen.add(start);
        q.add(start);
        while (!q.isEmpty() && seen.size() < MAX_COPPER) {
            BlockPos p = q.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.offset(d);
                if (!seen.contains(n) && world.getBlockState(n).isIn(Taser.CONDUCTS)) {
                    seen.add(n);
                    q.add(n);
                }
            }
        }
        return seen;
    }
}
