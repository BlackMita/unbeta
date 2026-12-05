package net.unbeta.content.mixin;

import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.HashSet;
import java.util.Set;

/**
 * Cube planet: a mob heading for a place on the next face (a player it chases, a mate) plans toward where that
 * place lies with the cube unfolded flat (see CubePathViewMixin), not toward its far-away storage place.
 */
@Mixin(EntityNavigation.class)
public abstract class CubeNavigationMixin {

    @Shadow @Final protected MobEntity entity;

    @ModifyVariable(method = "findPathToAny(Ljava/util/Set;IZIF)Lnet/minecraft/entity/ai/pathing/Path;", at = @At("HEAD"), argsOnly = true)
    private Set<BlockPos> unbeta_cubeTargets(Set<BlockPos> positions) {
        CubeLayout layout = Cube.of(this.entity.getWorld());
        if (layout == null || positions.isEmpty()) return positions;
        int mx = MathHelper.floor(this.entity.getX());
        if (!layout.inRegion(mx, MathHelper.floor(this.entity.getZ()))) return positions;
        int own = layout.faceIndexAt(mx);
        Set<BlockPos> out = null;
        for (BlockPos p : positions) {
            if (!layout.inRegion(p.getX(), p.getZ())) continue;
            int face = layout.faceIndexAt(p.getX());
            if (face == own || !layout.sharesSeam(face, own)) continue;
            if (out == null) out = new HashSet<>(positions);
            out.remove(p);
            out.add(BlockPos.ofFloored(layout.unfold(face, own, Vec3d.ofCenter(p))));
        }
        return out == null ? positions : out;
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "findPathToAny(Ljava/util/Set;IZIF)Lnet/minecraft/entity/ai/pathing/Path;", at = @At("RETURN"))
    private void unbeta_cubePathDebug(Set<BlockPos> positions, int range, boolean useHead, int distance, float followRange,
                                      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Path> cir) {
        if (!net.unbeta.content.cube.CubeServer.DEBUG || this.entity.getWorld().isClient() || this.entity.getWorld().getTime() % 20 != 0) return;
        Path p = cir.getReturnValue();
        org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("path {} at {} to {}: {}", this.entity.getName().getString(), this.entity.getBlockPos(), positions,
                p == null ? "none" : (p.getLength() + " nodes, end " + p.getEnd().getBlockPos() + " reaches " + p.reachesTarget()));
    }
}
