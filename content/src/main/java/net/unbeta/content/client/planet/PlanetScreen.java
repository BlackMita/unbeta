package net.unbeta.content.client.planet;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.structure.StructureSet;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.unbeta.content.client.island.CubeOption;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeSizes;
import net.unbeta.content.cube.PlanetSampler;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Customize Planet, opened from the Customize button of the Create New World screen for the Cube Planet world type.
 * The middle shows the planet of the seed, coloured by biome, turning (drag to turn it). The left list has the
 * planet's biomes and the right list its structures: white ones the seed has, grey ones it lacks. Below are the
 * seed and the planet's size. Done writes both into the new world.
 */
public final class PlanetScreen extends Screen {

    private static final int SIDE = 120;
    private static final int GAP = 8;
    private static final int TOP = 28;
    private static final int BOTTOM = 56;
    /** Ticks after the last key before a typed seed is mapped. */
    private static final int TYPING_PAUSE = 12;
    private static final int WHITE = 0xFFFFFF, GREY = 0x707070, DIM = 0xA0A0A0;
    private static final int THREADS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 2));
    private static final ExecutorService POOL = Executors.newFixedThreadPool(THREADS, r -> {
        Thread t = new Thread(r, "Unbeta planet preview");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private final CreateWorldScreen parent;
    private final WorldCreator creator;
    private final ChunkGenerator template;
    private final DynamicRegistryManager registries;
    private String seedText;
    private int chunks;
    private @Nullable PlanetMap map;
    private int typingTicks = -1;

    private TextFieldWidget seedBox;
    private float yaw = 35, pitch = 25;
    private boolean dragging;
    private long lastFrame = Util.getMeasuringTimeMs();
    private int scrollLeft, scrollRight;

    public PlanetScreen(CreateWorldScreen parent, ChunkGenerator template, DynamicRegistryManager registries) {
        super(Text.translatable("unbeta-content.planet.title"));
        this.parent = parent;
        this.creator = parent.getWorldCreator();
        this.template = template;
        this.registries = registries;
        this.seedText = this.creator.getSeed();
        if (this.seedText.isBlank()) this.seedText = String.valueOf(new Random().nextLong());
        this.chunks = this.creator.getGameRules().getInt(net.unbeta.content.cube.Cube.RULE);
    }

    @Override
    protected void init() {
        int y = this.height - BOTTOM + 6;
        int left = this.width / 2 - 155;
        this.seedBox = new TextFieldWidget(this.textRenderer, left + 40, y, 160, 20, Text.translatable("selectWorld.enterSeed"));
        this.seedBox.setMaxLength(32);
        this.seedBox.setText(this.seedText);
        this.seedBox.setChangedListener(text -> {
            this.seedText = text;
            this.typingTicks = TYPING_PAUSE;
        });
        this.addDrawableChild(this.seedBox);
        this.addDrawableChild(ButtonWidget.builder(Text.translatable("unbeta-content.planet.random"), b -> {
            this.seedBox.setText(String.valueOf(new Random().nextLong()));
            this.typingTicks = 0;
        }).dimensions(left + 204, y, 106, 20).tooltip(Tooltip.of(Text.translatable("unbeta-content.planet.random.tooltip"))).build());

        List<Integer> sizes = new ArrayList<>();
        for (CubeSizes.Size s : CubeSizes.ALL) sizes.add(s.chunks());
        if (!sizes.contains(this.chunks)) {
            sizes.add(this.chunks);
            sizes.sort(Integer::compare);
        }
        int y2 = y + 24;
        this.addDrawableChild(CyclingButtonWidget.<Integer>builder(PlanetScreen::sizeLabel).values(sizes).initially(this.chunks)
                .tooltip(v -> Tooltip.of(Text.translatable("unbeta-content.cube.tooltip", v, v * 16)))
                .build(left, y2, 150, 20, Text.translatable("unbeta-content.planet.size"), (b, v) -> {
                    this.chunks = v;
                    this.remap();
                }));
        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> this.done()).dimensions(left + 160, y2, 74, 20).build());
        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.CANCEL, b -> this.close()).dimensions(left + 236, y2, 74, 20).build());
        if (this.map == null) this.remap();
    }

    private static Text sizeLabel(int chunks) {
        String key = CubeSizes.keyOf(chunks);
        return key == null ? Text.literal(String.valueOf(chunks)) : Text.translatable("unbeta-content.cube.size." + key);
    }

    /** Starts mapping the planet of the current seed and size (stopping any mapping under way). */
    private void remap() {
        if (this.map != null) this.map.cancelled = true;
        this.typingTicks = -1;
        this.map = new PlanetMap(seedOf(this.seedText), this.chunks);
        this.map.start(this.template, this.registries, POOL, THREADS);
        this.scrollLeft = this.scrollRight = 0;
    }

    /** The seed a typed text stands for, as the game reads the seed box (a number, or the hash of words). */
    static long seedOf(String text) {
        OptionalLong parsed = GeneratorOptions.parseSeed(text);
        return parsed.isPresent() ? parsed.getAsLong() : new Random().nextLong();
    }

    private void done() {
        this.creator.setSeed(this.seedText);
        CubeOption.write(this.creator, this.chunks);
        this.close();
    }

    @Override
    public void close() {
        if (this.map != null) this.map.cancelled = true;
        if (this.client != null) this.client.setScreen(this.parent);
    }

    @Override
    public void tick() {
        this.seedBox.tick();
        if (this.typingTicks > 0 && --this.typingTicks == 0) this.remap();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx);
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 10, WHITE);
        PlanetMap m = this.map;
        long now = Util.getMeasuringTimeMs();
        if (!this.dragging) this.yaw += (now - this.lastFrame) * 0.006F;
        this.lastFrame = now;
        if (m != null) {
            this.drawPlanet(ctx, m);
            this.drawBiomes(ctx, m);
            this.drawStructures(ctx, m);
            this.drawProgress(ctx, m);
        }
        ctx.drawTextWithShadow(this.textRenderer, Text.translatable("unbeta-content.planet.seed"), this.width / 2 - 155, this.height - BOTTOM + 12, DIM);
        super.render(ctx, mouseX, mouseY, delta);
    }

    private int previewLeft() {
        return GAP + SIDE + GAP;
    }

    private int previewRight() {
        return this.width - GAP - SIDE - GAP;
    }

    private void drawPlanet(DrawContext ctx, PlanetMap m) {
        int x0 = this.previewLeft(), x1 = this.previewRight(), y0 = TOP, y1 = this.height - BOTTOM - 4;
        float cx = (x0 + x1) / 2.0F, cy = (y0 + y1) / 2.0F;
        // The cube's corners are sqrt(3) from its middle: leave room for them as it turns.
        float scale = Math.min(x1 - x0, y1 - y0) / 2.0F / 1.8F;
        Quaternionf turn = new Quaternionf().rotateX((float) Math.toRadians(this.pitch)).rotateY((float) Math.toRadians(this.yaw));
        Vector3f light = new Vector3f(-0.4F, 0.8F, 0.6F).normalize();
        List<RegistryEntry<Biome>> palette;
        synchronized (m.palette) {
            palette = new ArrayList<>(m.palette);
        }
        int[] colors = new int[palette.size()];
        for (int i = 0; i < colors.length; i++) colors[i] = PlanetColors.of(palette.get(i));

        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        RenderSystem.enableDepthTest();
        RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        // The screen's y runs downward, which turns every face inside out for the game's culling: draw both sides.
        RenderSystem.disableCull();
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int n = m.cells;
        CubeLayout layout = m.layout;
        int[] c = new int[3];
        Vector3f[] corner = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        for (int f = 0; f < CubeLayout.FACES.length; f++) {
            // The face's outward direction, turned: faces turned away are not drawn.
            Vector3f normal = new Vector3f(CubeLayout.FACES[f].getOffsetX(), CubeLayout.FACES[f].getOffsetY(), CubeLayout.FACES[f].getOffsetZ());
            turn.transform(normal);
            if (normal.z < -0.05F) continue;
            float shade = 0.72F + 0.28F * Math.max(0.0F, normal.dot(light));
            int[] rot = layout.rotation(f);
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    int b = m.shown(f, i, j);
                    int rgb = b < 0 || b >= colors.length ? 0x303030 : colors[b];
                    float u0 = -1 + 2.0F * i / n, u1 = -1 + 2.0F * (i + 1) / n;
                    float v0 = -1 + 2.0F * j / n, v1 = -1 + 2.0F * (j + 1) / n;
                    place(rot, u0, v0, corner[0]);
                    place(rot, u1, v0, corner[1]);
                    place(rot, u1, v1, corner[2]);
                    place(rot, u0, v1, corner[3]);
                    int r = (int) (((rgb >> 16) & 255) * shade), g = (int) (((rgb >> 8) & 255) * shade), bl = (int) ((rgb & 255) * shade);
                    for (Vector3f p : corner) {
                        turn.transform(p);
                        buf.vertex(mat, cx + p.x * scale, cy - p.y * scale, 200 + p.z * scale).color(r, g, bl, 255).next();
                    }
                }
            }
        }
        BufferRenderer.drawWithGlobalProgram(buf.end());
        RenderSystem.enableCull();
        RenderSystem.disableDepthTest();
    }

    /** A spot of the top face (u, v from -1 to 1), carried onto a face by its rotation, on a cube 2 across. */
    private static void place(int[] rot, float u, float v, Vector3f out) {
        // Storage frame of a face: x along it, y out of it, z along it; the rotation takes it to the cube.
        out.set(rot[0] * u + rot[1] + rot[2] * v, rot[3] * u + rot[4] + rot[5] * v, rot[6] * u + rot[7] + rot[8] * v);
    }

    private void drawBiomes(DrawContext ctx, PlanetMap m) {
        int x = GAP, y = TOP;
        ctx.drawTextWithShadow(this.textRenderer, Text.translatable("unbeta-content.planet.biomes").formatted(Formatting.UNDERLINE), x, y, WHITE);
        List<RegistryEntry<Biome>> palette;
        boolean[] present = m.present;
        synchronized (m.palette) {
            palette = new ArrayList<>(m.palette);
        }
        int row = 11, top = y + 14, bottom = this.height - BOTTOM - 4;
        int fits = (bottom - top) / row;
        this.scrollLeft = MathHelper.clamp(this.scrollLeft, 0, Math.max(0, palette.size() - fits));
        for (int k = this.scrollLeft; k < palette.size() && k - this.scrollLeft < fits; k++) {
            int yy = top + (k - this.scrollLeft) * row;
            boolean has = k < present.length && present[k];
            int color = PlanetColors.of(palette.get(k));
            ctx.fill(x, yy, x + 8, yy + 8, 0xFF000000 | (has ? color : dim(color)));
            ctx.drawText(this.textRenderer, this.textRenderer.trimToWidth(biomeName(palette.get(k)), SIDE - 12), x + 12, yy, has ? WHITE : GREY, has);
        }
    }

    /** A biome's name, without the "Beta " every biome of the planet starts with. */
    static String biomeName(RegistryEntry<Biome> biome) {
        String name = Text.translatable(Util.createTranslationKey("biome", biome.getKey().map(RegistryKey::getValue).orElse(null))).getString();
        return name.startsWith("Beta ") ? name.substring(5) : name;
    }

    private static int dim(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int grey = (r + g + b) / 3;
        return ((grey / 2 + 30) << 16) | ((grey / 2 + 30) << 8) | (grey / 2 + 30);
    }

    private void drawStructures(DrawContext ctx, PlanetMap m) {
        int x = this.width - GAP - SIDE, y = TOP;
        ctx.drawTextWithShadow(this.textRenderer, Text.translatable("unbeta-content.planet.structures").formatted(Formatting.UNDERLINE), x, y, WHITE);
        Map<RegistryKey<StructureSet>, PlanetSampler.Found> found = m.structures;
        if (found == null) {
            ctx.drawText(this.textRenderer, Text.translatable("unbeta-content.planet.waiting"), x, y + 14, GREY, false);
            return;
        }
        int k = 0;
        for (PlanetSampler.Found f : found.values()) {
            int yy = y + 14 + k++ * 11;
            int count = f.places().size();
            Text name = structureName(f.key());
            String line = this.textRenderer.trimToWidth(name, SIDE - 24).getString();
            ctx.drawText(this.textRenderer, line, x, yy, count > 0 ? WHITE : GREY, count > 0);
            String num = String.valueOf(count);
            ctx.drawText(this.textRenderer, num, x + SIDE - this.textRenderer.getWidth(num), yy, count > 0 ? WHITE : GREY, count > 0);
        }
        int yy = y + 14 + k * 11 + 6;
        for (var line : this.textRenderer.wrapLines(Text.translatable("unbeta-content.planet.structures.note"), SIDE)) {
            ctx.drawText(this.textRenderer, line, x, yy, GREY, false);
            yy += 10;
        }
    }

    static Text structureName(RegistryKey<StructureSet> key) {
        String k = "unbeta-content.planet.structure." + key.getValue().getNamespace() + "." + key.getValue().getPath();
        String path = key.getValue().getPath().replace('_', ' ');
        return Text.translatableWithFallback(k, Character.toUpperCase(path.charAt(0)) + path.substring(1));
    }

    private void drawProgress(DrawContext ctx, PlanetMap m) {
        int cx = (this.previewLeft() + this.previewRight()) / 2, y = this.height - BOTTOM - 14;
        Text text = null;
        if (m.failed) text = Text.translatable("unbeta-content.planet.failed");
        else if (!m.biomesDone()) text = Text.translatable("unbeta-content.planet.mapping", m.done.get() * 100 / Math.max(1, m.total()));
        else if (m.structures == null) text = Text.translatable("unbeta-content.planet.mapping_structures");
        else text = Text.translatable("unbeta-content.planet.drag");
        ctx.drawCenteredTextWithShadow(this.textRenderer, text, cx, y, DIM);
    }

    // ------------------------------------------------------------------ input

    private boolean overPreview(double x, double y) {
        return x >= this.previewLeft() && x < this.previewRight() && y >= TOP && y < this.height - BOTTOM;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && this.overPreview(mouseX, mouseY)) {
            this.dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (this.dragging) {
            this.yaw += (float) dx * 0.6F;
            this.pitch = MathHelper.clamp(this.pitch + (float) dy * 0.6F, -89.0F, 89.0F);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (mouseX < this.previewLeft()) {
            this.scrollLeft -= (int) Math.signum(amount);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }
}
