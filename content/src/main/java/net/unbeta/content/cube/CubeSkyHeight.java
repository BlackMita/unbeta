package net.unbeta.content.cube;

/** Added to a chunk's record of how far down the sky reaches (CubeChunkSkyLightMixin). */
public interface CubeSkyHeight {
    /** This record is for the chunk starting at {@code x0}, {@code z0} of the cube planet. */
    void unbeta$tag(CubeLayout layout, int x0, int z0);
}
