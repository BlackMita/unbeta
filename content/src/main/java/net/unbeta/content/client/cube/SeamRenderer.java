package net.unbeta.content.client.cube;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.client.render.chunk.ChunkRendererRegionBuilder;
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
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Draws the ground of the faces across the edges (ported from Cubism's SeamRenderer, rebuilt for 1.20.1). Those
 * faces are stored far away, each upright in its own region; their chunks reach the player's game as far chunks
 * (CubeClientChunksMixin). Each of their sections is compiled by the game's own chunk builder and drawn with the
 * rigid motion that takes its face onto the camera's face, so it appears folded over the shared edge.
 */
public final class SeamRenderer {

    private SeamRenderer() {}

    /** Sections near the camera that are compiled even when out of view. */
    private static final List<Section> NEAR = new ArrayList<>();
    /** Blocks from the camera within which sections across an edge are compiled even out of view. */
    private static final double PREPARE = 64.0;

    /** The game's own compiled section at an origin (set each frame by CubeSeamRenderMixin). */
    public static java.util.function.Function<net.minecraft.util.math.BlockPos, ChunkBuilder.BuiltChunk> vanilla;
    /** The game's own sections it drew last frame (set each frame by CubeSeamRenderMixin; read only when needed). */
    public static java.util.function.Supplier<java.util.Set<ChunkBuilder.BuiltChunk>> vanillaDrawn;
    private static java.util.Set<ChunkBuilder.BuiltChunk> drawnThisFrame;
    /** For this long after crossing, a stand-in stays until the game actually draws its own copy, not just compiles it. */
    private static final long STAND_IN_NANOS = 5_000_000_000L;
    private static long crossedAt;

    private static final class Section {
        final ChunkBuilder.BuiltChunk built;
        final int face;
        boolean dirty = true;
        Box box;

        boolean compiled() {
            return this.built.getData() != ChunkBuilder.ChunkData.EMPTY;
        }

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
     * The compiled sections that belong here. The game skips compiling a far section unless the chunks on all four
     * sides of it are loaded; a section on an edge never has all four, so these are always compiled (see
     * CubeSeamBuildMixin).
     */
    private static final java.util.Set<ChunkBuilder.BuiltChunk> OWN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean owns(ChunkBuilder.BuiltChunk built) {
        return !OWN.isEmpty() && OWN.contains(built);
    }
    /** Sections compiled per frame at most, so the game does not stall when many arrive at once. */
    private static final int BUILDS_PER_FRAME = 10;

    /** Forgets everything (new world, or the renderer reloaded). */
    public static void clear() {
        for (Section s : SECTIONS.values()) s.built.delete();
        SECTIONS.clear();
        OWN.clear();
        VISIBLE.clear();
        builderOf = null;
        worldOf = null;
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
        int face0 = layout.faceIndexAt(cx);
        if (face0 != cameraFace) crossedAt = System.nanoTime();
        cameraFace = face0;
        drawnThisFrame = null;
        boolean fresh = System.nanoTime() - crossedAt < STAND_IN_NANOS;
        // The sections that exist: every non-empty section of every far chunk on a face next to the camera's.
        int ownAll = 0, ownNone = 0, ownRaw = 0, ownNoGame = 0, ownGameEmpty = 0, ownGameDrawn = 0, ownGameHidden = 0;
        LongOpenHashSet seen = new LongOpenHashSet();
        List<WorldChunk> far = world.getChunkManager() instanceof CubeFarChunks f ? f.unbeta$farChunks() : List.of();
        int range = (client.options.getClampedViewDistance() + 1) * 16;
        for (WorldChunk chunk : far) {
            int x0 = chunk.getPos().getStartX(), z0 = chunk.getPos().getStartZ();
            if (!layout.inRegion(x0, z0)) continue;
            int face = layout.faceIndexAt(x0);
            boolean own = face == cameraFace;
            if (!own && !layout.sharesSeam(cameraFace, face)) continue;
            for (int i = 0; i < chunk.getSectionArray().length; i++) {
                if (chunk.getSectionArray()[i].isEmpty()) continue;
                int sy = chunk.sectionIndexToCoord(i);
                long key = ChunkSectionPos.asLong(chunk.getPos().x, sy, chunk.getPos().z);
                Section s = SECTIONS.get(key);
                if (own && fresh && net.unbeta.content.cube.CubeServer.DEBUG) {
                    ownAll++;
                    if (s == null) ownNone++; else if (!s.compiled()) ownRaw++;
                    else {
                        ChunkBuilder.BuiltChunk t = vanilla == null ? null : vanilla.apply(s.built.getOrigin());
                        if (t == null || !t.getOrigin().equals(s.built.getOrigin())) ownNoGame++; else if (t.getData() == ChunkBuilder.ChunkData.EMPTY) ownGameEmpty++; else if (drawnByGame(t)) ownGameDrawn++; else ownGameHidden++;
                    }
                }
                if (own) {
                    // The camera's own face, just crossed onto: a section compiled while it was across the edge stands
                    // in until the game draws its own copy, so the ground does not blink out after crossing. One still
                    // being compiled is kept too, to stand in once it is done.
                    if (s == null) continue;
                    if (gameHas(s.built.getOrigin(), fresh)) continue;
                    seen.add(key);
                    if (!s.compiled()) continue;
                    s.box = new Box(x0, sy << 4, z0, x0 + 16, (sy << 4) + 16, z0 + 16);
                    if (frustum != null && !frustum.isVisible(s.box)) continue;
                    VISIBLE.add(s);
                    continue;
                }
                seen.add(key);
                if (s == null) {
                    ChunkBuilder.BuiltChunk built = builder.new BuiltChunk(0, x0, sy << 4, z0);
                    OWN.add(built);
                    s = new Section(built, face);
                    SECTIONS.put(key, s);
                }
                // Where the section is, seen from the camera's face.
                Vec3d a = layout.movePosition(face, cameraFace, new Vec3d(x0, sy << 4, z0));
                Vec3d b = layout.movePosition(face, cameraFace, new Vec3d(x0 + 16, (sy << 4) + 16, z0 + 16));
                s.box = new Box(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z), Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z));
                double dx = Math.max(0, Math.max(s.box.minX - camera.x, camera.x - s.box.maxX));
                double dy = Math.max(0, Math.max(s.box.minY - camera.y, camera.y - s.box.maxY));
                double dz = Math.max(0, Math.max(s.box.minZ - camera.z, camera.z - s.box.maxZ));
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > (double) range * range) continue;
                // Near ones are compiled even out of view: crossing onto that face, they stand in for the game's own
                // copies until those are compiled.
                if (s.dirty && d2 < PREPARE * PREPARE) NEAR.add(s);
                if (frustum != null && !frustum.isVisible(s.box)) continue;
                VISIBLE.add(s);
            }
        }
        // Gone: sections of chunks no longer kept, or of faces no longer next to the camera.
        for (Iterator<Long2ObjectOpenHashMap.Entry<Section>> it = SECTIONS.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
            Long2ObjectOpenHashMap.Entry<Section> e = it.next();
            if (!seen.contains(e.getLongKey())) {
                e.getValue().built.delete();
                OWN.remove(e.getValue().built);
                it.remove();
            }
        }
        if (fresh && net.unbeta.content.cube.CubeServer.DEBUG && System.nanoTime() - crossedAt < 1_500_000_000L) {
            int pending = 0;
            for (Section q : SECTIONS.values()) if (q.dirty && q.face != cameraFace) pending++;
            org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("seam after crossing {}ms: own {} (no copy {}, not compiled {}, no game slot {}, game empty {}, game drawn {}, game hidden {}) pending {}",
                    (System.nanoTime() - crossedAt) / 1_000_000, ownAll, ownNone, ownRaw, ownNoGame, ownGameEmpty, ownGameDrawn, ownGameHidden, pending);
        }
        if (net.unbeta.content.cube.CubeServer.DEBUG && (++debugFrames % 200) == 0) {
            org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("seam: face {} far chunks {} sections {} visible {}", cameraFace, far.size(), SECTIONS.size(), VISIBLE.size());
        }
        // Compile the nearest dirty sections first, in view or near: the ground where a crossing lands comes before
        // ground far ahead, even when it is out of view.
        VISIBLE.sort((p, q) -> Double.compare(distance(p.box, camera), distance(q.box, camera)));
        List<Section> order = new ArrayList<>(VISIBLE.size() + NEAR.size());
        java.util.Set<Section> picked = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Section s : VISIBLE) if (s.dirty && picked.add(s)) order.add(s);
        for (Section s : NEAR) if (picked.add(s)) order.add(s);
        NEAR.clear();
        order.sort((p, q) -> Double.compare(distance(p.box, camera), distance(q.box, camera)));
        int budget = BUILDS_PER_FRAME;
        // A fresh one each frame, as the game does: it keeps the chunks it has read, and they change.
        ChunkRendererRegionBuilder regions = new ChunkRendererRegionBuilder();
        for (Section s : order) {
            if (budget <= 0) break;
            if (!s.dirty || s.face == cameraFace) continue;
            s.dirty = false;
            s.built.scheduleRebuild(builder, regions);
            budget--;
        }
    }

    /**
     * Whether the game has its own copy of the section at this origin ready: compiled and, right after crossing,
     * also drawn. Its slot may still hold a section from before the crossing, somewhere else: that one does not count.
     */
    private static boolean gameHas(BlockPos origin, boolean fresh) {
        ChunkBuilder.BuiltChunk theirs = vanilla == null ? null : vanilla.apply(origin);
        if (theirs == null || !theirs.getOrigin().equals(origin)) return false;
        if (theirs.getData() == ChunkBuilder.ChunkData.EMPTY) return false;
        return !fresh || drawnByGame(theirs);
    }

    /** Whether the game drew its own copy of a section last frame (worked out once a frame, only when asked). */
    private static boolean drawnByGame(ChunkBuilder.BuiltChunk theirs) {
        if (drawnThisFrame == null) {
            drawnThisFrame = vanillaDrawn == null ? java.util.Set.of() : vanillaDrawn.get();
        }
        return drawnThisFrame.contains(theirs);
    }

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
        int lastFace = -1;
        Vec3d cameraInFace = null;
        boolean drew = false;
        for (Section s : VISIBLE) {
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
}
