package net.unbeta.content.client.cube;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.client.render.chunk.ChunkRendererRegionBuilder;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.WorldChunk;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Draws the ground of the whole cube planet around the camera: the face the camera is on and the faces next to it,
 * all the same way (after Cubism's SeamRenderer, rebuilt for 1.20.1). Each face is stored far from the others, upright
 * in its own region. Every section near the camera is compiled once, by the game's own chunk builder, into a copy
 * kept here, and drawn with the rigid motion that takes its face onto the camera's face (none for the camera's own
 * face), so the faces next to it appear folded over the shared edges.
 *
 * <p>The game's own drawing of the ground is switched off on the cube (CubeVanillaTerrainMixin): it kept only the
 * camera's own face, and rebuilt it all whenever the camera crossed an edge, which showed as the ground blinking.
 * Here nothing is rebuilt on crossing: the same compiled sections are drawn, only turned the other way.
 */
public final class SeamRenderer {

    private SeamRenderer() {}

    /** Sections near the camera that are compiled even when out of view. */
    private static final List<Section> NEAR = new ArrayList<>();
    /** Blocks from the camera within which sections are compiled even out of view. */
    private static final double PREPARE = 64.0;

    /** No longer used for drawing; kept for the mixins that still set it. */
    public static java.util.function.Function<BlockPos, ChunkBuilder.BuiltChunk> vanilla;
    public static java.util.function.Supplier<java.util.Set<ChunkBuilder.BuiltChunk>> vanillaDrawn;

    private static final class Section {
        final ChunkBuilder.BuiltChunk built;
        final int face;
        boolean dirty = true;
        Box box;
        /** The camera face {@link #box} was worked out for. */
        int boxFace = -1;
        double distance;

        Section(ChunkBuilder.BuiltChunk built, int face) {
            this.built = built;
            this.face = face;
        }
    }

    private static final Long2ObjectOpenHashMap<Section> SECTIONS = new Long2ObjectOpenHashMap<>();
    private static final List<Section> VISIBLE = new ArrayList<>();
    private static @Nullable ChunkBuilder builderOf;
    private static @Nullable ClientWorld worldOf;
    private static int cameraFace = -1;
    private static int debugFrames;
    /**
     * The compiled sections that belong here. The game skips compiling a section unless the chunks on all four sides
     * of it are loaded; a section on an edge never has all four, so these are always compiled (see
     * CubeSeamBuildMixin).
     */
    private static final Set<ChunkBuilder.BuiltChunk> OWN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean owns(ChunkBuilder.BuiltChunk built) {
        return !OWN.isEmpty() && OWN.contains(built);
    }

    /** True while this draws the ground (a cube world): the game's own drawing of it is then left out. */
    public static boolean active() {
        return builderOf != null && cameraFace >= 0;
    }

    /** Sections compiled per frame at most, so the game does not stall when many arrive at once. */
    private static final int BUILDS_PER_FRAME = 24;

    /** Forgets everything (new world, or the renderer reloaded). */
    public static void clear() {
        for (Section s : SECTIONS.values()) s.built.delete();
        SECTIONS.clear();
        OWN.clear();
        VISIBLE.clear();
        builderOf = null;
        worldOf = null;
        cameraFace = -1;
    }

    /** A block or light change: the section that holds it is compiled again. */
    public static void markDirty(int sectionX, int sectionY, int sectionZ) {
        if (SECTIONS.isEmpty()) return;
        Section s = SECTIONS.get(ChunkSectionPos.asLong(sectionX, sectionY, sectionZ));
        if (s != null) s.dirty = true;
    }

