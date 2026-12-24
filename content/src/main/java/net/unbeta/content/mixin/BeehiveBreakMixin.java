package net.unbeta.content.mixin;

import net.minecraft.block.BeehiveBlock;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Broken in creative mode, a hive with honey (or bees) in it dropped itself as an item, though hives are not
 * among Unbeta's items. It drops nothing in creative mode, like any other block; otherwise it drops a honey block.
 */
@Mixin(BeehiveBlock.class)
public class BeehiveBreakMixin {

    @Redirect(method = "onBreak", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;spawnEntity(Lnet/minecraft/entity/Entity;)Z"))
    private boolean unbeta_noCreativeHive(World world, Entity entity) {
        return false;
    }
}
