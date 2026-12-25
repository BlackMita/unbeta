package net.unbeta.content.client.burnhold;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.unbeta.content.burnhold.Heat;
import org.joml.Matrix4f;

/**
 * Heat Stroke's mirage: the view shimmers (a slow, gentle wobble of the picture) under a faint orange glow at the
 * screen's edges.
 */
public final class HeatHaze {

    private HeatHaze() {}

    public static void register() {
        HudRenderCallback.EVENT.register((context, tickDelta) -> {
            float k = strength(tickDelta);
            if (k <= 0) return;
            MinecraftClient mc = MinecraftClient.getInstance();
            int w = context.getScaledWindowWidth(), h = context.getScaledWindowHeight();
            float t = (mc.player.age + tickDelta) * 0.05F;
            int a = (int) (k * (40 + 14 * MathHelper.sin(t)));
            int edge = 0xF2561D | (a << 24);
            int clear = 0x00F2561D;
            int band = h / 4;
            context.fillGradient(0, 0, w, band, edge, clear);
            context.fillGradient(0, h - band, w, h, clear, edge);
        });
    }

    /** 0 to 1: how strong the haze is right now. */
    public static float strength(float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || Heat.HEAT_STROKE == null || !mc.player.hasStatusEffect(Heat.HEAT_STROKE)) return 0;
        return 1;
    }

    /** The shimmer: the picture stretches a hair this way and that, slowly, like air over a fire. */
    public static Matrix4f shimmer(Matrix4f projection, float tickDelta) {
        float k = strength(tickDelta);
        if (k <= 0) return projection;
        MinecraftClient mc = MinecraftClient.getInstance();
        float t = (mc.player.age + tickDelta) * 0.11F;
        float sx = 1 + 0.010F * k * MathHelper.sin(t), sy = 1 + 0.010F * k * MathHelper.sin(t * 1.37F + 1.3F);
        return new Matrix4f(projection).scale(sx, sy, 1);
    }
}
