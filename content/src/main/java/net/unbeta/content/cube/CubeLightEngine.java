package net.unbeta.content.cube;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.unbeta.content.mixin.ChunkLightProviderAccessor;
import net.unbeta.content.mixin.CubeLightAccess;
import net.unbeta.content.mixin.CubeLightStorageAccess;

/** Shared by the block light and sky light mixins. */
public final class CubeLightEngine {

    private CubeLightEngine() {}

    public static CubeLayout layout(Object provider) {
        return CubeLight.layoutOf(((ChunkLightProviderAccessor) provider).unbeta_chunkProvider());
    }

    public static void pushEdges(Object provider, CubeLight.Step step, ChunkPos chunk) {
        CubeLayout layout = layout(provider);
        if (layout == null) return;
        BlockView view = ((ChunkLightProviderAccessor) provider).unbeta_chunkProvider().getWorld();
        CubeLightAccess access = (CubeLightAccess) provider;
        CubeLightStorageAccess storage = (CubeLightStorageAccess) access.unbeta$lightStorage();
        CubeLight.pushEdges(layout, step, chunk, view.getBottomY(), view.getTopY(), new CubeLight.Engine() {
            @Override
            public boolean hasSection(long sectionPos) {
                return storage.unbeta$hasSection(sectionPos);
            }

            @Override
            public int level(long pos) {
                return storage.unbeta$get(pos);
            }

            @Override
            public void spread(long pos, int level) {
                access.unbeta$queueSpread(pos, ChunkLightProvider.class_8531.method_51573(level, false));
            }
        });
    }
}
