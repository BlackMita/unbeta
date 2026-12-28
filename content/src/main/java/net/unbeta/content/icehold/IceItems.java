package net.unbeta.content.icehold;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.ArrowItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.stat.Stats;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

/** Freeze Rods (dropped by Freezes; thrown, they burst into a gust) and Freezicles (arrows of ice made with them). */
public final class IceItems {

    private IceItems() {}

    public static Item FREEZE_ROD, FREEZICLE;
    public static SoundEvent GUST, SHATTER, AMBIENT, HURT, DEATH;

    private static Identifier id(String path) {
        return new Identifier("unbeta", path);
    }

    private static SoundEvent sound(String path) {
        return Registry.register(Registries.SOUND_EVENT, id(path), SoundEvent.of(id(path)));
    }

    static void register() {
        GUST = sound("freeze_gust");
        SHATTER = sound("freezicle_shatter");
        AMBIENT = sound("freeze_ambient");
        HURT = sound("freeze_hurt");
        DEATH = sound("freeze_death");
        GustEntity.TYPE = Registry.register(Registries.ENTITY_TYPE, id("gust"), FabricEntityTypeBuilder.<GustEntity>create(SpawnGroup.MISC, GustEntity::new)
                .dimensions(EntityDimensions.fixed(0.4F, 0.4F)).trackRangeChunks(5).trackedUpdateRate(5).build());
        FreezicleEntity.TYPE = Registry.register(Registries.ENTITY_TYPE, id("freezicle"), FabricEntityTypeBuilder.<FreezicleEntity>create(SpawnGroup.MISC, FreezicleEntity::new)
                .dimensions(EntityDimensions.fixed(0.5F, 0.5F)).trackRangeChunks(4).trackedUpdateRate(20).build());
        FREEZE_ROD = Registry.register(Registries.ITEM, id("freeze_rod"), new Rod(new Item.Settings()));
        FREEZICLE = Registry.register(Registries.ITEM, id("freezicle"), new Freezicle(new Item.Settings()));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> {
            e.add(FREEZE_ROD);
            e.add(FREEZICLE);
        });
    }

    private static final class Rod extends Item {
        Rod(Settings settings) {
            super(settings);
        }

        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            ItemStack stack = user.getStackInHand(hand);
            world.playSound(null, user.getX(), user.getY(), user.getZ(), GUST, SoundCategory.PLAYERS, 0.7F, 1.1F + world.random.nextFloat() * 0.2F);
            if (!world.isClient) {
                GustEntity gust = new GustEntity(world, user);
                gust.setVelocity(user, user.getPitch(), user.getYaw(), 0, 1.5F, 1);
                world.spawnEntity(gust);
            }
            user.getItemCooldownManager().set(this, 8);
            user.incrementStat(Stats.USED.getOrCreateStat(this));
            if (!user.getAbilities().creativeMode) stack.decrement(1);
            return TypedActionResult.success(stack, world.isClient);
        }
    }

    private static final class Freezicle extends ArrowItem {
        Freezicle(Settings settings) {
            super(settings);
        }

        @Override
        public PersistentProjectileEntity createArrow(World world, ItemStack stack, LivingEntity shooter) {
            return new FreezicleEntity(world, shooter);
        }
    }
}
