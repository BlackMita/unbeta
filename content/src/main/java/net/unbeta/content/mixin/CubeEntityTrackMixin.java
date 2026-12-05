package net.unbeta.content.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Cube planet: mobs, items and arrows on the next face are sent to a player near the edge, judged by how far they
 * really are across it, not by where that face happens to be kept. The player's game draws them turned onto their
 * face (SeamEntities).
 */
@Mixin(targets = "net.minecraft.server.world.ThreadedAnvilChunkStorage$EntityTracker")
public abstract class CubeEntityTrackMixin {

    @Shadow @Final Entity entity;

    @Redirect(method = "updateTrackedStatus(Lnet/minecraft/server/network/ServerPlayerEntity;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/math/Vec3d;subtract(Lnet/minecraft/util/math/Vec3d;)Lnet/minecraft/util/math/Vec3d;"))
    private Vec3d unbeta_cubeDistance(Vec3d playerPos, Vec3d entityPos, ServerPlayerEntity player) {
        CubeLayout layout = Cube.of(this.entity.getWorld());
        if (layout != null) {
            int px = MathHelper.floor(playerPos.x), ex = MathHelper.floor(entityPos.x);
            if (layout.inRegion(px, MathHelper.floor(playerPos.z)) && layout.inRegion(ex, MathHelper.floor(entityPos.z))) {
                int pf = layout.faceIndexAt(px), ef = layout.faceIndexAt(ex);
                if (pf != ef && layout.sharesSeam(pf, ef)) {
                    Vec3d seen = layout.movePosition(ef, pf, entityPos);
                    // Height counts too here: across an edge "up" on one face is sideways on the other.
                    Vec3d d = playerPos.subtract(seen);
                    double flat = Math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z);
                    return new Vec3d(flat, 0.0, 0.0);
                }
            }
        }
        return playerPos.subtract(entityPos);
    }
}
