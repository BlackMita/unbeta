package net.unbeta.content.honey;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.PistonBlock;
import net.minecraft.item.BlockItem;
import net.minecraft.item.FoodComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/**
 * Honey (Unbeta's answer to the honey bottle: there are no glass bottles) and the Slimy Piston.
 * <ul>
 *   <li>Honey: from bee hives and nests (3 to 9 each), eaten for 2 hunger and 2 saturation, 9 to a Honey Block and
 *       back. A sticky piston is a piston and honey now.</li>
 *   <li>Slimy Piston (a piston and a slime ball): pushes like a piston, but what it pushes keeps sliding on (see
 *       {@link SlimySlide}).</li>
 * </ul>
 */
public final class Honey {

    private Honey() {}

    public static Item HONEY;
    public static Block SLIMY_PISTON;
    public static Item SLIMY_PISTON_ITEM;

    public static void register() {
        HONEY = Registry.register(Registries.ITEM, new Identifier("unbeta-content", "honey"),
                new Item(new Item.Settings().food(new FoodComponent.Builder().hunger(2).saturationModifier(0.5F).build())));
        SLIMY_PISTON = Registry.register(Registries.BLOCK, new Identifier("unbeta-content", "slimy_piston"),
                new PistonBlock(false, AbstractBlock.Settings.copy(Blocks.PISTON)));
        SLIMY_PISTON_ITEM = Registry.register(Registries.ITEM, new Identifier("unbeta-content", "slimy_piston"),
                new BlockItem(SLIMY_PISTON, new Item.Settings()));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FOOD_AND_DRINK).register(e -> e.addAfter(Items.HONEY_BOTTLE, HONEY));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.INGREDIENTS).register(e -> e.addAfter(Items.SLIME_BALL, HONEY));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.REDSTONE).register(e -> e.addAfter(Items.STICKY_PISTON, SLIMY_PISTON_ITEM));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(e -> {
            e.add(Items.PISTON);
            e.add(Items.STICKY_PISTON);
            e.add(SLIMY_PISTON_ITEM);
        });
        SlimySlide.register();
    }

    public static boolean isSlimy(net.minecraft.block.BlockState state) {
        return SLIMY_PISTON != null && state.isOf(SLIMY_PISTON);
    }
}
