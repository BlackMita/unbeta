package net.unbeta.content.chainmail;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ArmorMaterial;
import net.minecraft.item.ArmorMaterials;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.unbeta.content.train.Trains;

/**
 * Copper Chainmail: made of copper chains, it guards just as the (iron) chainmail does. Copper carries a taser's
 * charge, so a skeleton wearing any of it can be stunned (a bare skeleton just takes the darts).
 */
public final class CopperChainmail {

    private CopperChainmail() {}

    public static Item HELMET, CHESTPLATE, LEGGINGS, BOOTS;

    /** Chainmail's numbers exactly; its name finds its look (textures/models/armor/copper_chainmail_layer_N). */
    public static final ArmorMaterial MATERIAL = new ArmorMaterial() {
        @Override public int getDurability(ArmorItem.Type type) { return ArmorMaterials.CHAIN.getDurability(type); }
        @Override public int getProtection(ArmorItem.Type type) { return ArmorMaterials.CHAIN.getProtection(type); }
        @Override public int getEnchantability() { return ArmorMaterials.CHAIN.getEnchantability(); }
        @Override public SoundEvent getEquipSound() { return ArmorMaterials.CHAIN.getEquipSound(); }
        @Override public Ingredient getRepairIngredient() { return Ingredient.ofItems(Trains.COPPER_CHAIN_ITEM); }
        @Override public String getName() { return "copper_chainmail"; }
        @Override public float getToughness() { return ArmorMaterials.CHAIN.getToughness(); }
        @Override public float getKnockbackResistance() { return ArmorMaterials.CHAIN.getKnockbackResistance(); }
    };

    public static void register() {
        HELMET = item("copper_chainmail_helmet", ArmorItem.Type.HELMET);
        CHESTPLATE = item("copper_chainmail_chestplate", ArmorItem.Type.CHESTPLATE);
        LEGGINGS = item("copper_chainmail_leggings", ArmorItem.Type.LEGGINGS);
        BOOTS = item("copper_chainmail_boots", ArmorItem.Type.BOOTS);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> {
            e.addAfter(Items.CHAINMAIL_BOOTS, HELMET, CHESTPLATE, LEGGINGS, BOOTS);
        });
    }

    private static Item item(String name, ArmorItem.Type type) {
        return Registry.register(Registries.ITEM, new Identifier("unbeta-content", name), new ArmorItem(MATERIAL, type, new Item.Settings()));
    }

    /** Is this one wearing at least one piece of copper chainmail? */
    public static boolean wearsCopper(LivingEntity e) {
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack worn = e.getEquippedStack(slot);
            if (worn.getItem() instanceof ArmorItem armor && armor.getMaterial() == MATERIAL) return true;
        }
        return false;
    }
}
