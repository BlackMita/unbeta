package net.unbeta.content.burnhold;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.unbeta.content.bucket.BucketItems;
import net.unbeta.content.bucket.IceBuckets;

import java.util.Map;

/**
 * The burnhold's heat. Anyone inside one (below the volcano, in its cavern) has Heat Stroke: half a heart every 3
 * seconds unless they have Fire Resistance, and a shimmer over their sight. It goes when they leave.
 *
 * Superheated: a bucket of water in your inventory boils away at once, leaving the empty bucket.
 */
public final class Heat {

    private Heat() {}

    public static StatusEffect HEAT_STROKE;
    public static final RegistryKey<DamageType> DAMAGE = RegistryKey.of(RegistryKeys.DAMAGE_TYPE, new Identifier("unbeta", "heat_stroke"));
    /** Ticks between each half heart. */
    static final int HURT_EVERY = 60;

    private static Map<Item, Item> boiled;

    static void register() {
        HEAT_STROKE = Registry.register(Registries.STATUS_EFFECT, new Identifier("unbeta", "heat_stroke"),
                new StatusEffect(StatusEffectCategory.HARMFUL, 0xF2561D) {});
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 10 != 0) return;
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) tick(p, server.getTicks());
        });
    }

    private static void tick(ServerPlayerEntity player, int ticks) {
        if (player.isSpectator() || !player.isAlive() || !(player.getWorld() instanceof ServerWorld world)) return;
        BurnholdCavernPiece cavern = Burnholds.cavernAt(world, player.getBlockPos());
        if (cavern == null) {
            return;   // the effect runs out on its own, a moment after leaving
        }
        player.addStatusEffect(new StatusEffectInstance(HEAT_STROKE, 30, 0, true, false, true));
        superheat(world, player);
        if (ticks % HURT_EVERY == 0 && !player.isCreative() && !player.hasStatusEffect(StatusEffects.FIRE_RESISTANCE)) {
            player.damage(new DamageSource(world.getRegistryManager().get(RegistryKeys.DAMAGE_TYPE).entryOf(DAMAGE)), 1.0F);
        }
    }

    /** Water in any bucket boils away. */
    private static void superheat(ServerWorld world, PlayerEntity player) {
        if (boiled == null) {
            boiled = Map.of(Items.WATER_BUCKET, Items.BUCKET,
                    BucketItems.WOOD_WATER_BUCKET, BucketItems.WOOD_BUCKET,
                    BucketItems.COPPER_WATER_BUCKET, BucketItems.COPPER_BUCKET,
                    IceBuckets.ICE_WATER_BUCKET, IceBuckets.ICE_BUCKET);
        }
        PlayerInventory inv = player.getInventory();
        boolean hissed = false;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            Item empty = boiled.get(s.getItem());
            if (empty == null) continue;
            ItemStack out = new ItemStack(empty, s.getCount());
            if (s.hasNbt()) out.setNbt(s.getNbt().copy());   // keeps wear and the like
            inv.setStack(i, out);
            hissed = true;
        }
        if (hissed) {
            world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 0.7F, 1.6F);
            world.spawnParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
        }
    }
}
