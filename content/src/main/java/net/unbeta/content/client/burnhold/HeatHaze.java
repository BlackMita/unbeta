package net.unbeta.content.client.burnhold;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.PostEffectPass;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.unbeta.content.burnhold.Heat;
import net.unbeta.content.mixin.PostPassesAccess;

/**
 * Heat Stroke's mirage: the whole picture ripples sideways in waves that rise up the screen, like the air over a hot
 * road. It swells in over a second or two, and settles again after you leave.
 */
public final class HeatHaze {

    private HeatHaze() {}

    /** Out of 10 (10: as far as staring down an enderman bends things). */
    private static final float STRENGTH = 4.0F;

    private static PostEffectProcessor effect;
    private static boolean broken;
    private static int width, height;
    private static float level, lastLevel;
    private static int ticks;

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            lastLevel = level;
            boolean hot = mc.player != null && Heat.HEAT_STROKE != null && mc.player.hasStatusEffect(Heat.HEAT_STROKE);
            level = MathHelper.clamp(level + (hot ? 0.03F : -0.05F), 0.0F, 1.0F);
            if (!mc.isPaused()) ticks++;
        });
    }

    /** Over the finished world, before the HUD (HeatHazeMixin). */
    public static void draw(float tickDelta) {
        float k = MathHelper.lerp(tickDelta, lastLevel, level);
        if (k <= 0.001F || broken) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        var main = mc.getFramebuffer();
        try {
            if (effect == null) {
                effect = new PostEffectProcessor(mc.getTextureManager(), mc.getResourceManager(), main, new Identifier("unbeta", "shaders/post/heat.json"));
                width = height = 0;
            }
            if (width != main.textureWidth || height != main.textureHeight) {
                width = main.textureWidth;
                height = main.textureHeight;
                effect.setupDimensions(width, height);
            }
            for (PostEffectPass pass : ((PostPassesAccess) effect).unbeta$passes()) {
                pass.getProgram().getUniformByNameOrDummy("Strength").set(k * STRENGTH);
                pass.getProgram().getUniformByNameOrDummy("Phase").set((ticks % 72000 + tickDelta) / 20.0F);
            }
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            effect.render(tickDelta);
            main.beginWrite(true);
        } catch (Exception e) {
            broken = true;   // no waves on a graphics card that can't: everything else goes on
            net.unbeta.content.UnbetaContent.LOG.error("Couldn't draw the heat waves", e);
        }
    }
}
