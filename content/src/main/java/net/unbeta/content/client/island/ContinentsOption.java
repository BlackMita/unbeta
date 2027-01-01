package net.unbeta.content.client.island;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.GridWidget;
import net.minecraft.client.gui.widget.TextWidget;
import net.minecraft.text.Text;
import net.minecraft.world.gen.WorldPresets;
import net.unbeta.content.island.Continents;
import net.unbeta.content.island.Island;

/** "Continents: On / Off", beside Island Size (so that the page still fits a small screen): turns the Continents datapack on for the world being made. Greyed out for a cube planet or an island. */
public final class ContinentsOption {

    private ContinentsOption() {}

    private static final int LABEL = 104, BUTTON = 44;

    /** The Create New World screen, which can change its datapacks (CreateWorldPacksMixin). */
    public interface Packs {
        void unbeta$setPack(String file, boolean on);
    }

    /** Adds its label and button to a row, from this column on. */
    public static void add(CreateWorldScreen screen, GridWidget row, int column) {
        WorldCreator creator = screen.getWorldCreator();
        CyclingButtonWidget<Boolean> button = CyclingButtonWidget.onOffBuilder(on(creator))
                .omitKeyText()
                .build(0, 0, BUTTON, 20, Text.translatable("unbeta.continents"), (b, v) -> ((Packs) screen).unbeta$setPack(Continents.FILE, v));
        creator.addListener(c -> {
            if (button.getValue() != on(c)) button.setValue(on(c));
            update(button, c);
        });
        update(button, creator);
        TextWidget label = new TextWidget(LABEL, 20, Text.translatable("unbeta.continents"), MinecraftClient.getInstance().textRenderer).alignLeft();
        row.add(label, 0, column, row.copyPositioner().marginLeft(12));
        row.add(button, 0, column + 1);
    }

    private static void update(CyclingButtonWidget<Boolean> button, WorldCreator creator) {
        boolean cube = creator.getWorldType().preset() != null && creator.getWorldType().preset().matchesKey(WorldPresets.DEFAULT);
        boolean island = creator.getGameRules().getInt(Island.RULE) > 0;
        button.active = !cube && !island;
        button.setTooltip(Tooltip.of(Text.translatable("unbeta.continents.tooltip" + (cube ? ".cube" : island ? ".island" : ""))));
    }

    private static boolean on(WorldCreator creator) {
        return creator.getGeneratorOptionsHolder().dataConfiguration().dataPacks().getEnabled().contains(Continents.PACK);
    }
}
