package net.unbeta.content.haunted;

import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.MathHelper;

/** The ground a Haunted Village holds: its sides, and how strongly it is felt at a place (shared by server and client). */
public record HauntedArea(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    /** Blocks past its border over which it fades away. */
    public static final int FADE = 48;
    /** Underground it is felt this far below the lowest ground, and is gone this much deeper; likewise far overhead. */
    private static final int BELOW = 4, BELOW_FADE = 12, ABOVE = 80, ABOVE_FADE = 40;

    public static HauntedArea of(BlockBox b) {
        return new HauntedArea(b.getMinX(), b.getMinY(), b.getMinZ(), b.getMaxX() + 1, b.getMaxY(), b.getMaxZ() + 1);
    }

    /** Blocks from its border, seen from above; 0 inside. */
    public double outside(double x, double z) {
        double dx = Math.max(0, Math.max(this.minX - x, x - this.maxX)), dz = Math.max(0, Math.max(this.minZ - z, z - this.maxZ));
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** 1 at its own height, down to 0 deep below or far above. */
    public float height(double y) {
        if (y < this.minY - BELOW) return (float) MathHelper.clamp(1 - (this.minY - BELOW - y) / BELOW_FADE, 0, 1);
        if (y > this.maxY + ABOVE) return (float) MathHelper.clamp(1 - (y - this.maxY - ABOVE) / ABOVE_FADE, 0, 1);
        return 1;
    }

    /** True inside its borders, neither deep underground nor far overhead. */
    public boolean contains(double x, double y, double z) {
        return this.outside(x, z) <= 0 && this.height(y) >= 0.5F;
    }

    /** How strongly it is felt here: 1 inside, 0 at {@link #FADE} blocks away. */
    public float strength(double x, double y, double z) {
        float s = (float) MathHelper.clamp(1 - this.outside(x, z) / FADE, 0, 1);
        return s * this.height(y);
    }
}
