package net.unbeta.content.haunted;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.DefaultParticleType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;

import java.util.HashSet;
import java.util.Set;

/**
 * Blood Totem: legendary, not craftable, the prize of half the vaults on the ground (Darkholds and Haunted Villages).
 * It saves its holder from death just as a Totem of Undying does (BloodTotemMixin), only in red. One from a Haunted
 * Village remembers it, and whether it has been carried out of there.
 */
public final class BloodTotem {

    private BloodTotem() {}

    public static final Identifier USED = new Identifier("unbeta", "blood_totem_used");
    private static final String HAUNTED = "unbeta_haunted", FOLLOWED = "unbeta_followed";
    public static Item ITEM;
    public static DefaultParticleType PARTICLE;

    public static void register() {
        ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta", "blood_totem"), new Item(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)));
        PARTICLE = Registry.register(Registries.PARTICLE_TYPE, new Identifier("unbeta", "blood_totem"), FabricParticleTypes.simple());
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> e.add(ITEM));
    }

    /** Marks one as from a Haunted Village's vault. */
    public static void haunt(ItemStack stack) {
        stack.getOrCreateNbt().putBoolean(HAUNTED, true);
    }

    static boolean haunted(ItemStack s) {
        return s.isOf(ITEM) && s.hasNbt() && s.getNbt().getBoolean(HAUNTED);
    }

    static boolean followed(ItemStack s) {
        return s.getNbt().getBoolean(FOLLOWED);
    }

    static void follow(ItemStack s) {
        s.getOrCreateNbt().putBoolean(FOLLOWED, true);
    }

    /** Shows it to everyone who can see its holder (instead of the green of the other totem). */
    public static void show(Entity holder) {
        Set<ServerPlayerEntity> all = new HashSet<>(PlayerLookup.tracking(holder));
        if (holder instanceof ServerPlayerEntity self) all.add(self);
        for (ServerPlayerEntity p : all) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeVarInt(holder.getId());
            ServerPlayNetworking.send(p, USED, buf);
        }
    }
}
