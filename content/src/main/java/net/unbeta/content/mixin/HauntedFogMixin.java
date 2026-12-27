package net.unbeta.content.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.CameraSubmersionType;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.client.haunted.HauntedSky;
import net.unbeta.content.client.specs.EnderspecsView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** By a Haunted Village: the horizon and the haze are its red (or maroon, or black); under water, a dark maroon. */
@Mixin(BackgroundRenderer.class)
public class HauntedFogMixin {

    @Shadow private static float red;
    @Shadow private static float green;
    @Shadow private static float blue;

    @Inject(method = "render", at = @At("TAIL"))
    private static void unbeta_hauntedFog(Camera camera, float tickDelta, ClientWorld world, int viewDistance, float skyDarkness, CallbackInfo ci) {
        float s = HauntedSky.strength(tickDelta);
        if (s <= 0 || EnderspecsView.thirdPerson()) return;
        CameraSubmersionType in = camera.getSubmersionType();
        if (in != CameraSubmersionType.NONE && in != CameraSubmersionType.WATER) return;
        if (camera.getFocusedEntity() instanceof LivingEntity e && (e.hasStatusEffect(StatusEffects.BLINDNESS) || e.hasStatusEffect(StatusEffects.DARKNESS))) return;
        Vec3d to = HauntedSky.sky(world, tickDelta, true);
        if (in == CameraSubmersionType.WATER) to = new Vec3d(0.06 + to.x * 0.25, 0, 0.03);
        red = (float) MathHelper.lerp(s, red, to.x);
        green = (float) MathHelper.lerp(s, green, to.y);
        blue = (float) MathHelper.lerp(s, blue, to.z);
        RenderSystem.clearColor(red, green, blue, 0.0F);
    }
}
