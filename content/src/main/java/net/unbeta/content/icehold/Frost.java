package net.unbeta.content.icehold;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.EntityTypeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.minecraft.entity.Entity;

/** What the cold of a Freeze (its gusts, its rods, Freezicles) does to whoever and whatever it meets. */
public final class Frost {

    private Frost() {}

    /** Slowed for a moment, and frozen through at once: the hurt of it begins right away. A full set of leather keeps it out. */
    static void chill(LivingEntity e) {
        if (e.getType().isIn(EntityTypeTags.FREEZE_IMMUNE_ENTITY_TYPES) || e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) return;
        e.extinguish();
        e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1));
        if (leather(e) < 4) e.setFrozenTicks(Math.max(e.getFrozenTicks(), e.getMinFreezeDamageTicks() + 90));
    }

    public static int leather(LivingEntity e) {
        int n = 0;
        for (ItemStack s : e.getArmorItems()) if (s.isIn(ItemTags.FREEZE_IMMUNE_WEARABLES)) n++;
        return n;
    }

    /** The first water or lava on this stretch of its way, before anything solid; or null. */
    static BlockPos fluid(Entity e, Vec3d from, Vec3d to) {
        BlockHitResult hit = e.getWorld().raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, e));
        return hit.getType() == HitResult.Type.BLOCK && !e.getWorld().getFluidState(hit.getBlockPos()).isEmpty() ? hit.getBlockPos() : null;
    }

    /** Freezes this water or lava: still water to packed ice (or plain), running water to ice, still lava to obsidian, running lava to cobblestone. */
    static boolean freeze(ServerWorld world, BlockPos pos, boolean packed) {
        BlockState was = world.getBlockState(pos);
        FluidState f = was.getFluidState();
        BlockState to;
        if (f.isIn(FluidTags.WATER) && was.isOf(Blocks.WATER)) to = (f.isStill() && packed ? Blocks.PACKED_ICE : Blocks.ICE).getDefaultState();
        else if (f.isIn(FluidTags.LAVA) && was.isOf(Blocks.LAVA)) to = (f.isStill() ? Blocks.OBSIDIAN : Blocks.COBBLESTONE).getDefaultState();
        else return false;
        world.setBlockState(pos, to);
        if (f.isIn(FluidTags.LAVA)) world.syncWorldEvent(net.minecraft.world.WorldEvents.LAVA_EXTINGUISHED, pos, 0);
        burst(world, Vec3d.ofCenter(pos).add(0, 0.5, 0), 10);
        return true;
    }

    /** A puff of frost, and chips of ice. */
    static void burst(ServerWorld world, Vec3d at, int n) {
        world.spawnParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, n, 0.25, 0.25, 0.25, 0.06);
        world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.ICE.getDefaultState()), at.x, at.y, at.z, n, 0.15, 0.15, 0.15, 0.08);
    }

    static void shatter(World world, Vec3d at, float volume) {
        world.playSound(null, at.x, at.y, at.z, IceItems.SHATTER, SoundCategory.NEUTRAL, volume, 0.9F + world.random.nextFloat() * 0.3F);
    }
}
