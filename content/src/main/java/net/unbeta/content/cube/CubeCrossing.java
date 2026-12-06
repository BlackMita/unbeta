package net.unbeta.content.cube;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Moving an entity over an edge onto the next face (ported from Cubism's SeamCrossing). The same steps run on the
 * server for mobs and items, and on a player's own game for that player (see CubeServer and CubeClientCrossing), so
 * a player crosses at once, however busy the server is.
 */
public final class CubeCrossing {

    private CubeCrossing() {}

    /** Blocks past the diagonal at which an entity moves onto the next face. */
    public static final double MARGIN = 1.0;
    /**
     * A player crosses on their own game. The server moves a player itself only this far past the diagonal, in case
     * that game did not (it lagged, or it is not an Unbeta game).
     */
    public static final double SERVER_PLAYER_MARGIN = 4.0;

    /** Where an entity ends up after crossing: face, feet, motion and look in the new face's region. */
    public record Plan(int from, int to, Vec3d pos, Vec3d velocity, float yaw, float pitch) {}

    /**
     * A player's own game moves the player over at the feet, just past the dividing line: right where the view leans
     * at 45 degrees (CubeCamera), so the view is the same on both sides.
     */
    public static final double FEET_MARGIN = 0.2;
    /** A mob steps over at its feet, this far past the line (see CubeServer). */
    public static final double MOB_FEET_MARGIN = 0.3;

    /** The crossing an entity makes now (judged at its middle), or null while it stays on its face. */
    public static @Nullable Plan plan(World world, CubeLayout layout, Entity e, double margin) {
        return plan(world, layout, e, margin, false);
    }

    /** The crossing an entity makes now, or null while it stays on its face; judged at its feet or its middle. */
    public static @Nullable Plan plan(World world, CubeLayout layout, Entity e, double margin, boolean atFeet) {
        Vec3d pos = e.getPos();
        if (!layout.inRegion(MathHelper.floor(pos.x), MathHelper.floor(pos.z))) return null;
        int from = layout.faceIndexAt(MathHelper.floor(pos.x));
        // The middle of the entity decides, as a block test would for a block there (or just above its feet).
        Vec3d mid = pos.add(0, atFeet ? 0.1 : e.getHeight() / 2.0, 0);
        int to = layout.crossingFace(mid.x, mid.y, mid.z, margin);
        if (to < 0) return null;
        // Only onto ground that is already there: the chunks where it lands must be loaded, or the crossing waits
        // (the entity stays on its face a little longer). Waiting for them to be made could freeze the game.
        Vec3d dest = layout.movePosition(from, to, pos);
        int cx = MathHelper.floor(dest.x) >> 4, cz = MathHelper.floor(dest.z) >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!LoadedChunks.isLoaded(world, cx + dx, cz + dz)) return null;
            }
        }
        return planTo(world, layout, e, from, to, pos, e.getVelocity(), e.getYaw(), e.getPitch());
    }

    /** The crossing from one face to the next, for an entity standing at {@code pos}. */
    public static Plan planTo(World world, CubeLayout layout, Entity e, int from, int to, Vec3d pos, Vec3d velocity, float yaw, float pitch) {
        Vec3d newPos = freeSpot(world, layout, e, from, to, pos);
        Vec3d newVel = layout.turnVector(from, to, velocity);
        if (e instanceof net.minecraft.entity.vehicle.AbstractMinecartEntity || e instanceof net.minecraft.entity.mob.MobEntity) {
            // Rolling or walking along the ground: the motion turns with the ground, as the look does. Heading for
            // the edge becomes heading away from it on the new face (rather than straight off the cube).
            newVel = layout.turnVector(from, to, bodyTurn(layout, from, pos, velocity));
        }
        if (e instanceof net.minecraft.entity.projectile.ProjectileEntity) {
            // A flying arrow (or snowball, pearl...) keeps pointing the way it flies: the same direction in space,
            // only seen from the new face. (It is not a body standing on the ground, so it does not turn with it.)
            double across = Math.sqrt(newVel.x * newVel.x + newVel.z * newVel.z);
            if (newVel.lengthSquared() > 1.0E-7) {
                float flyYaw = (float) (MathHelper.atan2(newVel.x, newVel.z) * (180.0 / Math.PI));
                float flyPitch = (float) (MathHelper.atan2(newVel.y, across) * (180.0 / Math.PI));
                return new Plan(from, to, newPos, newVel, flyYaw, flyPitch);
            }
        }
        // The look turns with the feet: up stays up, and toward the edge becomes away from it on the new face.
        Vec3d look = Vec3d.fromPolar(pitch, yaw);
        Vec3d newLook = layout.turnVector(from, to, bodyTurn(layout, from, pos, look));
        float newYaw = (float) (MathHelper.atan2(-newLook.x, newLook.z) * (180.0 / Math.PI));
        float newPitch = (float) (-Math.asin(MathHelper.clamp(newLook.y, -1.0, 1.0)) * (180.0 / Math.PI));
        return new Plan(from, to, newPos, newVel, newYaw, newPitch);
    }

    /**
     * Where the entity stands after crossing. Its feet keep their place on the cube, but its body turns about them,
     * so the half of it that stuck out toward the old up now sticks out sideways and can poke into the ground it was
     * standing on. Such a spot is moved a little away from that ground, or up, to the nearest place it fits.
     */
    private static Vec3d freeSpot(World world, CubeLayout layout, Entity e, int from, int to, Vec3d pos) {
        Vec3d feet = layout.movePosition(from, to, pos);
        Vec3d oldUp = layout.turnVector(from, to, new Vec3d(0, 1, 0));
        double half = e.getWidth() / 2.0 + 0.01;
        double[] away = {0.0, half, 2 * half};
        for (double a : away) {
            for (int up = 0; up <= 12; up++) {
                Vec3d spot = feet.add(oldUp.multiply(a)).add(0, up * 0.1, 0);
                if (world.isSpaceEmpty(e, e.getDimensions(e.getPose()).getBoxAt(spot))) return spot;
            }
        }
        return feet;
    }

    /**
     * Turns a look, in the frame of the face being left, so that after the rigid turn of the cube the up of the old
     * face is the up of the new one: up becomes "toward the edge" (which the cube turns into up), and "toward the
     * edge" becomes down (which the cube turns into "away from the edge" on the new face).
     */
    private static Vec3d bodyTurn(CubeLayout layout, int face, Vec3d pos, Vec3d look) {
        double lx = pos.x - layout.offsetX(face) - 0.5;
        double lz = pos.z - 0.5;
        Vec3d toward = Math.abs(lx) >= Math.abs(lz) ? new Vec3d(Math.signum(lx), 0, 0) : new Vec3d(0, 0, Math.signum(lz));
        Vec3d up = new Vec3d(0, 1, 0);
        double a = look.dotProduct(up);
        double b = look.dotProduct(toward);
        Vec3d along = look.subtract(up.multiply(a)).subtract(toward.multiply(b));
        return toward.multiply(a).subtract(up.multiply(b)).add(along);
    }
}
