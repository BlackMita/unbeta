package net.unbeta.content.cube;

/** What the cube terrain needs from Moderner Beta's noise terrain maker (added to it by CubeNoiseMixin). */
public interface CubeNoiseAccess {
    /** True when this terrain maker makes the terrain of a cube world. */
    boolean unbeta$isCube();
    /** The plain beta density column at absolute noise coordinates, without the cube blend. */
    void unbeta$rawColumn(double[] primary, double[] heightmap, int noiseX, int noiseZ);
    int unbeta$noiseMinY();
    int unbeta$resolutionVertical();
    int unbeta$resolutionHorizontal();
    int unbeta$columnLength();
}
