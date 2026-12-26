package net.unbeta.content.mixin;

import net.minecraft.client.gl.PostEffectPass;
import net.minecraft.client.gl.PostEffectProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The passes of a screen effect, to set their numbers each frame. */
@Mixin(PostEffectProcessor.class)
public interface PostPassesAccess {
    @Accessor("passes")
    List<PostEffectPass> unbeta$passes();
}
