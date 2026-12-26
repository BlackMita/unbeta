package net.unbeta.content.magnet;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * The Magnet: a darker iron block, half red and half dark blue. Not craftable: it's a stronghold or burnhold vault's prize
 * half the time (the Hookshot the other half).
 *
 * It draws dropped metal things to it the way experience flies to a player: gently from afar, harder up close. Held (in
 * either hand), it brings them right in: a player picks them up, and a mob swallows them into a pouch it drops when it
 * dies. Placed, it gathers them around itself, and anything within a block of it never despawns; but the more that
 * crowd around it, the shorter its reach grows, so a pile has to be collected sooner or later.
 */
public final class Magnets {

    private Magnets() {}

    public static MagnetBlock BLOCK;
    public static Item ITEM;
    public static BlockEntityType<MagnetBlockEntity> ENTITY;

    /** Reach, in blocks, with nothing gathered yet. */
    public static final double REACH = 8.0;

    public static void register() {
        BLOCK = Registry.register(Registries.BLOCK, new Identifier("unbeta", "magnet"),
                new MagnetBlock(AbstractBlock.Settings.create().mapColor(MapColor.IRON_GRAY).strength(5.0F, 6.0F).requiresTool()
                        .sounds(BlockSoundGroup.METAL)));
        ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta", "magnet"), new BlockItem(BLOCK, new Item.Settings().maxCount(1)));
        ENTITY = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier("unbeta", "magnet"),
                FabricBlockEntityTypeBuilder.create(MagnetBlockEntity::new, BLOCK).build());
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(e -> e.add(ITEM));
        // What a mob swallowed comes out when it dies.
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof MagnetPouch pouch)) return;
            for (ItemStack s : pouch.unbeta$pouch()) entity.dropStack(s);
            pouch.unbeta$pouch().clear();
        });
    }

    /** Metal, or with metal in it: going by its name (iron, gold, copper, chain, buckets, rails, anvils and the like). */
    public static boolean metallic(ItemStack stack) {
        if (stack.isEmpty() || stack.isOf(ITEM)) return false;
        String id = Registries.ITEM.getId(stack.getItem()).getPath();
        if (id.startsWith("wood") || id.startsWith("ice_") || id.contains("_ore") && !id.startsWith("raw_")) return false;
        for (String w : METAL) if (id.contains(w)) return true;
        return false;
    }

    private static final String[] METAL = {"iron", "gold", "copper", "netherite", "chain", "steel", "metal", "ingot", "nugget",
            "bucket", "minecart", "rail", "anvil", "hopper", "cauldron", "lantern", "bell", "compass", "clock", "shears", "shield",
            "tripwire_hook", "weighted_pressure_plate", "piston", "lightning_rod", "spyglass", "crossbow", "hookshot", "heavy_core",
            "smithing_template", "magnet"};

    /** Like the pull of experience on a player: faint at the edge, strong up close. */
    static void pull(ItemEntity item, Vec3d to, double reach) {
        Vec3d d = to.subtract(item.getPos().add(0, item.getHeight() / 2, 0));
        double dist = d.length();
        if (dist < 0.05 || dist > reach) return;
        double k = 1.0 - dist / reach;
        item.setVelocity(item.getVelocity().add(d.normalize().multiply(k * 0.05 + k * k * 0.1)));
        item.velocityDirty = true;
    }

    /** Held in either hand: metal flies to the holder (every tick, server side). */
    public static void held(LivingEntity holder) {
        if (!holder.getMainHandStack().isOf(ITEM) && !holder.getOffHandStack().isOf(ITEM) || holder.isSpectator() || !holder.isAlive()) return;
        Vec3d at = holder.getPos().add(0, holder.getHeight() * 0.4, 0);
        List<ItemEntity> items = holder.getWorld().getEntitiesByClass(ItemEntity.class, Box.of(at, REACH * 2, REACH * 2, REACH * 2),
                e -> e.isAlive() && metallic(e.getStack()) && !e.cannotPickup() && !thrownBy(e, holder));
        for (ItemEntity item : items) {
            pull(item, at, REACH);
            if (holder instanceof MobEntity mob && !(holder instanceof PlayerEntity) && item.getBoundingBox().intersects(holder.getBoundingBox().expand(0.6))) {
                ((MagnetPouch) mob).unbeta$pouch().add(item.getStack().copy());
                mob.setPersistent();
                mob.sendPickup(item, item.getStack().getCount());
                item.discard();
            }
        }
    }

    /** Something its holder threw away just now: let it go. */
    private static boolean thrownBy(ItemEntity item, LivingEntity holder) {
        return item.getItemAge() < 200 && item.getOwner() == holder;
    }
}
