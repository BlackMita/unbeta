package net.unbeta.content.specs;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ArmorMaterial;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;

/**
 * Enderspecs: legendary dark green glasses, worn in the head slot. Not craftable: a Darkhold's prize (later, half the
 * time, with haunted villages' too). Night vision for as long as they're on, the world seen in the green of an Ender
 * eye; but anything bright is blinding through them (EnderspecsView): a torch close by, or daylight outdoors.
 */
public final class Enderspecs {

    private Enderspecs() {}

    public static Item ITEM;

    /** The night vision they give: kept topped up, and taken away with them (told apart from a potion's: no icon). */
    private static final int TOP_UP = 400;

    private static final ArmorMaterial MATERIAL = new ArmorMaterial() {
        @Override public int getDurability(ArmorItem.Type type) { return 0; }   // they never wear out
        @Override public int getProtection(ArmorItem.Type type) { return 1; }
        @Override public int getEnchantability() { return 10; }
        @Override public SoundEvent getEquipSound() { return SoundEvents.ITEM_ARMOR_EQUIP_LEATHER; }
        @Override public Ingredient getRepairIngredient() { return Ingredient.EMPTY; }
        @Override public String getName() { return "enderspecs"; }
        @Override public float getToughness() { return 0; }
        @Override public float getKnockbackResistance() { return 0; }
    };

    public static void register() {
        ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta", "enderspecs"),
                new ArmorItem(MATERIAL, ArmorItem.Type.HELMET, new Item.Settings().maxCount(1).rarity(Rarity.EPIC)));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> e.add(ITEM));
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.getTime() % 20 != 0) return;
            for (ServerPlayerEntity player : world.getPlayers()) {
                boolean on = player.getEquippedStack(EquipmentSlot.HEAD).isOf(ITEM);
                StatusEffectInstance nv = player.getStatusEffect(StatusEffects.NIGHT_VISION);
                if (on) {
                    if (nv == null || nv.getDuration() < TOP_UP - 40 && !nv.shouldShowIcon()) {
                        player.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, TOP_UP, 0, true, false, false));
                    }
                } else if (nv != null && !nv.shouldShowIcon() && nv.getDuration() <= TOP_UP) {
                    player.removeStatusEffect(StatusEffects.NIGHT_VISION);
                }
            }
        });
    }

    public static boolean worn(net.minecraft.entity.LivingEntity e) {
        return e != null && ITEM != null && e.getEquippedStack(EquipmentSlot.HEAD).isOf(ITEM);
    }
}
