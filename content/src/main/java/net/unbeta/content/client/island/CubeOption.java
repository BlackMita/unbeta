package net.unbeta.content.client.island;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.GridWidget;
import net.minecraft.client.gui.widget.TextWidget;
import net.minecraft.text.Text;
import net.minecraft.world.GameRules;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeSizes;

import java.util.ArrayList;
import java.util.List;

/** "Cube Planet Size: Small", for the Cube Planet world type, laid out like the Island Size row. */
public final class CubeOption {

    private CubeOption() {}

    private static final int WIDTH = 310, BUTTON = 110;

    public static GridWidget row(WorldCreator creator) {
        int current = read(creator);
        List<Integer> values = new ArrayList<>();
        for (CubeSizes.Size s : CubeSizes.ALL) values.add(s.chunks());
        if (!values.contains(current)) {          // a size typed into the game rule by hand
            values.add(current);
            values.sort(Integer::compare);
        }
        CyclingButtonWidget<Integer> button = CyclingButtonWidget.<Integer>builder(CubeOption::label)
                .values(values)
                .initially(current)
                .omitKeyText()
                .tooltip(v -> Tooltip.of(Text.translatable("unbeta-content.cube.tooltip", v, v * 16)))
                .build(0, 0, BUTTON, 20, Text.translatable("unbeta-content.cube"), (b, v) -> write(creator, v));
        creator.addListener(c -> {
            int now = read(c);
            if (button.getValue() != now && values.contains(now)) button.setValue(now);
        });
        TextWidget label = new TextWidget(WIDTH - BUTTON, 20, Text.translatable("unbeta-content.cube"), MinecraftClient.getInstance().textRenderer).alignLeft();
        GridWidget row = new GridWidget();
        row.add(label, 0, 0, row.copyPositioner().marginLeft(1));
        row.add(button, 0, 1);
        return row;
    }

    /** The row for generating the whole planet when the world is made (off by default). */
    public static GridWidget pregenRow(WorldCreator creator) {
        CyclingButtonWidget<Boolean> button = CyclingButtonWidget.onOffBuilder(creator.getGameRules().getBoolean(Cube.PREGEN_RULE))
                .omitKeyText()
                .tooltip(v -> Tooltip.of(Text.translatable("unbeta-content.cube.pregen.tooltip")))
                .build(0, 0, BUTTON, 20, Text.translatable("unbeta-content.cube.pregen"), (b, v) -> {
                    GameRules rules = creator.getGameRules();
                    rules.get(Cube.PREGEN_RULE).set(v, null);
                    creator.setGameRules(rules);
                });
        creator.addListener(c -> {
            boolean now = c.getGameRules().getBoolean(Cube.PREGEN_RULE);
            if (button.getValue() != now) button.setValue(now);
        });
        TextWidget label = new TextWidget(WIDTH - BUTTON, 20, Text.translatable("unbeta-content.cube.pregen"), MinecraftClient.getInstance().textRenderer).alignLeft();
        GridWidget row = new GridWidget();
        row.add(label, 0, 0, row.copyPositioner().marginLeft(1));
        row.add(button, 0, 1);
        return row;
    }

    private static Text label(int chunks) {
        String key = CubeSizes.keyOf(chunks);
        return key == null ? Text.literal(String.valueOf(chunks))
                : Text.translatable("unbeta-content.cube.size." + key).append(Text.literal(" (" + chunks + ")"));
    }

    private static int read(WorldCreator creator) {
        return creator.getGameRules().getInt(Cube.RULE);
    }

    private static void write(WorldCreator creator, int chunks) {
        GameRules rules = creator.getGameRules();
        rules.get(Cube.RULE).set(chunks, null);
        creator.setGameRules(rules);
    }
}