    /** Once a frame, before the terrain: which sections there are, which are visible, and compiling. */
    public static void update(MinecraftClient client, ClientWorld world, ChunkBuilder builder, Frustum frustum, Vec3d camera) {
        CubeLayout layout = Cube.of(world);
        if (layout == null || builder == null) {
            if (!SECTIONS.isEmpty() || builderOf != null) clear();
            return;
        }
        if (builderOf != builder || worldOf != world) {
            clear();
            builderOf = builder;
            worldOf = world;
        }
        int cx = MathHelper.floor(camera.x), cz = MathHelper.floor(camera.z);
        VISIBLE.clear();
        if (!layout.inRegion(cx, cz)) {
            cameraFace = -1;
            return;
        }
        cameraFace = layout.faceIndexAt(cx);
        // The sections that exist: every non-empty section of every chunk on the camera's face or a face next to it.
        LongOpenHashSet seen = new LongOpenHashSet();
        List<WorldChunk> chunks = world.getChunkManager() instanceof CubeFarChunks f ? f.unbeta$farChunks() : List.of();
        int range = (client.options.getClampedViewDistance() + 1) * 16;
        for (WorldChunk chunk : chunks) {
            int x0 = chunk.getPos().getStartX(), z0 = chunk.getPos().getStartZ();
            if (!layout.inRegion(x0, z0)) continue;
            int face = layout.faceIndexAt(x0);
            if (face != cameraFace && !layout.sharesSeam(cameraFace, face)) continue;
            for (int i = 0; i < chunk.getSectionArray().length; i++) {
                if (chunk.getSectionArray()[i].isEmpty()) continue;
                int sy = chunk.sectionIndexToCoord(i);
                long key = ChunkSectionPos.asLong(chunk.getPos().x, sy, chunk.getPos().z);
                Section s = SECTIONS.get(key);
                Box box;
                if (s != null && s.boxFace == cameraFace) {
                    box = s.box;
                } else {
                    // Where the section is, seen from the camera's face.
                    Vec3d a = layout.movePosition(face, cameraFace, new Vec3d(x0, sy << 4, z0));
                    Vec3d b = layout.movePosition(face, cameraFace, new Vec3d(x0 + 16, (sy << 4) + 16, z0 + 16));
                    box = new Box(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z), Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z));
                }
                if (reach(box, camera) > (double) range * range) continue;
                double d2 = distance(box, camera);
                seen.add(key);
                if (s == null) {
                    ChunkBuilder.BuiltChunk built = builder.new BuiltChunk(0, x0, sy << 4, z0);
                    OWN.add(built);
                    s = new Section(built, face);
                    SECTIONS.put(key, s);
                }
                s.box = box;
                s.boxFace = cameraFace;
                s.distance = d2;
                // Near ones are compiled even out of view, so turning around (or crossing) finds them ready.
                if (s.dirty && d2 < PREPARE * PREPARE) NEAR.add(s);
                if (frustum != null && !frustum.isVisible(box)) continue;
                VISIBLE.add(s);
            }
        }
        // Gone: sections of chunks no longer kept, out of range, or of faces no longer next to the camera.
        for (Iterator<Long2ObjectOpenHashMap.Entry<Section>> it = SECTIONS.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
            Long2ObjectOpenHashMap.Entry<Section> e = it.next();
            if (!seen.contains(e.getLongKey())) {
                e.getValue().built.delete();
                OWN.remove(e.getValue().built);
                it.remove();
            }
        }
        if (net.unbeta.content.cube.CubeServer.DEBUG && (++debugFrames % 200) == 0) {
            int pending = 0;
            for (Section q : SECTIONS.values()) if (q.dirty) pending++;
            org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("ground: face {} chunks {} sections {} visible {} waiting {}", cameraFace, chunks.size(), SECTIONS.size(), VISIBLE.size(), pending);
        }
        // Nearest first: drawn near to far (the see-through layer is drawn the other way round).
        VISIBLE.sort((p, q) -> Double.compare(p.distance, q.distance));
        // Compile the nearest dirty sections first, in view or near.
        List<Section> order = new ArrayList<>(VISIBLE.size() + NEAR.size());
        Set<Section> picked = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Section s : VISIBLE) if (s.dirty && picked.add(s)) order.add(s);
        for (Section s : NEAR) if (picked.add(s)) order.add(s);
        NEAR.clear();
        order.sort((p, q) -> Double.compare(p.distance, q.distance));
        int budget = BUILDS_PER_FRAME;
        // A fresh one each frame, as the game does: it keeps the chunks it has read, and they change.
        ChunkRendererRegionBuilder regions = new ChunkRendererRegionBuilder();
        for (Section s : order) {
            if (budget <= 0) break;
            if (!s.dirty) continue;
            s.dirty = false;
            s.built.scheduleRebuild(builder, regions);
            budget--;
        }
    }

    /**
     * How far a section is for the view distance: across, as the game measures it (so from high up the ground below
     * is all there), and up or down only beyond {@link #VERTICAL_SLACK} blocks (so the faces next to the camera's,
     * which drop away below its edges, are not drawn all the way down to the core).
     */
    private static double reach(Box box, Vec3d c) {
        double dx = Math.max(0, Math.max(box.minX - c.x, c.x - box.maxX));
        double dy = Math.max(0, Math.max(box.minY - c.y, c.y - box.maxY) - VERTICAL_SLACK);
        double dz = Math.max(0, Math.max(box.minZ - c.z, c.z - box.maxZ));
        return dx * dx + dy * dy + dz * dz;
    }

    private static final double VERTICAL_SLACK = 96.0;

    private static double distance(Box box, Vec3d c) {
        double dx = Math.max(0, Math.max(box.minX - c.x, c.x - box.maxX));
        double dy = Math.max(0, Math.max(box.minY - c.y, c.y - box.maxY));
        double dz = Math.max(0, Math.max(box.minZ - c.z, c.z - box.maxZ));
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Draws the visible sections in one terrain layer, with the shader of that layer still bound (called just before
     * the game unbinds it). The model-view matrix gets the rotation of each face onto the camera's face, and the
     * chunk offset is measured in that face's own frame.
     */
    public static void drawLayer(RenderLayer layer, ShaderProgram shader, Matrix4f view, double camX, double camY, double camZ) {
        if (VISIBLE.isEmpty() || cameraFace < 0 || shader == null) return;
        CubeLayout layout = Cube.of(MinecraftClient.getInstance().world);
        if (layout == null) return;
        GlUniform modelView = shader.modelViewMat;
        GlUniform offset = shader.chunkOffset;
        if (modelView == null || offset == null) return;
        Vec3d camera = new Vec3d(camX, camY, camZ);
        boolean backToFront = layer == RenderLayer.getTranslucent();
        int lastFace = -1;
        Vec3d cameraInFace = null;
        boolean drew = false;
        for (int i = 0; i < VISIBLE.size(); i++) {
            Section s = VISIBLE.get(backToFront ? VISIBLE.size() - 1 - i : i);
            ChunkBuilder.ChunkData data = s.built.getData();
            if (data.isEmpty(layer)) continue;
            if (s.face != lastFace) {
                lastFace = s.face;
                int[] m = layout.motion(s.face, cameraFace);
                Matrix4f rot = new Matrix4f(
                        m[0], m[3], m[6], 0,
                        m[1], m[4], m[7], 0,
                        m[2], m[5], m[8], 0,
                        0, 0, 0, 1);
                modelView.set(new Matrix4f(view).mul(rot));
                modelView.upload();
                cameraInFace = layout.movePosition(cameraFace, s.face, camera);
            }
            BlockPos origin = s.built.getOrigin();
            offset.set((float) (origin.getX() - cameraInFace.x), (float) (origin.getY() - cameraInFace.y), (float) (origin.getZ() - cameraInFace.z));
            offset.upload();
            VertexBuffer buffer = s.built.getBuffer(layer);
            buffer.bind();
            buffer.draw();
            drew = true;
        }
        if (drew) {
            modelView.set(view);
            modelView.upload();
            offset.set(0.0F, 0.0F, 0.0F);
            offset.upload();
        }
    }

    /**
     * Draws the chests, signs, beds and the like of the visible sections, turned onto the camera's face like their
     * ground (the game's own drawing of them read its own compiled sections, no longer made on the cube).
     */
    public static void renderBlockEntities(MatrixStack matrices, Vec3d camera, float tickDelta, VertexConsumerProvider consumers) {
        if (VISIBLE.isEmpty() || cameraFace < 0) return;
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        CubeLayout layout = world == null ? null : Cube.of(world);
        if (layout == null) return;
        var dispatcher = client.getBlockEntityRenderDispatcher();
        int lastFace = -1;
        Quaternionf turn = null;
        Vec3d cameraInFace = null;
        for (Section s : VISIBLE) {
            List<BlockEntity> list = s.built.getData().getBlockEntities();
            if (list.isEmpty()) continue;
            if (s.face != lastFace) {
                lastFace = s.face;
                int[] m = layout.motion(s.face, cameraFace);
                turn = s.face == cameraFace ? null
                        : new Quaternionf().setFromNormalized(new Matrix3f(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]));
                cameraInFace = layout.movePosition(cameraFace, s.face, camera);
            }
            for (BlockEntity be : list) {
                BlockEntityRenderer<BlockEntity> renderer = dispatcher.get(be);
                if (renderer == null) continue;
                BlockPos pos = be.getPos();
                matrices.push();
                if (turn != null) matrices.multiply(turn);
                matrices.translate(pos.getX() - cameraInFace.x, pos.getY() - cameraInFace.y, pos.getZ() - cameraInFace.z);
                try {
                    renderer.render(be, tickDelta, matrices, consumers, WorldRenderer.getLightmapCoordinates(world, pos), OverlayTexture.DEFAULT_UV);
                } catch (RuntimeException ignored) {
                    // One that cannot be drawn is left out, as the game does with a broken one.
                }
                matrices.pop();
            }
        }
    }
}
