package net.unbeta.content.gravity;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.jetbrains.annotations.Nullable;

/**
 * The Heavy Core: a small, very heavy block. As an item it remembers a "down", a direction of the cube planet: the
 * ground of the face where it was last placed. Whoever carries it (a player, anywhere in their inventory, or a mob,
 * in hand or worn) is pulled toward that down instead of toward the ground under them, and keeps it over the edges
 * of the cube. A dropped one falls that way too. Only placing it as a block sets its down again; sealed in a pearl it
 * does nothing, but keeps its down.
 */
public final class HeavyCore {

    private HeavyCore() {}

    /** The item's down, as a direction of the cube (the frame of the top face). */
    public static final String NBT_DOWN = "UnbetaDown";

    public static Block BLOCK;
    public static Item ITEM;

    public static void register() {
        BLOCK = Registry.register(Registries.BLOCK, new Identifier("unbeta-content", "heavy_core"),
                new HeavyCoreBlock(AbstractBlock.Settings.create()
                        .mapColor(MapColor.IRON_GRAY)
                        .strength(10.0F, 1200.0F)
                        .sounds(BlockSoundGroup.NETHERITE)
                        .pistonBehavior(PistonBehavior.NORMAL)
                        .nonOpaque()));
        ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta-content", "heavy_core"),
                new HeavyCoreItem(BLOCK, new Item.Settings().maxCount(1)));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(ITEM));
        CubeGravity.register();
        BedrockCores.register();
    }

    /** The down a core remembers, or null for any other item and for a core never placed. */
    public static @Nullable Direction down(ItemStack stack) {
        if (stack.isEmpty() || !stack.isOf(ITEM)) return null;
        NbtCompound nbt = stack.getNbt();
        if (nbt == null || !nbt.contains(NBT_DOWN)) return null;
        return Direction.byName(nbt.getString(NBT_DOWN));
    }

    public static void setDown(ItemStack stack, Direction down) {
        stack.getOrCreateNbt().putString(NBT_DOWN, down.getName());
    }

    /** The down of the place a core is set: the ground of the face it is on (straight down off the cube planet). */
    public static Direction downAt(World world, BlockPos pos) {
        CubeLayout layout = Cube.of(world);
        if (layout == null || !layout.inRegion(pos.getX(), pos.getZ())) return Direction.DOWN;
        return layout.cubeDirection(layout.faceIndexAt(pos.getX()), Direction.DOWN);
    }

    /**
     * The down an entity is held to by a core it carries, or null. A player's whole inventory counts (the hand
     * first); a mob's hands and armor; a dropped core itself. The first core found wins.
     */
    public static @Nullable Direction heldDown(Entity e) {
        if (e instanceof ItemEntity item) return down(item.getStack());
        if (e instanceof PlayerEntity player) {
            if (player.isSpectator()) return null;
            PlayerInventory inv = player.getInventory();
            Direction d = down(inv.getMainHandStack());
            if (d != null) return d;
            for (ItemStack s : inv.offHand) if ((d = down(s)) != null) return d;
            for (ItemStack s : inv.main) if ((d = down(s)) != null) return d;
            for (ItemStack s : inv.armor) if ((d = down(s)) != null) return d;
            return null;
        }
        if (e instanceof LivingEntity living) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                Direction d = down(living.getEquippedStack(slot));
                if (d != null) return d;
            }
        }
        return null;
    }

    /**
     * True when an entity carries Heavy Cores of two or more different downs (cores never placed do not count). The
     * same places as heldDown: a player's whole inventory, a mob's hands and armor.
     */
    public static boolean differingDowns(Entity e) {
        Direction first = null;
        Iterable<ItemStack> stacks;
        if (e instanceof PlayerEntity player) {
            if (player.isSpectator()) return false;
            PlayerInventory inv = player.getInventory();
            java.util.List<ItemStack> all = new java.util.ArrayList<>(inv.main);
            all.addAll(inv.armor);
            all.addAll(inv.offHand);
            stacks = all;
        } else if (e instanceof LivingEntity living) {
            java.util.List<ItemStack> all = new java.util.ArrayList<>();
            for (EquipmentSlot slot : EquipmentSlot.values()) all.add(living.getEquippedStack(slot));
            stacks = all;
        } else {
            return false;
        }
        for (ItemStack s : stacks) {
            Direction d = down(s);
            if (d == null) continue;
            if (first == null) first = d;
            else if (d != first) return true;
        }
        return false;
    }

    /** The name of the face whose ground a down is (for the tooltip). */
    public static String faceKey(Direction down) {
        Direction up = down.getOpposite();
        for (int i = 0; i < CubeLayout.FACES.length; i++) if (CubeLayout.FACES[i] == up) return CubeLayout.FACE_KEYS[i];
        return "top";
    }

    static int floor(double v) {
        return MathHelper.floor(v);
    }
}
