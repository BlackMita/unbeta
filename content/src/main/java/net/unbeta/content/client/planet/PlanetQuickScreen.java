package net.unbeta.content.client.planet;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.world.biome.Biome;

import java.util.List;
import java.util.function.Predicate;

/**
 * Quick Search, from Customize Planet: ready-made sets of biomes to look for. Picking one ticks exactly those
 * biomes and starts the search (it only picks a seed; the world is what that seed gives).
 */
final class PlanetQuickScreen extends Screen {

    /** A ready-made search: biomes whose name contains any of these words. */
    private record Quick(String id, List<String> words) {
        Predicate<RegistryEntry<Biome>> biomes() {
            return b -> {
                String path = b.getKey().map(k -> k.getValue().getPath()).orElse("");
                if (this.words.contains("*")) return true;
                for (String w : this.words) {
                    // "desert" alone must not take "ice_desert".
                    if (w.equals("desert") ? path.endsWith("desert") && !path.contains("ice_desert") : path.contains(w)) return true;
                }
                return false;
            };
        }
    }

    private static final List<Quick> QUICKS = List.of(
            new Quick("every_biome", List.of("*")),
            new Quick("snow_and_sand", List.of("tundra", "ice_desert", "desert")),
            new Quick("every_forest", List.of("forest", "rainforest", "taiga")),
            new Quick("warm_and_wet", List.of("rainforest", "swamp")),
            new Quick("frozen", List.of("tundra", "ice_desert", "taiga", "frozen_ocean")),
            new Quick("dry", List.of("desert", "savanna", "shrubland")));

    private final PlanetScreen parent;

    PlanetQuickScreen(PlanetScreen parent) {
        super(Text.translatable("unbeta-content.planet.quick.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int y = 40;
        for (Quick q : QUICKS) {
            this.addDrawableChild(ButtonWidget.builder(Text.translatable("unbeta-content.planet.quick." + q.id), b -> {
                        if (this.client != null) this.client.setScreen(this.parent);
                        this.parent.quickSearch(q.biomes(), k -> false);
                    }).dimensions(this.width / 2 - 100, y, 200, 20)
                    .tooltip(Tooltip.of(Text.translatable("unbeta-content.planet.quick." + q.id + ".tooltip"))).build());
            y += 24;
        }
        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.BACK, b -> this.close()).dimensions(this.width / 2 - 100, y + 10, 200, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx);
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 0xFFFFFF);
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.translatable("unbeta-content.planet.quick.note"), this.width / 2, 24, 0xA0A0A0);
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        if (this.client != null) this.client.setScreen(this.parent);
    }
}
