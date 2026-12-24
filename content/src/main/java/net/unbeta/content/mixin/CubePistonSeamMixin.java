package net.unbeta.content.mixin;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;
import net.unbeta.content.cube.CubeSeams;
import net.unbeta.content.cube.CubeStates;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cube planet: pistons across a seam. A piston pushing (or pulling) blocks over an edge sets them moving into space
 * that belongs to the face across it. The moving block already goes there (see CubeWorldMixin), turned into that
 * face's frame; this sends the record of its movement after it, turned the same way, so it lands there when it
 * stops. (Left where it was, it would be lost in empty space, and the pushed block stuck forever, invisible.)
 * Reads of a block's contents across a seam come from the face that owns them, as the block itself does.
 */
@Mixin(World.class)
public abstract class CubePistonSeamMixin {

    @Inject(method = "addBlockEntity", at = @At("HEAD"), cancellable = true)
    private void unbeta_pistonAcrossSeam(BlockEntity entity, CallbackInfo ci) {
        if (!(entity instanceof PistonBlockEntity moving)) return;
        World world = (World) (Object) this;
        CubeLayout layout = Cube.of(world);
        if (layout == null) return;
        BlockPos pos = moving.getPos();
        BlockPos owner = CubeSeams.owner(world, layout, pos);
        if (owner == null || layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) return;
        ci.cancel();
        // On a player's game the moving block is only drawn; the server's change arrives from the other face.
        if (world.isClient()) return;
        WorldChunk chunk = CubeSeams.loadedChunk(world, owner);
        if (chunk == null) return;
        int from = layout.faceIndexAt(pos.getX()), to = layout.faceIndexAt(owner.getX());
        PistonBlockEntity turned = new PistonBlockEntity(owner,
                CubeStates.turn(layout, moving.getCachedState(), from, to),
                CubeStates.turn(layout, moving.getPushedBlock(), from, to),
                layout.turnDirection(from, to, moving.getFacing()),
                moving.isExtending(), moving.isSource());
        world.addBlockEntity(turned);
    }

    @Inject(method = "getBlockEntity", at = @At("RETURN"), cancellable = true)
    private void unbeta_blockEntityAcrossSeam(BlockPos pos, CallbackInfoReturnable<BlockEntity> cir) {
        if (cir.getReturnValue() != null) return;
        World world = (World) (Object) this;
        CubeLayout layout = Cube.of(world);
        if (layout == null) return;
        BlockPos owner = CubeSeams.owner(world, layout, pos);
        if (owner == null || layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) return;
        WorldChunk chunk = CubeSeams.loadedChunk(world, owner);
        if (chunk != null) cir.setReturnValue(chunk.getBlockEntity(owner));
    }
}
