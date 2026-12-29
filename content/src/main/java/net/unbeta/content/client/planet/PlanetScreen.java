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
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeHolds;
import net.unbeta.content.cube.CubePresets;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeSizes;
import net.unbeta.content.cube.CubeSpawn;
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
    private static final int BOTTOM = 80;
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
    private final @Nullable PlanetPieces pieces;
    private final net.minecraft.world.HeightLimitView heights;
    private String seedText;
    private int chunks;
    private @Nullable PlanetMap map;
    private int typingTicks = -1;

    private TextFieldWidget seedBox;
    private float yaw = 35, pitch = 25;
    private boolean dragging;
    private long lastFrame = Util.getMeasuringTimeMs();
    private int scrollLeft, scrollRight;
    /** The planet type (changes the world; written as a game rule on Done). */
    private CubePresets.Preset preset;
    /** The face the game starts on (CubeSpawn). Not part of what the planet is like, so changing it keeps the map. */
    private int startFace;
    /** What the seed finder looks for: ticked biomes and structures (kept when the seed or size changes). */
    private final java.util.Set<RegistryEntry<Biome>> tickedBiomes = new java.util.LinkedHashSet<>();
    private final java.util.Set<RegistryKey<StructureSet>> tickedStructures = new java.util.LinkedHashSet<>();
    /** Crossed out: the seed must NOT have these. */
    private final java.util.Set<RegistryEntry<Biome>> crossedBiomes = new java.util.LinkedHashSet<>();
    private final java.util.Set<RegistryKey<StructureSet>> crossedStructures = new java.util.LinkedHashSet<>();
    private @Nullable PlanetSearch search;
    private ButtonWidget searchButton;
    private static final int ROW = 11;

    public PlanetScreen(CreateWorldScreen parent, ChunkGenerator template, DynamicRegistryManager registries) {
        super(Text.translatable("unbeta.planet.title"));
        this.parent = parent;
        this.creator = parent.getWorldCreator();
        this.template = template;
        this.registries = registries;
        this.seedText = this.creator.getSeed();
        if (this.seedText.isBlank()) this.seedText = String.valueOf(new Random().nextLong());
        this.chunks = this.creator.getGameRules().getInt(net.unbeta.content.cube.Cube.RULE);
        this.pieces = PlanetPieces.open(parent, registries);
        this.preset = CubePresets.Preset.byIndex(this.creator.getGameRules().getInt(Cube.TYPE_RULE));
        this.startFace = MathHelper.clamp(this.creator.getGameRules().getInt(Cube.START_RULE), 0, CubeSpawn.RANDOM);
        var type = this.creator.getGeneratorOptionsHolder().selectedDimensions().getOrEmpty(net.minecraft.world.dimension.DimensionOptions.OVERWORLD)
                .map(o -> o.dimensionTypeEntry().value()).orElse(null);
        this.heights = type == null ? net.minecraft.world.HeightLimitView.create(CubeLayout.STORAGE_MIN_Y, 384)
                : net.minecraft.world.HeightLimitView.create(type.minY(), type.height());
    }

    private net.minecraft.structure.@Nullable StructureTemplateManager templates() {
        return this.pieces == null ? null : this.pieces.templates;
    }

    @Override
    protected void init() {
        int y = this.height - BOTTOM + 6;
        int left = this.width / 2 - 155;
        this.seedBox = new TextFieldWidget(this.textRenderer, left + 40, y, 130, 20, Text.translatable("selectWorld.enterSeed"));
        this.seedBox.setMaxLength(32);
        this.seedBox.setText(this.seedText);
        this.seedBox.setChangedListener(text -> {
            this.seedText = text;
            this.typingTicks = TYPING_PAUSE;
        });
        this.addDrawableChild(this.seedBox);
        this.addDrawableChild(ButtonWidget.builder(Text.translatable("unbeta.planet.random"), b -> {
            this.stopSearch();
            this.seedBox.setText(String.valueOf(new Random().nextLong()));
            this.typingTicks = 0;
        }).dimensions(left + 174, y, 66, 20).tooltip(Tooltip.of(Text.translatable("unbeta.planet.random.tooltip"))).build());

        this.searchButton = this.addDrawableChild(ButtonWidget.builder(Text.translatable("unbeta.planet.search"), b -> this.toggleSearch())
                .dimensions(left + 244, y, 66, 20).build());
        this.updateSearchButton();
        List<Integer> sizes = new ArrayList<>();
        for (CubeSizes.Size s : CubeSizes.ALL) sizes.add(s.chunks());
        if (!sizes.contains(this.chunks)) {
            sizes.add(this.chunks);
            sizes.sort(Integer::compare);
        }
        int y2 = y + 24;
        this.addDrawableChild(CyclingButtonWidget.<Integer>builder(PlanetScreen::sizeLabel).values(sizes).initially(this.chunks)
                .tooltip(v -> Tooltip.of(Text.translatable("unbeta.cube.tooltip", v, v * 16)))
                .build(left, y2, 150, 20, Text.translatable("unbeta.planet.size"), (b, v) -> {
                    this.chunks = v;
                    if (!this.preset.fits(v)) this.preset = CubePresets.Preset.NORMAL;
                    this.stopSearch();
                    this.remap();
                    this.clearAndInit();   // (some planet types need a Large planet: the Planet button's list changes)
                }));
        this.addDrawableChild(CyclingButtonWidget.<CubePresets.Preset>builder(p -> Text.translatable("unbeta.planet.type." + p.id))
                .values(java.util.Arrays.stream(CubePresets.Preset.values()).filter(p -> p.fits(this.chunks)).toList()).initially(this.preset)
                .tooltip(p -> Tooltip.of(Text.translatable("unbeta.planet.type." + p.id + ".tooltip")))
                .build(left + 160, y2, 150, 20, Text.translatable("unbeta.planet.type"), (b, v) -> {
                    this.preset = v;
                    this.stopSearch();
                    this.remap();
                }));
        int y3 = y2 + 24;
        this.addDrawableChild(ButtonWidget.builder(Text.translatable("unbeta.planet.quick"), b -> {
            if (this.client != null) this.client.setScreen(new PlanetQuickScreen(this));
        }).dimensions(left, y3, 84, 20).tooltip(Tooltip.of(Text.translatable("unbeta.planet.quick.tooltip"))).build());
        List<Integer> starts = new ArrayList<>();
        for (int f = 0; f <= CubeSpawn.RANDOM; f++) starts.add(f);
        this.addDrawableChild(CyclingButtonWidget.<Integer>builder(f -> Text.translatable(f == CubeSpawn.RANDOM ? "unbeta.planet.start.random" : "unbeta.planet.holds.face." + CubeLayout.FACE_KEYS[f]))
                .values(starts).initially(this.startFace)
                .tooltip(f -> Tooltip.of(Text.translatable(f == CubeSpawn.RANDOM ? "unbeta.planet.start.random.tooltip" : "unbeta.planet.start.tooltip")))
                .build(left + 88, y3, 122, 20, Text.translatable("unbeta.planet.start"), (b, f) -> {
                    this.startFace = f;
                    if (f < CubeSpawn.RANDOM) this.show(f);
                }));
        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> this.done()).dimensions(left + 214, y3, 46, 20).build());
        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.CANCEL, b -> this.close()).dimensions(left + 264, y3, 46, 20).build());
        if (this.map == null) this.remap();
    }

    /** Turns the planet so that this face is in front. */
    private void show(int face) {
        net.minecraft.util.math.Direction d = CubeLayout.FACES[face];
        if (d.getAxis().isVertical()) {
            this.pitch = d == net.minecraft.util.math.Direction.UP ? 55 : -55;
        } else {
            this.pitch = 20;
            this.yaw = switch (d) {
                case EAST -> -90;
                case WEST -> 90;
                case NORTH -> 180;
                default -> 0;
            } - 20;
        }
    }

    private static Text sizeLabel(int chunks) {
        String key = CubeSizes.keyOf(chunks);
        return key == null ? Text.literal(String.valueOf(chunks)) : Text.translatable("unbeta.cube.size." + key);
    }

    /** Starts mapping the planet of the current seed and size (stopping any mapping under way). */
    private void remap() {
        if (this.map != null) this.map.cancelled = true;
        this.typingTicks = -1;
        this.map = new PlanetMap(seedOf(this.seedText), this.chunks);
        this.map.start(this.template, this.registries, this.templates(), this.heights, this.preset, POOL, THREADS);
        this.scrollLeft = this.scrollRight = 0;
    }

    /** The seed a typed text stands for, as the game reads the seed box (a number, or the hash of words). */
    static long seedOf(String text) {
        OptionalLong parsed = GeneratorOptions.parseSeed(text);
        return parsed.isPresent() ? parsed.getAsLong() : new Random().nextLong();
    }

    // ------------------------------------------------------------------ the seed finder

    /** Quick Search: ticks exactly these (biomes by name, structures by set). Searching waits for the Start button. */
    void quickSearch(java.util.function.Predicate<RegistryEntry<Biome>> biomes, java.util.function.Predicate<RegistryKey<StructureSet>> structures) {
        this.stopSearch();
        this.tickedBiomes.clear();
        this.tickedStructures.clear();
        this.crossedBiomes.clear();
        this.crossedStructures.clear();
        PlanetMap m = this.map;
        if (m != null) {
            synchronized (m.palette) {
                for (RegistryEntry<Biome> b : m.palette) if (biomes.test(b)) this.tickedBiomes.add(b);
            }
            for (RegistryKey<StructureSet> k : m.structureKinds) if (structures.test(k)) this.tickedStructures.add(k);
        }
        this.updateSearchButton();
    }

    private void toggleSearch() {
        if (this.search != null && this.search.running()) {
            this.stopSearch();
            return;
        }
        if (!this.anyMarked()) return;
        this.search = new PlanetSearch(this.tickedBiomes, this.tickedStructures, this.crossedBiomes, this.crossedStructures);
        this.search.start(this.template, this.registries, this.templates(), this.heights, this.preset, this.chunks, POOL, THREADS);
        // The planet shown stays as it is until one is found (if it was still being mapped, that waits: the search has the threads).
        PlanetMap m = this.map;
        if (m != null && !(m.biomesDone() && m.structures != null)) m.cancelled = true;
        this.updateSearchButton();
    }

    private void stopSearch() {
        PlanetSearch s = this.search;
        if (s != null && s.running()) {
            s.stopped = true;
            // Back to mapping the seed in the box (the search had stopped the preview).
            if (this.map != null && this.map.cancelled) this.remap();
        }
        this.updateSearchButton();
    }

    private boolean anyMarked() {
        return !this.tickedBiomes.isEmpty() || !this.tickedStructures.isEmpty() || !this.crossedBiomes.isEmpty() || !this.crossedStructures.isEmpty();
    }

    /** A row's mark goes round: nothing, then a tick (must have), then a cross (must not have). */
    private static <T> void cycle(java.util.Set<T> ticked, java.util.Set<T> crossed, T t) {
        if (ticked.remove(t)) crossed.add(t);
        else if (!crossed.remove(t)) ticked.add(t);
    }

    private void updateSearchButton() {
        if (this.searchButton == null) return;
        boolean running = this.search != null && this.search.running();
        this.searchButton.setMessage(Text.translatable(running ? "unbeta.planet.stop" : "unbeta.planet.search"));
        this.searchButton.active = running || this.anyMarked();
        this.searchButton.setTooltip(Tooltip.of(Text.translatable(this.searchButton.active ? "unbeta.planet.search.tooltip"
                : "unbeta.planet.search.none")));
    }

    private void done() {
        this.stopSearch();
        this.creator.setSeed(this.seedText);
        CubeOption.write(this.creator, this.chunks);
        var rules = this.creator.getGameRules();
        rules.get(Cube.TYPE_RULE).set(this.preset.ordinal(), null);
        rules.get(Cube.START_RULE).set(this.startFace, null);
        this.creator.setGameRules(rules);
        this.close();
    }

    @Override
    public void close() {
        if (this.map != null) this.map.cancelled = true;
        if (this.search != null) this.search.stopped = true;
        // The pieces are let go a little later, once the background work has noticed it should stop.
        if (this.pieces != null) POOL.execute(this.pieces::close);
        if (this.client != null) this.client.setScreen(this.parent);
    }

    @Override
    public void tick() {
        this.seedBox.tick();
        if (this.typingTicks > 0 && --this.typingTicks == 0) {
            this.stopSearch();
            this.remap();
        }
        PlanetSearch s = this.search;
        if (s != null && s.foundOne() && s.found != Long.MIN_VALUE + 1) {
            long seed = s.found;
            s.found = Long.MIN_VALUE + 1;          // taken
            this.seedBox.setText(String.valueOf(seed));
            this.remap();
        }
        this.updateSearchButton();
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
        ctx.drawTextWithShadow(this.textRenderer, Text.translatable("unbeta.planet.seed"), this.width / 2 - 155, this.height - BOTTOM + 12, DIM);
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
        if (this.startFace < CubeSpawn.RANDOM) this.frame(buf, mat, layout, turn, corner, cx, cy, scale);
        BufferRenderer.drawWithGlobalProgram(buf.end());
        RenderSystem.enableCull();
        RenderSystem.disableDepthTest();
    }

    /** A golden frame round the face the game starts on. */
    private void frame(BufferBuilder buf, Matrix4f mat, CubeLayout layout, Quaternionf turn, Vector3f[] corner, float cx, float cy, float scale) {
        Vector3f normal = new Vector3f(CubeLayout.FACES[this.startFace].getOffsetX(), CubeLayout.FACES[this.startFace].getOffsetY(), CubeLayout.FACES[this.startFace].getOffsetZ());
        turn.transform(normal);
        if (normal.z < 0) return;
        int[] rot = layout.rotation(this.startFace);
        float w = 0.07F;
        float[][] bars = {{-1, -1, 1, -1 + w}, {-1, 1 - w, 1, 1}, {-1, -1, -1 + w, 1}, {1 - w, -1, 1, 1}};
        for (float[] b : bars) {
            place(rot, b[0], b[1], corner[0]);
            place(rot, b[2], b[1], corner[1]);
            place(rot, b[2], b[3], corner[2]);
            place(rot, b[0], b[3], corner[3]);
            for (Vector3f p : corner) {
                turn.transform(p);
                p.add(normal.x * 0.01F, normal.y * 0.01F, normal.z * 0.01F);
                buf.vertex(mat, cx + p.x * scale, cy - p.y * scale, 200 + p.z * scale).color(255, 208, 64, 255).next();
            }
        }
    }

    /** A spot of the top face (u, v from -1 to 1), carried onto a face by its rotation, on a cube 2 across. */
    private static void place(int[] rot, float u, float v, Vector3f out) {
        // Storage frame of a face: x along it, y out of it, z along it; the rotation takes it to the cube.
        out.set(rot[0] * u + rot[1] + rot[2] * v, rot[3] * u + rot[4] + rot[5] * v, rot[6] * u + rot[7] + rot[8] * v);
    }

    private void drawBiomes(DrawContext ctx, PlanetMap m) {
        int x = GAP, y = TOP;
        ctx.drawTextWithShadow(this.textRenderer, Text.translatable("unbeta.planet.biomes").formatted(Formatting.UNDERLINE), x, y, WHITE);
        List<RegistryEntry<Biome>> palette;
        boolean[] present = m.present;
        synchronized (m.palette) {
            palette = new ArrayList<>(m.palette);
        }
        int row = ROW, top = y + 14, bottom = this.height - BOTTOM - 4;
        int fits = (bottom - top) / row;
        this.scrollLeft = MathHelper.clamp(this.scrollLeft, 0, Math.max(0, palette.size() - fits));
        for (int k = this.scrollLeft; k < palette.size() && k - this.scrollLeft < fits; k++) {
            int yy = top + (k - this.scrollLeft) * row;
            boolean has = k < present.length && present[k];
            RegistryEntry<Biome> biome = palette.get(k);
            this.drawTick(ctx, x, yy, this.tickedBiomes.contains(biome) ? 1 : this.crossedBiomes.contains(biome) ? 2 : 0);
            int color = PlanetColors.of(biome);
            ctx.fill(x + 11, yy, x + 19, yy + 8, 0xFF000000 | (has ? color : dim(color)));
            String rate = this.rate(biome);
            int nameWidth = SIDE - 23 - (rate.isEmpty() ? 0 : this.textRenderer.getWidth(rate) + 3);
            ctx.drawText(this.textRenderer, this.textRenderer.trimToWidth(biomeName(biome), nameWidth), x + 23, yy, has ? WHITE : GREY, has);
            if (!rate.isEmpty()) ctx.drawText(this.textRenderer, rate, x + SIDE - this.textRenderer.getWidth(rate), yy, 0x9FD89F, false);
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
        ctx.drawTextWithShadow(this.textRenderer, Text.translatable("unbeta.planet.structures").formatted(Formatting.UNDERLINE), x, y, WHITE);
        Map<RegistryKey<StructureSet>, PlanetSampler.Found> found = m.structures;
        List<RegistryKey<StructureSet>> kinds = m.structureKinds;
        if (kinds.isEmpty()) {
            ctx.drawText(this.textRenderer, Text.translatable("unbeta.planet.waiting"), x, y + 14, GREY, false);
            return;
        }
        int k = 0;
        for (RegistryKey<StructureSet> key : kinds) {
            PlanetSampler.Found f = found == null ? null : found.get(key);
            if (f == null) f = new PlanetSampler.Found(key, found == null ? null : List.of(), false);
            int yy = y + 14 + k++ * 11;
            int count = f.places() == null ? -1 : f.places().size();
            Text name = structureName(f.key());
            this.drawTick(ctx, x, yy, this.tickedStructures.contains(f.key()) ? 1 : this.crossedStructures.contains(f.key()) ? 2 : 0);
            String rate = this.rate(f.key());
            String line = this.textRenderer.trimToWidth(name, SIDE - 36 - (rate.isEmpty() ? 0 : this.textRenderer.getWidth(rate) + 3)).getString();
            ctx.drawText(this.textRenderer, line, x + 11, yy, count > 0 ? WHITE : count < 0 ? DIM : GREY, count > 0);
            if (!rate.isEmpty()) ctx.drawText(this.textRenderer, rate, x + SIDE - 18 - this.textRenderer.getWidth(rate), yy, 0x9FD89F, false);
            String num = count < 0 ? "..." : f.partial() ? count + "+" : String.valueOf(count);
            ctx.drawText(this.textRenderer, num, x + SIDE - this.textRenderer.getWidth(num), yy, count > 0 ? WHITE : GREY, count > 0);
        }
        int yy = y + 14 + k * 11 + 4;
        for (var line : this.textRenderer.wrapLines(Text.translatable("unbeta.planet.structures.note"), SIDE)) {
            ctx.drawText(this.textRenderer, line, x, yy, GREY, false);
            yy += 10;
        }
        // Which faces each kind of stronghold is on.
        if (found == null) return;
        yy += 6;
        ctx.drawTextWithShadow(this.textRenderer, Text.translatable("unbeta.planet.holds").formatted(Formatting.UNDERLINE), x, yy, 0xFFD080);
        yy += 12;
        for (CubeHolds.Kind kind : net.unbeta.content.cube.HoldPlan.KINDS) {
            java.util.BitSet faces = new java.util.BitSet();
            for (PlanetSampler.Found f : found.values()) {
                if (!f.key().getValue().getPath().equals(kind.id + "s")) continue;
                for (var p : f.places()) faces.set(m.layout.faceIndexAt(p.getCenterX()));
            }
            int n = faces.cardinality();
            net.minecraft.text.MutableText where = Text.empty();
            for (int f = faces.nextSetBit(0), i = 0; f >= 0; f = faces.nextSetBit(f + 1), i++) {
                if (i > 0) where.append(", ");
                where.append(Text.translatable("unbeta.planet.holds.face." + CubeLayout.FACE_KEYS[f]));
            }
            Text line = Text.translatable("unbeta.planet.holds." + (n == 6 ? "all" : n == 0 ? "none" : "some"), Text.translatable("unbeta.planet.holds.kind." + kind.id), where);
            for (var l : this.textRenderer.wrapLines(line, SIDE)) {
                ctx.drawText(this.textRenderer, l, x, yy, n == 0 ? 0xF08080 : 0xE0C8A0, false);
                yy += 10;
            }
        }
    }

    /** A mark box: empty, a green tick (must have) or a red cross (must not have), drawn pixel by pixel. */
    private void drawTick(DrawContext ctx, int x, int y, int mark) {
        ctx.fill(x, y, x + 8, y + 8, 0xFFA0A0A0);
        ctx.fill(x + 1, y + 1, x + 7, y + 7, 0xFF000000);
        if (mark == 1) {
            int c = 0xFF60E060;
            // Each column of the tick two pixels tall.
            ctx.fill(x + 1, y + 3, x + 2, y + 5, c);
            ctx.fill(x + 2, y + 4, x + 3, y + 6, c);
            ctx.fill(x + 3, y + 5, x + 4, y + 7, c);
            ctx.fill(x + 4, y + 4, x + 5, y + 6, c);
            ctx.fill(x + 5, y + 3, x + 6, y + 5, c);
            ctx.fill(x + 6, y + 1, x + 7, y + 4, c);
        } else if (mark == 2) {
            int c = 0xFFF05050;
            for (int i = 0; i < 5; i++) {
                ctx.fill(x + 1 + i, y + 1 + i, x + 3 + i, y + 2 + i, c);
                ctx.fill(x + 5 - i, y + 1 + i, x + 7 - i, y + 2 + i, c);
            }
            ctx.fill(x + 1, y + 6, x + 3, y + 7, c);
            ctx.fill(x + 5, y + 6, x + 7, y + 7, c);
        }
    }

    /** "12%" for a ticked thing while a search is counting, else nothing. */
    private String rate(Object ticked) {
        PlanetSearch s = this.search;
        if (s == null) return "";
        int p = s.percent(ticked);
        return p < 0 ? "" : p + "%";
    }

    static Text structureName(RegistryKey<StructureSet> key) {
        String k = "unbeta.planet.structure." + key.getValue().getNamespace() + "." + key.getValue().getPath();
        String path = key.getValue().getPath().replace('_', ' ');
        return Text.translatableWithFallback(k, Character.toUpperCase(path.charAt(0)) + path.substring(1));
    }

    private void drawProgress(DrawContext ctx, PlanetMap m) {
        int cx = (this.previewLeft() + this.previewRight()) / 2, y = this.height - BOTTOM - 14;
        Text text = null;
        PlanetSearch s = this.search;
        if (s != null && s.running()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.translatable("unbeta.planet.searching", s.tried.get()), cx, y, 0xFFFF80);
            return;
        }
        if (s != null && s.failed) text = Text.translatable("unbeta.planet.failed");
        else if (s != null && s.foundOne() && m.biomesDone() && m.structures != null) text = Text.translatable("unbeta.planet.found", s.tried.get());
        else if (m.failed) text = Text.translatable("unbeta.planet.failed");
        else if (!m.biomesDone()) text = Text.translatable("unbeta.planet.mapping", m.done.get() * 100 / Math.max(1, m.total()));
        else if (m.structures == null) text = Text.translatable("unbeta.planet.mapping_structures");
        else text = Text.translatable("unbeta.planet.idle");
        ctx.drawCenteredTextWithShadow(this.textRenderer, text, cx, y, DIM);
    }

    // ------------------------------------------------------------------ input

    /** A click on a row of either list ticks it or unticks it; one on a world rule turns it on or off. */
    private boolean clickRow(double mx, double my) {
        PlanetMap m = this.map;
        if (m == null || my < TOP + 14) return false;
        int k = (int) ((my - TOP - 14) / ROW);
        if (mx >= GAP && mx < GAP + SIDE) {
            List<RegistryEntry<Biome>> palette;
            synchronized (m.palette) {
                palette = new ArrayList<>(m.palette);
            }
            int index = k + this.scrollLeft;
            if (index < 0 || index >= palette.size() || my >= this.height - BOTTOM - 4) return false;
            RegistryEntry<Biome> b = palette.get(index);
            cycle(this.tickedBiomes, this.crossedBiomes, b);
        } else if (mx >= this.width - GAP - SIDE && mx < this.width - GAP) {
            List<RegistryKey<StructureSet>> kinds = m.structureKinds;
            if (k < 0 || k >= kinds.size()) return false;
            RegistryKey<StructureSet> key = kinds.get(k);
            cycle(this.tickedStructures, this.crossedStructures, key);
        } else {
            return false;
        }
        net.minecraft.client.MinecraftClient.getInstance().getSoundManager().play(
                net.minecraft.client.sound.PositionedSoundInstance.master(net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK, 1.0F));
        this.stopSearch();
        this.updateSearchButton();
        return true;
    }

    private boolean overPreview(double x, double y) {
        return x >= this.previewLeft() && x < this.previewRight() && y >= TOP && y < this.height - BOTTOM;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && this.clickRow(mouseX, mouseY)) return true;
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
